package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartseiteZuruecksetzenTest {

    @Test
    void gibtBenutzerkennungUndErwarteteVersionAnSpeicherWeiter() {
        SpeicherAttrappe speicher = new SpeicherAttrappe(true);

        new StartseiteZuruecksetzen(speicher).zuruecksetzen(
                new Benutzer("test-benutzer", Rolle.INHABER), 37);

        assertThat(speicher.benutzer).isEqualTo("test-benutzer");
        assertThat(speicher.erwarteteVersion).isEqualTo(37);
    }

    @Test
    void meldetVersionskonfliktWennSpeicherZuruecksetzenAblehnt() {
        SpeicherAttrappe speicher = new SpeicherAttrappe(false);

        assertThatThrownBy(() -> new StartseiteZuruecksetzen(speicher).zuruecksetzen(
                new Benutzer("test-benutzer", Rolle.INHABER), 37))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
    }

    private static final class SpeicherAttrappe implements StartseitenSpeicher {
        private final boolean zuruecksetzenErfolgreich;
        private String benutzer;
        private int erwarteteVersion;

        private SpeicherAttrappe(boolean zuruecksetzenErfolgreich) {
            this.zuruecksetzenErfolgreich = zuruecksetzenErfolgreich;
        }

        @Override
        public Eintrag lesen(String benutzer) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Eintrag ersetzen(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                                Set<StartseitenElement> sichtbar) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean zuruecksetzen(String benutzer, int erwarteteVersion) {
            this.benutzer = benutzer;
            this.erwarteteVersion = erwarteteVersion;
            return zuruecksetzenErfolgreich;
        }

        @Override
        public void entfernen(String benutzer) {
            throw new UnsupportedOperationException();
        }
    }
}
