package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.integration.application.webseite.StreamLauf;
import ch.urinet.archiv.integration.application.webseite.StreamWaechter;
import jakarta.transaction.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Spec 15, Aufgabe 50.5 (Req 7.1, 7.2): Grenzen je Lese-Token ohne Quarkus, mit einer stehenden Uhr (kein Auffüllen
 * zwischen den Anfragen) und erzeugten Datenströmen.
 */
class LeseTokenGrenzenTest {

    private static final String A = "token:aaaaaaaaaaaa";
    private static final String B = "token:bbbbbbbbbbbb";

    private final StreamWaechter waechter = new StreamWaechter();
    private final List<ZuVieleAnfragen.Grund> abgelehnt = new ArrayList<>();
    private final LeseTokenGrenzenKennzahl kennzahl = new LeseTokenGrenzenKennzahl() {
        @Override
        public void abgelehnt(ZuVieleAnfragen.Grund grund) {
            abgelehnt.add(grund);
        }

        @Override
        public void verweigerungAbgelehnt() {
            throw new AssertionError("Andere Grenze");
        }

        @Override
        public void ausgefallen() {
            throw new AssertionError("Prüfung darf nicht ausfallen");
        }
    };

    @AfterEach
    void aufraeumen() {
        waechter.zeitgeber().shutdownNow();
    }

