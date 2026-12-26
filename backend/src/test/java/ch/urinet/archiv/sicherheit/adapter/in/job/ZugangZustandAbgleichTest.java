package ch.urinet.archiv.sicherheit.adapter.in.job;

import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangSpeicherfehler;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.quarkus.scheduler.Scheduled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Tag("spec-16")
class ZugangZustandAbgleichTest {

    @Test
    @Tag("req-6.3")
    void gleichtDenDatenbankstandAlleFuenfSekundenAb() throws NoSuchMethodException {
        AtomicReference<ZugangEinstellung> datenbankStand = new AtomicReference<>(einstellung(1, false));
        ZugangEinstellungPort speicher = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return datenbankStand.get();
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(speicher);
        cache.veroeffentlichen(datenbankStand.get());
        ZugangZustandAbgleich abgleich = new ZugangZustandAbgleich(cache);

        datenbankStand.set(einstellung(2, true));
        abgleich.takt();

        assertThat(cache.stand()).contains(datenbankStand.get());
        Method takt = ZugangZustandAbgleich.class.getDeclaredMethod("takt");
        assertThat(takt.getAnnotation(Scheduled.class).every()).isEqualTo("5s");
    }

    @Test
    void ersterLesefehlerLaesstZustandBisZumErstenErfolgFailClosed() {
        AtomicBoolean lesefehler = new AtomicBoolean(true);
        ZugangEinstellung gelesen = einstellung(1, false);
        ZugangEinstellungPort speicher = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                if (lesefehler.get()) {
                    throw new ZugangSpeicherfehler("Lesefehler", new IllegalStateException());
                }
                return gelesen;
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(speicher);
        ZugangZustandAbgleich abgleich = new ZugangZustandAbgleich(cache);

        assertThatCode(abgleich::takt).doesNotThrowAnyException();

        assertThat(cache.stand()).isEmpty();
        assertThat(cache.nurTailnet()).isTrue();
        lesefehler.set(false);
        abgleich.takt();

        assertThat(cache.stand()).contains(gelesen);
        assertThat(cache.nurTailnet()).isFalse();
    }

    @Test
    void voruebergehenderLesefehlerBehaeltDenLetztenGueltigenZustand() {
        AtomicBoolean lesefehler = new AtomicBoolean(false);
        ZugangEinstellung gelesen = einstellung(1, false);
        ZugangEinstellungPort speicher = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                if (lesefehler.get()) {
                    throw new ZugangSpeicherfehler("Lesefehler", new IllegalStateException());
                }
                return gelesen;
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(speicher);
        ZugangZustandAbgleich abgleich = new ZugangZustandAbgleich(cache);
        abgleich.takt();
        lesefehler.set(true);

        assertThatCode(abgleich::takt).doesNotThrowAnyException();

        assertThat(cache.stand()).contains(gelesen);
        assertThat(cache.nurTailnet()).isFalse();
    }

    private static ZugangEinstellung einstellung(int version, boolean nurTailnet) {
        return new ZugangEinstellung(version, nurTailnet, true, Optional.empty(), Instant.EPOCH);
    }
}
