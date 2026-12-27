package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeseTokenVerweigerungsgrenzeTest {

    private static final class TestUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-27T00:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(jetzt, zone);
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }

    @Test
    void getrenntJeTokenMitAuffuellenUndKennzahl() {
        TestUhr uhr = new TestUhr();
        AtomicInteger abgelehnt = new AtomicInteger();
        LeseTokenGrenzenKennzahl kennzahl = new LeseTokenGrenzenKennzahl() {
            public void abgelehnt(ZuVieleAnfragen.Grund grund) {
                throw new AssertionError("Andere Grenze");
            }

            public void verweigerungAbgelehnt() {
                abgelehnt.incrementAndGet();
            }

            public void ausgefallen() {
                throw new AssertionError("Prüfung ausgefallen");
            }
        };
        var grenze = new LeseTokenVerweigerungsgrenze(0.5, 2, 10, uhr, kennzahl);
        grenze.pruefen("token:a");
        grenze.pruefen("token:a");
        assertThatThrownBy(() -> grenze.pruefen("token:a")).isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
            assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.ANFRAGEN);
            assertThat(e.wartezeitSekunden()).isEqualTo(2);
        });
        grenze.pruefen("token:b");
        uhr.jetzt = uhr.jetzt.plusSeconds(2);
        grenze.pruefen("token:a");
        assertThatThrownBy(() -> grenze.pruefen("token:a")).isInstanceOf(ZuVieleAnfragen.class);
        assertThat(abgelehnt).hasValue(2);
    }

    @Test
    void zuruecksetzenGibtJeTokenDenVollenBucketZurueck() {
        var grenze = new LeseTokenVerweigerungsgrenze(0.5, 1, 10, new TestUhr(),
                new LeseTokenGrenzenKennzahl() {
                    public void abgelehnt(ZuVieleAnfragen.Grund grund) {
                    }

                    public void verweigerungAbgelehnt() {
                    }

                    public void ausgefallen() {
                    }
                });
        grenze.pruefen("token:a");
        assertThatThrownBy(() -> grenze.pruefen("token:a")).isInstanceOf(ZuVieleAnfragen.class);

        grenze.zuruecksetzen();

        grenze.pruefen("token:a");
        assertThatThrownBy(() -> grenze.pruefen("token:a")).isInstanceOf(ZuVieleAnfragen.class);
    }
}