    private LeseTokenGrenzen grenzen(Clock uhr) {
        return new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 100, 2, 10, 1000, 2, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(5)), uhr, kennzahl, waechter);
    }

    private static Clock steht() {
        return Clock.fixed(Instant.parse("2026-12-22T10:00:00Z"), ZoneOffset.UTC);
    }

    @Test
    void anfragenJeTokenMitDenStartwertenDerWebseitenSchluessel() {
        LeseTokenGrenzen g = grenzen(steht());
        for (int i = 0; i < 100; i++) {
            g.pruefen(A, false);
        }
        assertThatThrownBy(() -> g.pruefen(A, false)).isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
            assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.ANFRAGEN);
            assertThat(e.wartezeitSekunden()).isBetween(1L, 3600L);
        });
        // ein anderes Token hat eigene Buckets
        g.pruefen(B, false);
        assertThat(abgelehnt).containsExactly(ZuVieleAnfragen.Grund.ANFRAGEN);
    }

    @Test
    void dieSucheHatDieStrengereGrenzeUndZaehltAuchInDenAnfragen() {
        LeseTokenGrenzen g = grenzen(steht());
        for (int i = 0; i < 10; i++) {
            g.pruefen(A, true);
        }
        assertThatThrownBy(() -> g.pruefen(A, true)).isInstanceOfSatisfying(ZuVieleAnfragen.class,
                e -> assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.SUCHE));
        // Metadaten und Datei bleiben möglich, bis die Grenze der Anfragen erreicht ist (10 Suchen zählten dort mit)
        for (int i = 0; i < 90; i++) {
            g.pruefen(A, false);
        }
        assertThatThrownBy(() -> g.pruefen(A, false)).isInstanceOf(ZuVieleAnfragen.class);
    }

    @Test
    void eineAbgelehnteAnfrageKostetNichtsUndDieGrenzeFuelltSichWiederAuf() {
        MutableUhr uhr = new MutableUhr();
        LeseTokenGrenzen g = grenzen(uhr);
        for (int i = 0; i < 10; i++) {
            g.pruefen(A, true);
        }
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> g.pruefen(A, true)).isInstanceOf(ZuVieleAnfragen.class);
        }
        uhr.weiter(Duration.ofSeconds(1));
        g.pruefen(A, true);
        g.pruefen(A, true);
        assertThatThrownBy(() -> g.pruefen(A, true)).isInstanceOf(ZuVieleAnfragen.class);
    }

    @Test
    void jeTokenHoechstensZweiStreamsUndInsgesamtDreiOhneDieDateiZuOeffnen() throws IOException {
        LeseTokenGrenzen g = grenzen(steht());
        StreamLauf erster = g.streamen(A, () -> strom(10), s -> s, () -> { }).lauf();
        g.streamen(A, () -> strom(10), s -> s, () -> { });
        AtomicBoolean geoeffnet = new AtomicBoolean();
        assertThatThrownBy(() -> g.streamen(A, () -> {
            geoeffnet.set(true);
            return strom(10);
        }, s -> s, () -> { })).isInstanceOfSatisfying(ZuVieleAnfragen.class, e -> {
            assertThat(e.grund()).isEqualTo(ZuVieleAnfragen.Grund.LAEUFT);
            assertThat(e.wartezeitSekunden()).isEqualTo(5);
        });
        assertThat(geoeffnet).as("ohne Platz wird die Datei nicht geöffnet").isFalse();
        g.streamen(B, () -> strom(10), s -> s, () -> { });
        assertThatThrownBy(() -> g.streamen(B, () -> strom(10), s -> s, () -> { }))
                .as("gesamt drei").isInstanceOf(ZuVieleAnfragen.class);
        assertThat(g.belegteStreams()).isEqualTo(3);
        assertThat(g.belegteStreams(A)).isEqualTo(2);

        erster.senden(new ByteArrayOutputStream());
        assertThat(g.belegteStreams(A)).as("nach dem Senden frei").isEqualTo(1);
        g.streamen(A, () -> strom(10), s -> s, () -> { });
        assertThat(abgelehnt).containsExactly(ZuVieleAnfragen.Grund.LAEUFT, ZuVieleAnfragen.Grund.LAEUFT);
    }

    @Test
    void ohneCommitDesProtokollsSindPlatzUndDateiSofortFrei() {
        LeseTokenGrenzen g = grenzen(steht());
        AtomicBoolean abgebrochen = new AtomicBoolean();
        StreamLauf lauf = g.streamen(A, () -> new DateiStrom(InputStream.nullInputStream(), 10,
                () -> abgebrochen.set(true)), s -> s, () -> { }).lauf();
        assertThat(g.belegteStreams()).isEqualTo(1);
        LeseTokenGrenzen.freigabeOhneCommit(lauf).afterCompletion(Status.STATUS_ROLLEDBACK);
        assertThat(g.belegteStreams()).as("Leerlauf eine Minute, also sofort freigegeben").isZero();
        assertThat(abgebrochen).as("Speicherverbindung verworfen").isTrue();
        assertThat(lauf.ende()).isEqualTo(StreamLauf.Ende.ABBRUCH);
    }

    @Test
    void nachDemCommitBleibtDerPlatzBisZumSenden() throws IOException {
        LeseTokenGrenzen g = grenzen(steht());
        StreamLauf lauf = g.streamen(A, () -> strom(10), s -> s, () -> { }).lauf();
        LeseTokenGrenzen.freigabeOhneCommit(lauf).afterCompletion(Status.STATUS_COMMITTED);
        assertThat(g.belegteStreams()).isEqualTo(1);
        lauf.senden(new ByteArrayOutputStream());
        assertThat(g.belegteStreams()).isZero();
    }

    @Test
    void brichtDerClientAbIstDerPlatzSofortFrei() {
        LeseTokenGrenzen g = grenzen(steht());
        AtomicBoolean abgebrochen = new AtomicBoolean();
        StreamLauf lauf = g.streamen(A, () -> new DateiStrom(new InputStream() {
            @Override
            public int read() {
                return 'x';
            }
        }, 3L * StreamLauf.BLOCK_GROESSE, () -> abgebrochen.set(true)), s -> s, () -> { }).lauf();
        assertThatThrownBy(() -> lauf.senden(new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("Client weg");
            }
        })).isInstanceOf(IOException.class);
        assertThat(g.belegteStreams()).isZero();
        assertThat(abgebrochen).isTrue();
        assertThat(lauf.ende()).isEqualTo(StreamLauf.Ende.ABBRUCH);
    }

    @Test
    void scheitertDasOeffnenIstDerPlatzWiederFrei() {
        LeseTokenGrenzen g = grenzen(steht());
        assertThatThrownBy(() -> g.streamen(A, () -> {
            throw new IllegalStateException("nicht sichtbar");
        }, s -> (DateiStrom) s, () -> { })).isInstanceOf(IllegalStateException.class);
        assertThat(g.belegteStreams()).isZero();
    }

    @Test
    void dieDateiGehtInBloeckenOhneGanzImSpeicherZuLiegen() throws IOException {
        LeseTokenGrenzen g = grenzen(steht());
        long laenge = 3L * StreamLauf.BLOCK_GROESSE + 17;
        StreamLauf lauf = g.streamen(A, () -> strom(laenge), s -> s, () -> { }).lauf();
        List<Integer> bloecke = new ArrayList<>();
        lauf.senden(new OutputStream() {
            @Override
            public void write(int b) {
                bloecke.add(1);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                bloecke.add(len);
            }
        });
        assertThat(bloecke).allSatisfy(n -> assertThat(n).isLessThanOrEqualTo(StreamLauf.BLOCK_GROESSE));
        assertThat(bloecke.stream().mapToLong(Integer::longValue).sum()).isEqualTo(laenge);
        assertThat(g.belegteStreams()).isZero();
    }

    @Test
    void ungueltigeWerteBrechenDenStartAbOhneWertZuNennen() {
        assertThatThrownBy(() -> new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 0, 2, 10, 1000, 2, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(5)), steht(), kennzahl, waechter))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("archiv.api-token.lesen.*");
        assertThatThrownBy(() -> new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 100, 2, 10, 1000, 0, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(5)), steht(), kennzahl, waechter))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 100, 2, 10, 1000, 2, 3,
                Duration.ZERO, Duration.ofMinutes(5)), steht(), kennzahl, waechter))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 100, 2, 10, 1000, 2, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(60).plusNanos(1)), steht(), kennzahl, waechter))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("stream-zeitlimit");
        assertThat(new LeseTokenGrenzen(new LeseTokenGrenzen.Einstellung(20, 100, 2, 10, 1000, 2, 3,
                Duration.ofMinutes(1), Duration.ofMinutes(60)), steht(), kennzahl, waechter)).isNotNull();
    }

    /** Erzeugter Strom ohne Datei im Speicher des Tests. */
    private static DateiStrom strom(long laenge) {
        return new DateiStrom(new InputStream() {
            long gelesen;

            @Override
            public int read() {
                return gelesen++ < laenge ? 'x' : -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (gelesen >= laenge) {
                    return -1;
                }
                int n = (int) Math.min(len, laenge - gelesen);
                java.util.Arrays.fill(b, off, off + n, (byte) 'x');
                gelesen += n;
                return n;
            }
        }, laenge);
    }

    private static final class MutableUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-12-22T10:00:00Z");

        void weiter(Duration d) {
            jetzt = jetzt.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
