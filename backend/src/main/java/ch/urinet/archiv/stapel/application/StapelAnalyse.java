package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@ApplicationScoped
public class StapelAnalyse implements AuftragHandler {
    private final StapelAnalyseSpeicher speichern;
    private final SeitenAnalysePort analyse;
    private final AblagePort ablage;
    private final Path arbeit;

    public StapelAnalyse(StapelAnalyseSpeicher speichern, SeitenAnalysePort analyse, AblagePort ablage,
                         @ConfigProperty(name = "archiv.arbeit.verzeichnis") String arbeit) {
        this.speichern = speichern;
        this.analyse = analyse;
        this.ablage = ablage;
        this.arbeit = Path.of(arbeit).resolve("stapel");
    }

    @Override
    public AuftragTyp typ() {
        return StapelAuftragstypen.ANALYSE;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        UUID id = auftrag.nutzlast().uuid("stapelId")
                .orElseThrow(() -> new IllegalArgumentException("Nutzlast ohne stapelId"));
        var stand = speichern.laden(id);
        if (java.util.Set.of("ANALYSIERT", "GETRENNT", "ANGEHALTEN", "ABGESCHLOSSEN", "VERWORFEN")
                .contains(stand.status())) {
            return;
        }
        if (!"EMPFANGEN".equals(stand.status()) || stand.version() == null
                || !StapelSchluessel.eingang(id).equals(stand.schluessel())) {
            throw new IllegalStateException("Stapel kann nicht analysiert werden");
        }
        Files.createDirectories(arbeit);
        Path datei = Files.createTempFile(arbeit, "analyse-", ".pdf");
        try {
            Kopie kopie;
            try (OutputStream ausgabe = Files.newOutputStream(datei)) {
                kopie = ablage.sicherungsKopie(auftrag.mandant(), stand.schluessel(), stand.version(), ausgabe);
            }
            if (!stand.sha256().equals(kopie.sha256()) || stand.groesse() != kopie.groesse()) {
                throw new IllegalStateException("Prüfsumme oder Grösse des Stapel-Originals stimmt nicht");
            }
            var seiten = analyse.analysieren(datei, stand.schwelle());
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Analyse unterbrochen");
            }
            speichern.speichern(auftrag, id, seiten);
        } finally {
            Files.deleteIfExists(datei);
        }
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, UUID fehlerId) {
        nachLetztemFehlversuch(auftrag, new AuftragFehler("fehlgeschlagen", fehlerId, null));
    }

    @Override
    public void nachLetztemFehlversuch(Auftrag auftrag, AuftragFehler fehler) {
        String meldung = "zeitgrenze".equals(fehler.art())
                || fehler.ursache() != null
                && fehler.ursache().contains("Gesamtzeitgrenze der Stapelanalyse überschritten")
                ? "Gesamtzeitgrenze der Stapelanalyse überschritten"
                : "Analyse gescheitert (Fehler-ID " + fehler.fehlerId() + ").";
        auftrag.nutzlast().uuid("stapelId").ifPresent(id -> speichern.fehlgeschlagen(id, meldung));
    }
}
