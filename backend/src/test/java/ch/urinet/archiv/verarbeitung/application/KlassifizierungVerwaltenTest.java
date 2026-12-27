package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Sperre;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KlassifizierungVerwaltenTest {

    @Test
    void abweichendePromptOderSchemaversionWirdVorSperrenpruefungAbgelehnt() {
        Port port = new Port();
        KlassifizierungVerwalten verwalten = verwalten(port, null);

        for (String[] versionen : List.of(
                new String[] {"veraltet", Vorschlagsdatei.FORMAT},
                new String[] {ErfassungPrompt.VERSION, "veraltet"})) {
            assertThatThrownBy(() -> verwalten.vorschlagZurueckschreiben("token", UUID.randomUUID(),
                    versionen[0], versionen[1], 1, new byte[0]))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_ABWEICHEND));
        }
        assertThat(port.sperrenAbfragen).isZero();
    }

    @Test
    void abgelaufeneOderFremdeSperreWirdNichtZurueckgeschrieben() {
        Port abgelaufen = new Port();
        abgelaufen.sperre = Optional.of(sperre(false, 4, 4, "EINGANGSKORB", false));
        assertThatThrownBy(() -> verwalten(abgelaufen, null).vorschlagZurueckschreiben("token",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG));

        Port fremdesToken = new Port();
        assertThatThrownBy(() -> verwalten(fremdesToken, null).vorschlagZurueckschreiben("fremd",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG));
    }

    @Test
    void zwischenzeitlichGeaendertesDokumentWirdNichtZurueckgeschrieben() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 5, "EINGANGSKORB", false));

        assertThatThrownBy(() -> verwalten(port, null).vorschlagZurueckschreiben("token", UUID.randomUUID(),
                ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.DOKUMENT_GEAENDERT));
    }

    @Test
    void bestaetigtesDokumentWirdNichtZurueckgeschrieben() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 4, "EINGANGSKORB", true));

        assertThatThrownBy(() -> verwalten(port, null).vorschlagZurueckschreiben("token", UUID.randomUUID(),
                ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.DOKUMENT_GEAENDERT));
        assertThat(port.vorschlaegeGespeichert).isFalse();
    }

    @Test
    void ungueltigeVorschlagsdateiAntwortet422OhneSpeichern() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 4, "EINGANGSKORB", false));
        VorschlagsdateiPort ungueltig = new VorschlagsdateiPort() {
            @Override
            public Vorschlagsdatei lesen(byte[] bytes) {
                throw new IllegalArgumentException("ungültig");
            }

            @Override
            public byte[] schreiben(Vorschlagsdatei datei) {
                throw new UnsupportedOperationException();
            }
        };

        assertThatThrownBy(() -> verwalten(port, ungueltig).vorschlagZurueckschreiben("token",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VORSCHLAG_UNGUELTIG));
        assertThat(port.vorschlaegeGespeichert).isFalse();
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei) {
        MandantCode code = new MandantCode("urinet");
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(code), c -> Optional.of(c.schema()));
        return new KlassifizierungVerwalten(port, null, mandant, null, datei, null, null);
    }

    private static Sperre sperre(boolean gueltig, int dokumentVersion, int aktuelleVersion,
                                 String status, boolean bestaetigt) {
        return new Sperre(UUID.randomUUID(), UUID.randomUUID(), "OFFEN", gueltig, dokumentVersion, aktuelleVersion,
                status, bestaetigt, false, "a".repeat(64), "application/pdf", 1);
    }

    private static final class Port implements KlassifizierungPort {
        private Optional<Sperre> sperre = Optional.empty();
        private int sperrenAbfragen;
        private boolean vorschlaegeGespeichert;

        @Override
        public List<Abholung> abholen(String tokenId, int anzahl) {
            return List.of();
        }

        @Override
        public List<UUID> gescheiterte(List<UUID> dokumente) {
            return List.of();
        }

        @Override
        public Optional<Sperre> sperreLaden(String tokenId, UUID sperreId, boolean sperren) {
            sperrenAbfragen++;
            return sperre;
        }

        @Override
        public boolean vorschlagSichern(String tokenId, UUID sperreId, int erwarteteVersion, String json, String modell) {
            vorschlaegeGespeichert = true;
            return true;
        }

        @Override
        public boolean freigeben(String tokenId, UUID sperreId, boolean ohneErgebnis) {
            return false;
        }

        @Override
        public void sperrenAufheben(UUID dokumentId) {
            throw new UnsupportedOperationException();
        }
    }
}
