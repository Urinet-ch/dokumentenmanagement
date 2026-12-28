package ch.urinet.archiv.sicherheit.adapter.out.protokoll;

import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsprotokollGrenze;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Grund;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class KlassifizierungsZugangsverweigerungProtokollTest {

    private static final String TOKEN_ID = "testtoken123";

    @Test
    void schreibtNurTokenKennungGrundUndPfadklasse() {
        AtomicReference<ZugriffEintrag> geschrieben = new AtomicReference<>();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(protokoll(geschrieben, false),
                (fehlerId, benutzer, dokument, aktion, ursache) -> {
                    throw new AssertionError("Kein Protokollfehler erwartet");
                }, new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()));

        melder.verweigert(Optional.of("token:" + TOKEN_ID), Pfadklasse.ABHOLEN, Grund.TAILNET);

        assertThat(geschrieben.get()).satisfies(eintrag -> {
            assertThat(eintrag.benutzer()).contains("token:" + TOKEN_ID);
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.VERWEIGERT);
            assertThat(eintrag.details().grund()).isEqualTo("LOKALE_KLASSIFIZIERUNG");
            assertThat(eintrag.details().fehlercode()).isEqualTo("TAILNET");
            assertThat(eintrag.details().kanal()).isEqualTo("KLASSIFIZIERUNG_ABHOLEN");
        });
    }

    @Test
    void protokolliertOhneTokenKennungNicht() {
        AtomicReference<ZugriffEintrag> geschrieben = new AtomicReference<>();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(protokoll(geschrieben, false),
                (fehlerId, benutzer, dokument, aktion, ursache) -> {
                    throw new AssertionError("Kein Protokollfehler erwartet");
                }, new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()));

        melder.verweigert(Optional.of("benutzer-ohne-token"), Pfadklasse.ABHOLEN, Grund.TAILNET);

        assertThat(geschrieben).hasValue(null);
    }

    @Test
    void protokollfehlerAendertDieVerweigerungNichtUndWirdGemeldet() {
        AtomicReference<UUID> fehlerId = new AtomicReference<>();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(protokoll(new AtomicReference<>(), true),
                (id, benutzer, dokument, aktion, ursache) -> fehlerId.set(id),
                new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()));

        melder.verweigert(Optional.of("token:" + TOKEN_ID), Pfadklasse.ABHOLEN, Grund.TAILNET);

        assertThat(fehlerId.get()).isNotNull();
    }

    private static ZugriffProtokoll protokoll(AtomicReference<ZugriffEintrag> geschrieben, boolean fehler) {
        return new ZugriffProtokoll() {
            @Override
            public void schreiben(ZugriffEintrag eintrag) {
                geschrieben.set(eintrag);
            }

            @Override
            public void schreibenVerweigerung(ZugriffEintrag eintrag) {
                if (fehler) {
                    throw new IllegalStateException("synthetischer Schreibfehler");
                }
                geschrieben.set(eintrag);
            }

            @Override
            public void schreiben(ch.urinet.archiv.mandant.domain.MandantCode mandant, ZugriffEintrag eintrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                           Optional<String> aktion, RuntimeException ursache) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
