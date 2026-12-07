package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.benutzer.application.BenutzerLesen;
import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JahresfreigabeVerwaltungTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final String TREUHAENDER = "synthetischer-treuhaender";

    @Test
    void erteiltFreigabeNurAnAktivenTreuhander() {
        Aufzeichnung repository = new Aufzeichnung();
        JahresfreigabeVerwaltung verwaltung = verwaltung(repository, BenutzerStatus.AKTIV,
                Set.of(Rolle.TREUHAENDER), false);

        verwaltung.freigeben(new Benutzer("synthetischer-inhaber", Rolle.INHABER), MANDANT, 2025,
                " " + TREUHAENDER + " ");

        assertThat(repository.treuhaender).isEqualTo(TREUHAENDER);
        assertThat(repository.freigegeben).isTrue();
    }

    @Test
    void lehntFehlendenInaktivenOderFalschGerolltenTreuhanderAb() {
        for (BenutzerStatus status : Set.of(BenutzerStatus.EINGELADEN, BenutzerStatus.GESPERRT,
                BenutzerStatus.DEAKTIVIERT)) {
            pruefeAbgelehnt(verwaltung(new Aufzeichnung(), status, Set.of(Rolle.TREUHAENDER), false));
        }
        pruefeAbgelehnt(verwaltung(new Aufzeichnung(), BenutzerStatus.AKTIV, Set.of(Rolle.INHABER), false));
        pruefeAbgelehnt(verwaltung(new Aufzeichnung(), BenutzerStatus.AKTIV, Set.of(Rolle.TREUHAENDER), true));

        BenutzerLesen unbekannt = new BenutzerLesen(null, null, null, null) {
            @Override
            public BenutzerAnsicht lesen(String id) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
        };
        pruefeAbgelehnt(new JahresfreigabeVerwaltung(new Aufzeichnung(), unbekannt, Clock.systemUTC()));
    }

    @Test
    void identitaetsdienstAusfallWirdNichtAlsUngueltigeKennungVerschluckt() {
        BenutzerLesen ausgefallen = new BenutzerLesen(null, null, null, null) {
            @Override
            public BenutzerAnsicht lesen(String id) {
                throw new FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        };
        JahresfreigabeVerwaltung verwaltung = new JahresfreigabeVerwaltung(
                new Aufzeichnung(), ausgefallen, Clock.systemUTC());

        assertThatThrownBy(() -> verwaltung.freigeben(
                new Benutzer("synthetischer-inhaber", Rolle.INHABER), MANDANT, 2025, TREUHAENDER))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.IDENTITAETSDIENST_FEHLER);
    }

    private static void pruefeAbgelehnt(JahresfreigabeVerwaltung verwaltung) {
        Benutzer inhaber = new Benutzer("synthetischer-inhaber", Rolle.INHABER);
        assertThatThrownBy(() -> verwaltung.freigeben(inhaber, MANDANT, 2025, TREUHAENDER))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG);
        assertThatThrownBy(() -> verwaltung.widerrufen(inhaber, MANDANT, 2025, TREUHAENDER))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG);
    }

    private static JahresfreigabeVerwaltung verwaltung(Aufzeichnung repository, BenutzerStatus status,
                                                        Set<Rolle> rollen, boolean rollenkonflikt) {
        BenutzerLesen lesen = new BenutzerLesen(null, null, null, null) {
            @Override
            public BenutzerAnsicht lesen(String id) {
                return new BenutzerAnsicht(id, "", "", "", "", rollen, rollenkonflikt, status, false, false,
                        false, 0, false, null, null, null, "", "", "");
            }
        };
        return new JahresfreigabeVerwaltung(repository, lesen, Clock.systemUTC());
    }

    private static final class Aufzeichnung implements JahresfreigabeRepository {
        private boolean freigegeben;
        private String treuhaender;

        @Override
        public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
            return Optional.empty();
        }

        @Override
        public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            freigegeben = true;
            treuhaender = treuhaenderId;
        }

        @Override
        public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            freigegeben = false;
            treuhaender = treuhaenderId;
        }
    }
}
