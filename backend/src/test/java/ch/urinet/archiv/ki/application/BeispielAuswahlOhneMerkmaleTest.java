package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.Beispiel;
import ch.urinet.archiv.ki.domain.BeispielSicht;
import ch.urinet.archiv.ki.domain.ErfassungMandant;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.Merkmale;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnis;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BeispielAuswahlOhneMerkmaleTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final ErfassungMandant EIGENE = new ErfassungMandant("Urinet", null, List.of(), Set.of());
    private static final String TEXT = "Synthetischer Text ohne erkennbare Angaben.";

    private static final class AufzeichnenderPort implements KiBeispielPort {
        int kandidatenAufrufe;
        int neuesteAufrufe;
        int neuesteAnzahl;
        BeispielSicht neuesteSicht;
        boolean neuesteFehler;

        @Override
        public Optional<Lernstand> lernstand(UUID dokumentId) {
            return Optional.empty();
        }

        @Override
        public Optional<String> erfasser(UUID dokumentId) {
            return Optional.empty();
        }

        @Override
        public void speichern(Neu beispiel) {
        }

        @Override
        public List<Beispiel> kandidaten(Merkmale merkmale, BeispielSicht sicht, int hoechstens) {
            kandidatenAufrufe++;
            return List.of();
        }

        @Override
        public List<Beispiel> neueste(BeispielSicht sicht, int anzahl) {
            neuesteAufrufe++;
            neuesteSicht = sicht;
            neuesteAnzahl = anzahl;
            if (neuesteFehler) {
                throw new IllegalStateException("Beispiele nicht lesbar");
            }
            return List.of(new Beispiel(1, "KORRESPONDENZ", Map.of(Feld.TITEL, "Neueste"), Merkmale.KEINE,
                    "NORMAL", null, Instant.EPOCH));
        }
    }

    private static BenutzerVerzeichnis verzeichnis() {
        return new BenutzerVerzeichnis() {
            @Override
            public Optional<VerzeichnisEintrag> letzter(Optional<MandantCode> mandant, String benutzer) {
                return Optional.empty();
            }

            @Override
            public void einfuegen(Optional<MandantCode> mandant, Neu neu) {
            }

            @Override
            public List<VerzeichnisEintrag> liste() {
                return List.of();
            }

            @Override
            public void sperren(Optional<MandantCode> mandant, String benutzer, Sperre sperre) {
            }
        };
    }

    private static String auswahl(AufzeichnenderPort port, boolean aktiv) {
        return new BeispielAuswahl(port, verzeichnis(), new BeispielSchalter(aktiv), Duration.ofMillis(100))
                .fuer(UUID.randomUUID(), URINET, TEXT, Optional.empty(), EIGENE);
    }

    @Test
    void beiTextOhneMerkmaleWerdenNurDieNeuestenAbgefragtUndAlsSolcheAusgegeben() {
        AufzeichnenderPort port = new AufzeichnenderPort();

        String prompt = auswahl(port, true);

        assertThat(port.kandidatenAufrufe).isZero();
        assertThat(port.neuesteAufrufe).isEqualTo(1);
        assertThat(port.neuesteSicht).isEqualTo(new BeispielSicht("", true, false));
        assertThat(port.neuesteAnzahl).isEqualTo(5);
        assertThat(prompt).startsWith("Bei den neuesten früheren Belegen, ohne gleiche Merkmale")
                .contains("titel=\"Neueste\"");
    }

    @Test
    void ohneSchalterWerdenKeineBeispieleAusgegeben() {
        AufzeichnenderPort port = new AufzeichnenderPort();

        assertThat(auswahl(port, false)).isEmpty();
        assertThat(port.kandidatenAufrufe).isZero();
        assertThat(port.neuesteAufrufe).isEqualTo(1);
    }

    @Test
    void fehlerBeimLesenDerNeuestenBeispieleErgibtLeereAusgabe() {
        AufzeichnenderPort port = new AufzeichnenderPort();
        port.neuesteFehler = true;

        assertThat(auswahl(port, true)).isEmpty();
        assertThat(port.kandidatenAufrufe).isZero();
        assertThat(port.neuesteAufrufe).isEqualTo(1);
    }
}
