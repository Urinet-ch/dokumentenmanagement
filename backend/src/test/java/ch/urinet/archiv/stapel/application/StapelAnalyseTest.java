package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.AuftragFehler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StapelAnalyseTest {
    @TempDir Path temp;
    private final UUID id = UUID.randomUUID();
    private final Auftrag auftrag = new Auftrag(1, new MandantCode("urinet"), StapelAuftragstypen.ANALYSE,
            new Nutzlast(Map.of("stapelId", id)), 0);
    private final Speicher speicher = new Speicher();
    private int analysen;
    private boolean analyseUnterbrechen;
    private String kopieHash = "a".repeat(64);
    private long kopieGroesse = 10;
    private MandantCode kopieMandant;

    @Test
    void analysiertNurNachPruefsummenvergleichUndIstIdempotent() throws Exception {
        var analyse = analyse();
        analyse.ausfuehren(auftrag);
        assertThat(analysen).isEqualTo(1);
        assertThat(speicher.ergebnis).hasSize(1);
        for (String status : List.of("ANALYSIERT", "GETRENNT", "ANGEHALTEN", "ABGESCHLOSSEN", "VERWORFEN")) {
            speicher.status = status;
            analyse.ausfuehren(auftrag);
        }
        assertThat(analysen).isEqualTo(1);
    }

    @Test
    void veraenderteAblageWirdNichtAnalysiert() {
        kopieHash = "b".repeat(64);
        assertThatThrownBy(() -> analyse().ausfuehren(auftrag)).isInstanceOf(IllegalStateException.class);
        assertThat(analysen).isZero();
        assertThat(speicher.ergebnis).isNull();
    }

    @Test
    void abweichendeGroesseWirdNichtAnalysiert() {
        kopieGroesse = 11;
        assertThatThrownBy(() -> analyse().ausfuehren(auftrag)).isInstanceOf(IllegalStateException.class);
        assertThat(analysen).isZero();
        assertThat(speicher.ergebnis).isNull();
    }

    @Test
    void laedtDasOriginalImMandantenDesAuftrags() throws Exception {
        analyse().ausfuehren(auftrag);
        assertThat(kopieMandant).isEqualTo(auftrag.mandant());
    }

    @Test
    void arbeitsdateiWirdAuchBeiFehlerAufgeraeumt() throws Exception {
        kopieHash = "b".repeat(64);
        assertThatThrownBy(() -> analyse().ausfuehren(auftrag)).isInstanceOf(IllegalStateException.class);
        assertArbeitsverzeichnisLeer();

        kopieHash = "a".repeat(64);
        analyse().ausfuehren(auftrag);
        assertArbeitsverzeichnisLeer();
    }

    @Test
    void arbeitsdateiWirdNachUnterbruchGeloescht() throws Exception {
        analyseUnterbrechen = true;
        assertThatThrownBy(() -> analyse().ausfuehren(auftrag)).isInstanceOf(InterruptedException.class);
        assertArbeitsverzeichnisLeer();
    }

    private void assertArbeitsverzeichnisLeer() throws Exception {
        try (var dateien = Files.list(temp.resolve("stapel"))) {
            assertThat(dateien).isEmpty();
        }
    }

    @Test
    void zeitgrenzenMeldungWirdWertefreiInsStapelprotokollUebernommen() {
        UUID fehlerId = UUID.randomUUID();

        analyse().nachLetztemFehlversuch(auftrag, new AuftragFehler("zeitgrenze", fehlerId, null));

        assertThat(speicher.meldung).isEqualTo("Gesamtzeitgrenze der Stapelanalyse überschritten");
    }

    private StapelAnalyse analyse() {
        AblagePort ablage = (AblagePort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, args) -> {
                    if (!methode.getName().equals("sicherungsKopie")) {
                        throw new UnsupportedOperationException(methode.getName());
                    }
                    kopieMandant = (MandantCode) args[0];
                    return new Kopie(kopieHash, kopieGroesse);
                });
        SeitenAnalysePort seiten = (datei, schwelle) -> {
            analysen++;
            if (analyseUnterbrechen) {
                throw new InterruptedException("synthetischer Abbruch");
            }
            return List.of(new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, null, BigDecimal.ONE));
        };
        return new StapelAnalyse(speicher, seiten, ablage, temp.toString());
    }

    private class Speicher implements StapelAnalyseSpeicher {
        String status = "EMPFANGEN";
        List<AnalysierteSeite> ergebnis;
        String meldung;

        @Override
        public Stand laden(UUID stapel) {
            return new Stand(status, StapelSchluessel.eingang(id), "version", "a".repeat(64), 10,
                    new BigDecimal("0.005"));
        }

        @Override
        public void speichern(Auftrag auftrag, UUID stapel, List<AnalysierteSeite> seiten) {
            ergebnis = seiten;
        }

        @Override
        public void fehlgeschlagen(UUID stapel, String meldung) {
            this.meldung = meldung;
        }
    }
}
