package ch.urinet.archiv.sicherheit.adapter.out.protokoll;

import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsprotokollGrenze;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Grund;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class KlassifizierungsZugangsverweigerungProtokollTest {

    private static final String TOKEN_ID = "testtoken123";

    @Test
    void schreibtTokenMandantQuelladresseGrundUndPfadklasse() {
        AtomicReference<ZugriffEintrag> geschrieben = new AtomicReference<>();
        AtomicReference<MandantCode> mandant = new AtomicReference<>();
        var registry = new SimpleMeterRegistry();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(protokoll(geschrieben, mandant, false),
                (fehlerId, benutzer, dokument, aktion, ursache) -> {
                    throw new AssertionError("Kein Protokollfehler erwartet");
                }, new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()), registry);

        melder.verweigert(Optional.of("token:" + TOKEN_ID), Optional.of("vhf-gsk"), Pfadklasse.ABHOLEN,
                Grund.TAILNET, Optional.of("203.0.113.17"));

        assertThat(mandant.get()).isEqualTo(new MandantCode("vhf-gsk"));
        assertThat(geschrieben.get()).satisfies(eintrag -> {
            assertThat(eintrag.benutzer()).contains("token:" + TOKEN_ID);
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.VERWEIGERT);
            assertThat(eintrag.ip()).contains(IpAdresse.aus("203.0.113.17").orElseThrow().gekuerzt());
            assertThat(eintrag.details().grund()).isEqualTo("LOKALE_KLASSIFIZIERUNG");
            assertThat(eintrag.details().fehlercode()).isEqualTo("TAILNET");
            assertThat(eintrag.details().kanal()).isEqualTo("KLASSIFIZIERUNG_ABHOLEN");
        });
    }

    @Test
    void protokolliertOhneTokenKennungNicht() {
        AtomicReference<ZugriffEintrag> geschrieben = new AtomicReference<>();
        var registry = new SimpleMeterRegistry();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(protokoll(geschrieben, new AtomicReference<>(),
                false),
                (fehlerId, benutzer, dokument, aktion, ursache) -> {
                    throw new AssertionError("Kein Protokollfehler erwartet");
                }, new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()), registry);

        melder.verweigert(Optional.of("benutzer-ohne-token"), Optional.of("urinet"), Pfadklasse.ABHOLEN,
                Grund.TAILNET, Optional.empty());

        assertThat(geschrieben).hasValue(null);
    }

    @Test
    void protokollfehlerAendertDieVerweigerungNichtUndWirdGemeldet() {
        AtomicReference<UUID> fehlerId = new AtomicReference<>();
        var registry = new SimpleMeterRegistry();
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(
                protokoll(new AtomicReference<>(), new AtomicReference<>(), true),
                (id, benutzer, dokument, aktion, ursache) -> fehlerId.set(id),
                new KlassifizierungsZugangsprotokollGrenze(6, 10, java.time.Clock.systemUTC()), registry);

        melder.verweigert(Optional.of("token:" + TOKEN_ID), Optional.of("urinet"), Pfadklasse.ABHOLEN,
                Grund.TAILNET, Optional.empty());

        assertThat(fehlerId.get()).isNotNull();
    }

    @Test
    void protokolliertNurBisZurKonfiguriertenGrenze() {
        AtomicReference<ZugriffEintrag> geschrieben = new AtomicReference<>();
        AtomicReference<MandantCode> mandant = new AtomicReference<>();
        AtomicInteger protokollierte = new AtomicInteger();
        var registry = new SimpleMeterRegistry();
        var begrenztesProtokoll = new ZugriffProtokoll() {
            @Override
            public void schreiben(ZugriffEintrag eintrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void schreiben(MandantCode zielmandant, ZugriffEintrag eintrag) {
                mandant.set(zielmandant);
                protokollierte.incrementAndGet();
                geschrieben.set(eintrag);
            }

            @Override
            public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                           Optional<String> aktion, RuntimeException ursache) {
                throw new UnsupportedOperationException();
            }
        };
        var melder = new KlassifizierungsZugangsverweigerungProtokoll(begrenztesProtokoll,
                (fehlerId, benutzer, dokument, aktion, ursache) -> {
                    throw new AssertionError("Kein Protokollfehler erwartet");
                }, new KlassifizierungsZugangsprotokollGrenze(1, 10, java.time.Clock.systemUTC()), registry);

        for (int i = 0; i < 3; i++) {
            melder.verweigert(Optional.of("token:" + TOKEN_ID), Optional.of("urinet"), Pfadklasse.ABHOLEN,
                    Grund.TAILNET, Optional.empty());
        }

        assertThat(protokollierte).hasValue(1);
        assertThat(mandant.get()).isEqualTo(new MandantCode("urinet"));
        assertThat(geschrieben.get()).isNotNull();
        var zaehler = registry.get(KlassifizierungsZugangsverweigerungProtokoll.METRIK_UNTERDRUECKT).counter();
        assertThat(zaehler.count()).isEqualTo(2);
        assertThat(zaehler.getId().getTags()).extracting(Tag::getKey).isEmpty();
    }

    private static ZugriffProtokoll protokoll(AtomicReference<ZugriffEintrag> geschrieben,
                                              AtomicReference<MandantCode> mandant, boolean fehler) {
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
            public void schreiben(MandantCode zielmandant, ZugriffEintrag eintrag) {
                if (fehler) {
                    throw new IllegalStateException("synthetischer Schreibfehler");
                }
                mandant.set(zielmandant);
                geschrieben.set(eintrag);
            }

            @Override
            public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                           Optional<String> aktion, RuntimeException ursache) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
