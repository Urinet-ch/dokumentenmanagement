package ch.urinet.archiv.integration.application.webseite;

import ch.urinet.archiv.integration.domain.webseite.FeedCursor;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Aufbewahrung des Feeds: 1 bis 365 Tage, sonst Startabbruch (Spec 03, Aufgabe 11.9, Req 14.4). */
class AenderungFeedAufraeumenTest {

    private static final class Kontext extends MandantKontext {
        MandantCode aktiv;

        Kontext() {
            super(null, null, null);
        }

        @Override
        public <T> T mit(MandantCode code, Supplier<T> arbeit) {
            aktiv = code;
            try {
                return arbeit.get();
            } finally {
                aktiv = null;
            }
        }
    }

    private static final class Port implements AenderungFeedPort {
        private final Kontext kontext;
        Instant grenze;
        RuntimeException fehler;
        boolean aufgerufen;
        MandantCode mandantBeimAufruf;

        Port(Kontext kontext) {
            this.kontext = kontext;
        }

        @Override
        public Lesung lesen(FeedCursor ab, int max, List<String> stufen) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Lesung lesenErfassung(FeedCursor ab, int max, String webseite) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Long> bereinigtBis() {
            throw new UnsupportedOperationException();
        }

        @Override
        public int bereinigen(Instant grenze) {
            aufgerufen = true;
            mandantBeimAufruf = kontext.aktiv;
            this.grenze = grenze;
            if (fehler != null) {
                throw fehler;
            }
            return 7;
        }

        @Override
        public Horizont horizont() {
            throw new UnsupportedOperationException();
        }
    }

    @Test
    void dieGrenzeLiegtNeunzigTageZurueck() {
        AenderungFeedAufraeumen a = new AenderungFeedAufraeumen(null, null, Duration.parse("P90D"));

        assertThat(a.grenze(Instant.parse("2026-11-16T03:50:00Z"))).isEqualTo(Instant.parse("2026-08-18T03:50:00Z"));
    }

    @Test
    void bereinigenUebergibtDieGrenzeFuerBeideAufbewahrungsgrenzenImAngegebenenMandanten() {
        Instant jetzt = Instant.parse("2026-11-16T03:50:00Z");
        MandantCode mandant = new MandantCode("vhf-gsk");

        for (int tage : new int[]{1, 365}) {
            Kontext kontext = new Kontext();
            Port port = new Port(kontext);
            AenderungFeedAufraeumen aufraeumen = new AenderungFeedAufraeumen(
                    kontext, port, Duration.ofDays(tage));

            assertThat(aufraeumen.aufraeumen(mandant, jetzt)).isEqualTo(7);
            assertThat(port.mandantBeimAufruf).isEqualTo(mandant);
            assertThat(port.grenze).isEqualTo(jetzt.minus(Duration.ofDays(tage)));
        }
    }

    @Test
    void portfehlerWerdenNichtAlsErfolgreicheBereinigungBehandelt() {
        Kontext kontext = new Kontext();
        Port port = new Port(kontext);
        RuntimeException fehler = new IllegalStateException("Feed nicht bereinigt");
        port.fehler = fehler;
        MandantCode mandant = new MandantCode("urinet");
        AenderungFeedAufraeumen aufraeumen = new AenderungFeedAufraeumen(
                kontext, port, Duration.ofDays(1));

        assertThatThrownBy(() -> aufraeumen.aufraeumen(mandant, Instant.parse("2026-11-16T03:50:00Z")))
                .isSameAs(fehler);
        assertThat(port.aufgerufen).isTrue();
        assertThat(port.mandantBeimAufruf).isEqualTo(mandant);
    }

    @Test
    void werteAusserhalbVonEinsBis365TagenBrechenDenStartAb() {
        for (String wert : new String[]{"PT0S", "PT23H", "P366D", "P1000D"}) {
            assertThatThrownBy(() -> new AenderungFeedAufraeumen(null, null, Duration.parse(wert))).as(wert)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("archiv.webseite.feed-aufbewahrung");
        }
        new AenderungFeedAufraeumen(null, null, Duration.parse("P1D"));
        new AenderungFeedAufraeumen(null, null, Duration.parse("P365D"));
    }
}
