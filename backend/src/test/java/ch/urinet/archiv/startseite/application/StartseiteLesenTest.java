package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.ElementZustand;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class StartseiteLesenTest {

    @Test
    void liefertNurSichtbareElementeAusDerAnpassung() {
        Startseitenanpassung.ElementStatus sichtbar = new Startseitenanpassung.ElementStatus(
                StartseitenElement.SUCHE, ElementZustand.FAVORIT, 1);
        Startseitenanpassung.ElementStatus verborgen = new Startseitenanpassung.ElementStatus(
                StartseitenElement.VERWALTUNG_BENUTZER, ElementZustand.FAVORIT, 2);
        StartseitenSpeicher speicher = new StartseitenSpeicher() {
            @Override
            public Eintrag lesen(String benutzer) {
                assertThat(benutzer).isEqualTo("test-benutzer");
                return new Eintrag(true, 3, Instant.parse("2026-12-01T10:00:00Z"), List.of(sichtbar, verborgen));
            }

            @Override
            public Eintrag ersetzen(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                                    Set<StartseitenElement> sichtbareElemente) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean zuruecksetzen(String benutzer, int erwarteteVersion) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void entfernen(String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ElementSichtbarkeit sichtbarkeit = (benutzer, mandant) -> {
            assertThat(benutzer).isEqualTo(new Benutzer("test-benutzer", Rolle.INHABER));
            assertThat(mandant).isEqualTo(new MandantCode("urinet"));
            return Set.of(StartseitenElement.SUCHE);
        };
        var ergebnis = new StartseiteLesen(speicher, sichtbarkeit).lesen(
                new Benutzer("test-benutzer", Rolle.INHABER), new MandantCode("urinet"));

        assertThat(ergebnis.elemente()).containsExactly(sichtbar);
        assertThat(ergebnis.katalog()).extracting(StartseiteLesen.Katalogelement::id)
                .containsExactly(StartseitenElement.SUCHE);
        assertThat(ergebnis.katalog()).containsExactly(
                new StartseiteLesen.Katalogelement(StartseitenElement.SUCHE, StartseitenElement.SUCHE.eingefuehrt()));
    }
}
