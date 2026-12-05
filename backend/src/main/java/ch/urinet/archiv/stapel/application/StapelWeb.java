package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Lese- und Aktionsfälle der Stapel-Web-App. */
@ApplicationScoped
public class StapelWeb {

    private final StapelWebSpeicher speicher;
    private final StapelTrennungSpeicher trennung;
    private final StapelOriginalPort originalPort;
    private final StapelSeitenbildPort seitenbild;
    private final Sichtbarkeit sichtbarkeit;
    private final MandantAufloesung mandant;
    private final KonfigurationLesen konfiguration;
    private final Path arbeitsverzeichnis;

    public StapelWeb(StapelWebSpeicher speicher, StapelTrennungSpeicher trennung,
                     StapelOriginalPort originalPort, StapelSeitenbildPort seitenbild, Sichtbarkeit sichtbarkeit,
                     MandantAufloesung mandant, KonfigurationLesen konfiguration,
                     @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path arbeitsverzeichnis) {
        this.speicher = speicher;
        this.trennung = trennung;
        this.originalPort = originalPort;
        this.seitenbild = seitenbild;
        this.sichtbarkeit = sichtbarkeit;
        this.mandant = mandant;
        this.konfiguration = konfiguration;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
    }

    public List<StapelWebSpeicher.Zusammenfassung> listen(Optional<String> status, Benutzer benutzer) {
        List<StapelWebSpeicher.Zusammenfassung> stapel = speicher.listen(status);
        if (!jahresfreigabeDokumente(benutzer)) {
            return stapel;
        }
        return stapel.stream()
                .map(zusammenfassung -> sichtbareZusammenfassung(zusammenfassung, benutzer))
                .flatMap(Optional::stream)
                .toList();
    }

