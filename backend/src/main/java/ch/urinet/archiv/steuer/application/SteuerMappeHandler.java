package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen.Ueberschritten;
import ch.urinet.archiv.steuer.domain.SteuerMappeStatus;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class SteuerMappeHandler implements AuftragHandler {
    public static final AuftragTyp TYP = new AuftragTyp("STEUER_MAPPE");
    public static final String MAPPE_ID = "mappeId";
    private static final Logger LOG = Logger.getLogger(SteuerMappeHandler.class);
    private static final String FEHLER = "Die PDF-Mappe konnte nicht erstellt werden. Bitte versuchen Sie es später erneut.";

    private final SteuerMappeSpeichern speichern;
    private final SteuerMappeQuelle quelle;
    private final SteuerMappePdf pdf;
    private final AblagePort ablage;
    private final SteuerMappeBenachrichtigung benachrichtigung;
    private final Path zwischenablage;
    private final boolean stufeP;

    @Inject
    public SteuerMappeHandler(SteuerMappeSpeichern speichern, SteuerMappeQuelle quelle, SteuerMappePdf pdf,
                              AblagePort ablage, SteuerMappeBenachrichtigung benachrichtigung,
                              @ConfigProperty(name = "archiv.ablage.zwischenablage") Path zwischenablage,
                              @ConfigProperty(name = "archiv.stufe") Optional<String> stufe) {
        this.speichern = speichern;
        this.quelle = quelle;
        this.pdf = pdf;
        this.ablage = ablage;
        this.benachrichtigung = benachrichtigung;
        this.zwischenablage = zwischenablage;
        this.stufeP = stufe.filter("P"::equalsIgnoreCase).isPresent();
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        UUID id = auftrag.nutzlast().uuid(MAPPE_ID)
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne " + MAPPE_ID));
        SteuerMappe mappe = speichern.laden(id).orElseThrow(() -> new IllegalStateException("Steuer-Mappe fehlt: " + id));
        if (mappe.status() != SteuerMappeStatus.OFFEN) {
            return;
        }
        try {
            erzeugen(auftrag, mappe);
        } catch (Ueberschritten e) {
            speichern.abbrechen(auftrag, id, e.grund().meldung());
            LOG.warnf("Steuer-Mappe %s kontrolliert abgebrochen (%s)", id, e.grund());
            return;
        }
    }

    private void erzeugen(Auftrag auftrag, SteuerMappe mappe) throws IOException {
        SteuerMappeInhalt inhalt = quelle.laden(mappe.steuerjahr());
        Map<UUID, SteuerMappeInhalt.Beleg> belege = new LinkedHashMap<>();
        inhalt.belege().stream().sorted(Comparator.comparing(SteuerMappeInhalt.Beleg::sortierKategorie)
                        .thenComparing(SteuerMappeInhalt.Beleg::datum,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(SteuerMappeInhalt.Beleg::dokumentId))
                .forEach(b -> belege.putIfAbsent(b.dokumentId(), b));
        SteuerMappeGrenzen.dokumente(belege.size());
        long seiten = belege.values().stream().mapToLong(SteuerMappeInhalt.Beleg::seiten).sum();
        SteuerMappeGrenzen.seiten(seiten);

        long eingaben = 0;
        for (SteuerMappeInhalt.Beleg beleg : belege.values()) {
            long groesse = ablage.dateigroesse(auftrag.mandant(), beleg.schluessel(), beleg.versionId());
            SteuerMappeGrenzen.eingabedatei(groesse);
            eingaben = Math.addExact(eingaben, groesse);
            SteuerMappeGrenzen.eingaben(eingaben);
        }

        Files.createDirectories(zwischenablage);
        Path arbeitsverzeichnis = Files.createTempDirectory(zwischenablage, "steuer-mappe-");
        try {
            if (!speichern.fortschritt(auftrag, mappe.id(), 0, belege.size())) {
                throw new IllegalStateException("Steuer-Mappe wurde nicht mehr bearbeitet");
            }
            Map<UUID, Path> dateien = new LinkedHashMap<>();
            int bearbeitet = 0;
            for (SteuerMappeInhalt.Beleg beleg : belege.values()) {
                Path datei = arbeitsverzeichnis.resolve(beleg.dokumentId() + ".pdf");
                Kopie kopie;
                try (OutputStream ziel = Files.newOutputStream(datei)) {
                    kopie = ablage.kopieren(auftrag.mandant(), beleg.schluessel(), beleg.versionId(), ziel);
                }
                if (!kopie.sha256().equals(beleg.sha256()) || Files.size(datei) != kopie.groesse()) {
                    throw new IllegalStateException("Prüfsumme der archivierten PDF/A-Datei weicht ab");
                }
                dateien.put(beleg.dokumentId(), datei);
                if (!speichern.fortschritt(auftrag, mappe.id(), ++bearbeitet, belege.size())) {
                    throw new IllegalStateException("Steuer-Mappe wurde nicht mehr bearbeitet");
                }
            }

            Path ausgabe = arbeitsverzeichnis.resolve("mappe.pdf");
            SteuerMappePdf.Ergebnis ergebnis;
            try (OutputStream datei = Files.newOutputStream(ausgabe);
                 OutputStream begrenzt = new AusgabeBegrenzer(datei, SteuerMappeGrenzen.MAX_AUSGABE)) {
                ergebnis = pdf.erstellen(mappe.steuerjahr(), inhalt, dateien, begrenzt, arbeitsverzeichnis);
            }
            SteuerMappeGrenzen.seiten(ergebnis.seiten());
            if (Files.size(ausgabe) > SteuerMappeGrenzen.MAX_AUSGABE) {
                throw new Ueberschritten(SteuerMappeGrenzen.Grund.AUSGABE);
            }
            AbgelegteDatei datei = ablage.steuerMappeAblegen(auftrag.mandant(), mappe.id(), ausgabe);
            List<SteuerMappeRepository.Quelle> quellen = inhalt.belege().stream()
                    .flatMap(b -> b.markierungen().stream()
                            .map(m -> new SteuerMappeRepository.Quelle(b.dokumentId(), m.id())))
                    .distinct().toList();
            if (!speichern.fertig(auftrag, mappe, datei, ergebnis.dokumente(), ergebnis.seiten(), quellen)) {
                throw new IllegalStateException("Steuer-Mappe wurde nicht mehr bearbeitet");
            }
            LOG.infof("Steuer-Mappe %s fertig: dokumente=%d seiten=%d groesse=%d", mappe.id(),
                    ergebnis.dokumente(), ergebnis.seiten(), datei.groesse());
            if (!stufeP) {
                benachrichtigung.fertig(auftrag.mandant(), mappe.steuerjahr(), mappe.id());
            }
        } finally {
            try (var dateien = Files.walk(arbeitsverzeichnis)) {
                for (Path datei : dateien.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(datei);
                }
            }
        }
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        auftrag.nutzlast().uuid(MAPPE_ID).ifPresent(id -> speichern.fehlgeschlagen(id, FEHLER));
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, AuftragFehler fehler) {
        nachLetztemFehlversuch(auftrag, fehler.fehlerId());
    }

    static final class AusgabeBegrenzer extends FilterOutputStream {
        private final long maximum;
        private long geschrieben;

        AusgabeBegrenzer(OutputStream ziel, long maximum) {
            super(ziel);
            this.maximum = maximum;
        }

        @Override
        public void write(int b) throws IOException {
            pruefen(1);
            out.write(b);
        }

        @Override
        public void write(byte[] daten, int ab, int laenge) throws IOException {
            pruefen(laenge);
            out.write(daten, ab, laenge);
        }

        private void pruefen(int laenge) {
            if (laenge < 0 || geschrieben > maximum - laenge) {
                throw new Ueberschritten(SteuerMappeGrenzen.Grund.AUSGABE);
            }
            geschrieben += laenge;
        }
    }
}
