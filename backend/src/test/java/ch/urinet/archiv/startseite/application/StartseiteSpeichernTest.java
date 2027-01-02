package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.domain.ElementZustand;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartseiteSpeichernTest {

    private static final Benutzer BENUTZER = new Benutzer("test-benutzer", Rolle.INHABER);
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Instant GEAENDERT_AM = Instant.parse("2026-12-01T10:00:00Z");
    private static final Set<StartseitenElement> SICHTBARE_ELEMENTE = Set.of(StartseitenElement.SUCHE);

    @Test
    void lehntNullAlsElementlisteMitAnfrageUngueltigAbOhneZuSpeichern() {
        Testaufbau aufbau = aufbau(SICHTBARE_ELEMENTE);

        assertThatThrownBy(() -> aufbau.speichern().speichern(BENUTZER, MANDANT, 7, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(aufbau.ersetzungen()).isEmpty();
    }

    @Test
    void lehntNullAlsListeneintragMitNichtErlaubtAbOhneZuSpeichern() {
        Testaufbau aufbau = aufbau(SICHTBARE_ELEMENTE);

        assertThatThrownBy(() -> aufbau.speichern().speichern(BENUTZER, MANDANT, 7,
                        Collections.singletonList(null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThat(aufbau.ersetzungen()).isEmpty();
    }

    @Test
    void lehntNichtSichtbaresElementMitNichtErlaubtAbOhneZuSpeichern() {
        Testaufbau aufbau = aufbau(SICHTBARE_ELEMENTE);
        Startseitenanpassung.ElementStatus nichtSichtbar = new Startseitenanpassung.ElementStatus(
                StartseitenElement.VERWALTUNG_BENUTZER, ElementZustand.FAVORIT, 1);

        assertThatThrownBy(() -> aufbau.speichern().speichern(BENUTZER, MANDANT, 7, List.of(nichtSichtbar)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThat(aufbau.ersetzungen()).isEmpty();
    }

    @Test
    void prueftSichtbarkeitFuerBenutzerUndMandantUndSpeichertMitBenutzerUndVersion() {
        Testaufbau aufbau = aufbau(SICHTBARE_ELEMENTE);
        Startseitenanpassung.ElementStatus favorit = new Startseitenanpassung.ElementStatus(
                StartseitenElement.SUCHE, ElementZustand.FAVORIT, 1);

        StartseiteLesen.Ergebnis ergebnis = aufbau.speichern()
                .speichern(BENUTZER, MANDANT, 7, List.of(favorit));

        assertThat(aufbau.sichtbarkeitsabfragen()).containsExactly(new Sichtbarkeitsabfrage(BENUTZER, MANDANT));
        assertThat(aufbau.ersetzungen()).containsExactly(new Ersetzung(
                BENUTZER.id(), 7, new Startseitenanpassung(List.of(favorit)), SICHTBARE_ELEMENTE));
        assertThat(ergebnis).isEqualTo(new StartseiteLesen.Ergebnis(true, 8, GEAENDERT_AM, List.of(favorit),
                List.of(new StartseiteLesen.Katalogelement(
                        StartseitenElement.SUCHE, StartseitenElement.SUCHE.eingefuehrt()))));
    }

    private static Testaufbau aufbau(Set<StartseitenElement> sichtbar) {
        List<Ersetzung> ersetzungen = new ArrayList<>();
        List<Sichtbarkeitsabfrage> sichtbarkeitsabfragen = new ArrayList<>();
        StartseitenSpeicher speicher = new StartseitenSpeicher() {
            @Override
            public Eintrag lesen(String benutzer) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Eintrag ersetzen(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                                    Set<StartseitenElement> sichtbareElemente) {
                ersetzungen.add(new Ersetzung(benutzer, erwarteteVersion, anpassung, sichtbareElemente));
                return new Eintrag(true, erwarteteVersion + 1, GEAENDERT_AM, anpassung.elemente());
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
            sichtbarkeitsabfragen.add(new Sichtbarkeitsabfrage(benutzer, mandant));
            return sichtbar;
        };
        return new Testaufbau(
                new StartseiteSpeichern(speicher, sichtbarkeit, new StartseiteLesen(speicher, sichtbarkeit)),
                ersetzungen, sichtbarkeitsabfragen);
    }

    private record Ersetzung(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                             Set<StartseitenElement> sichtbareElemente) {
    }

    private record Sichtbarkeitsabfrage(Benutzer benutzer, MandantCode mandant) {
    }

    private record Testaufbau(StartseiteSpeichern speichern, List<Ersetzung> ersetzungen,
                              List<Sichtbarkeitsabfrage> sichtbarkeitsabfragen) {
    }
}