    public Optional<StapelWebSpeicher.Protokoll> lesen(UUID id, Benutzer benutzer) {
        Optional<StapelWebSpeicher.Protokoll> gelesen = speicher.lesen(id);
        if (gelesen.isEmpty()) {
            return Optional.empty();
        }
        StapelWebSpeicher.Protokoll protokoll = gelesen.get();
        boolean jahresfreigabe = jahresfreigabeDokumente(benutzer);
        List<StapelWebSpeicher.Dokument> sichtbar = sichtbareDokumente(protokoll, benutzer);
        if (jahresfreigabe && sichtbar.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(protokollFiltern(protokoll, sichtbar, jahresfreigabe));
    }

    public Optional<byte[]> vorschau(UUID id, int nummer, Benutzer benutzer) throws IOException, InterruptedException {
        var stapel = trennung.laden(id);
        if (stapel.isEmpty() || nummer < 1 || nummer > stapel.get().seiten().size()) {
            return Optional.empty();
        }
        if (jahresfreigabeDokumente(benutzer)) {
            var protokoll = speicher.lesen(id);
            if (protokoll.isEmpty() || protokoll.get().seiten().stream()
                    .filter(seite -> seite.nummer() == nummer)
                    .noneMatch(seite -> seite.dokumentId() != null
                            && sichtbarkeit.sichtbar(benutzer, seite.dokumentId()))) {
                return Optional.empty();
            }
        }
        Files.createDirectories(arbeitsverzeichnis);
        Path temporär = Files.createTempDirectory(arbeitsverzeichnis, "stapel-vorschau-");
        try {
            Path original = temporär.resolve("original.pdf");
            originalPort.nachArbeitsdateiKopieren(mandant.pruefen(), stapel.get(), original);
            return Optional.of(seitenbild.png(original, nummer));
        } finally {
            dateienLoeschen(temporär);
        }
    }

    public void aktion(UUID id, StapelWebSpeicher.AuftragAktion aktion) {
        speicher.aktion(id, aktion);
    }

    private Optional<StapelWebSpeicher.Zusammenfassung> sichtbareZusammenfassung(
            StapelWebSpeicher.Zusammenfassung zusammenfassung, Benutzer benutzer) {
        Optional<StapelWebSpeicher.Protokoll> gelesen = speicher.lesen(zusammenfassung.id());
        if (gelesen.isEmpty()) {
            return Optional.empty();
        }
        StapelWebSpeicher.Protokoll protokoll = gelesen.get();
        List<StapelWebSpeicher.Dokument> dokumente = sichtbareDokumente(protokoll, benutzer);
        if (dokumente.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(protokollFiltern(protokoll, dokumente, true).stapel());
    }

    private StapelWebSpeicher.Protokoll protokollFiltern(StapelWebSpeicher.Protokoll protokoll,
                                                          List<StapelWebSpeicher.Dokument> dokumente,
                                                          boolean jahresfreigabe) {
        Set<UUID> ids = dokumente.stream().map(StapelWebSpeicher.Dokument::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<StapelWebSpeicher.Seite> seiten = jahresfreigabe
                ? protokoll.seiten().stream()
                        .filter(seite -> seite.dokumentId() != null && ids.contains(seite.dokumentId()))
                        .toList()
                : protokoll.seiten().stream()
                        .map(seite -> seite.dokumentId() == null || ids.contains(seite.dokumentId()) ? seite
                                : new StapelWebSpeicher.Seite(seite.nummer(), seite.typ(), seite.knappLeer(),
                                        null, null))
                        .toList();
        Set<Integer> sichtbareSeiten = seiten.stream()
                .map(StapelWebSpeicher.Seite::nummer)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<StapelWebSpeicher.Meldung> meldungen = jahresfreigabe
                ? protokoll.meldungen().stream()
                        .filter(meldung -> meldung.seite() != null && sichtbareSeiten.contains(meldung.seite()))
                        .toList()
                : protokoll.meldungen();
        boolean vollstaendigSichtbar = dokumente.size() == protokoll.dokumente().size()
                && Integer.valueOf(seiten.size()).equals(protokoll.stapel().seiten());
        StapelWebSpeicher.Zusammenfassung zusammenfassung = jahresfreigabe
                ? zusammenfassungFiltern(protokoll.stapel(), dokumente.size(), seiten, vollstaendigSichtbar)
                : protokoll.stapel();
        return new StapelWebSpeicher.Protokoll(zusammenfassung, seiten, dokumente, meldungen);
    }

    private List<StapelWebSpeicher.Dokument> sichtbareDokumente(StapelWebSpeicher.Protokoll protokoll,
                                                                 Benutzer benutzer) {
        return protokoll.dokumente().stream()
                .filter(dokument -> sichtbarkeit.sichtbar(benutzer, dokument.id()))
                .toList();
    }

    private static StapelWebSpeicher.Zusammenfassung zusammenfassungFiltern(
            StapelWebSpeicher.Zusammenfassung wert, int dokumente, List<StapelWebSpeicher.Seite> seiten,
            boolean vollstaendigSichtbar) {
        return new StapelWebSpeicher.Zusammenfassung(wert.id(), wert.profil(), wert.status(), wert.empfangen(),
                wert.sha256(), wert.groesse(), seiten.size(), zaehlen(seiten, "INHALT"), zaehlen(seiten, "TRENN"),
                zaehlen(seiten, "ORDNER"), zaehlen(seiten, "LEER"), dokumente,
                vollstaendigSichtbar ? wert.bilanzOk() : null);
    }

    private static Integer zaehlen(List<StapelWebSpeicher.Seite> seiten, String typ) {
        return (int) seiten.stream().filter(seite -> typ.equals(seite.typ())).count();
    }

    private boolean jahresfreigabeDokumente(Benutzer benutzer) {
        return benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT;
    }

    private static void dateienLoeschen(Path verzeichnis) throws IOException {
        if (!Files.exists(verzeichnis)) {
            return;
        }
        try (Stream<Path> pfade = Files.walk(verzeichnis)) {
            for (Path pfad : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(pfad);
            }
        }
    }
}
