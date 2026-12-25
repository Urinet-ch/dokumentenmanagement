package ch.urinet.archiv.sicherheit.adapter.in.job;

import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.quarkus.scheduler.Scheduled;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ZugangZustandAbgleichTest {

    @Test
    void gleichtDenDatenbankstandAlleFuenfSekundenAb() throws NoSuchMethodException {
        AtomicReference<ZugangEinstellung> datenbankStand = new AtomicReference<>(einstellung(1, false));
        ZugangEinstellungPort speicher = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return datenbankStand.get();
            }

            @Override
            public ZugangEinstellung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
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

    private static ZugangEinstellung einstellung(int version, boolean nurTailnet) {
        return new ZugangEinstellung(version, nurTailnet, true, Optional.empty(), Instant.EPOCH);
    }
}
