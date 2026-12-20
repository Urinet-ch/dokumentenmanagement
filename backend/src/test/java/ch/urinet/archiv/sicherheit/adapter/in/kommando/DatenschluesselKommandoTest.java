package ch.urinet.archiv.sicherheit.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.DatenschluesselVerschluesselung;
import ch.urinet.archiv.sicherheit.adapter.out.persistence.DatenschluesselWechsel;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DatenschluesselKommandoTest {

    @Test
    void trockenlaufIstStandardUndAusfuehrungMussAusdruecklichErfolgen() {
        var wechsel = new TestWechsel();
        var kommando = new DatenschluesselKommando(wechsel, krypto());
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        try (var aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
             var err = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln"), aus, err)).isZero();
            assertThat(wechsel.aufrufe).containsExactly(false, false);
            assertThat(ausgabe.toString(StandardCharsets.UTF_8)).contains(
                    "Postfächer: geprüft=2, zu ändern=2", "Quellen: geprüft=2, zu ändern=0",
                    "Sammelpostfach: geprüft=1, zu ändern=1");
            wechsel.aufrufe.clear();
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln", "--ausfuehren"), aus, err)).isZero();
            assertThat(wechsel.aufrufe).containsExactly(true, true);
            assertThat(ausgabe.toString(StandardCharsets.UTF_8)).contains(
                    "Postfächer: geprüft=2, neu verschlüsselt=2",
                    "Sammelpostfach: geprüft=1, neu verschlüsselt=1");
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
        }
    }

    @Test
    void fehlermeldungEnthaeltKeineAusnahmeDetails() {
        var wechsel = new TestWechsel();
        wechsel.fehlschlagen = true;
        var kommando = new DatenschluesselKommando(wechsel, krypto());
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        try (var aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
             var err = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln"), aus, err)).isEqualTo(3);
            assertThat(fehler.toString(StandardCharsets.UTF_8))
                    .contains("Bereich Mandant", "abgebrochen").doesNotContain("synthetische Ausnahme");
        }
    }

    @Test
    void fehlerImSammelpostfachNenntDenBereichUndStartetKeineMandanten() {
        var wechsel = new TestWechsel();
        wechsel.sammelpostfachFehlschlagen = true;
        var kommando = new DatenschluesselKommando(wechsel, krypto());
        var fehler = new ByteArrayOutputStream();
        try (var aus = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
             var err = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            assertThat(kommando.ausfuehren(List.of("neu-verschluesseln"), aus, err)).isEqualTo(3);
            assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("Bereich Sammelpostfach")
                    .doesNotContain("synthetische Ausnahme");
            assertThat(wechsel.aufrufe).isEmpty();
        }
    }

    private static DatenschluesselVerschluesselung krypto() {
        String schluessel = Base64.getEncoder().encodeToString(new byte[32]);
        var config = new SmallRyeConfigBuilder().withSources(new PropertiesConfigSource(
                Map.of("archiv_data_key", schluessel), "Test", 300)).build();
        return new DatenschluesselVerschluesselung(config, false);
    }

    private static class TestWechsel extends DatenschluesselWechsel {
        private final List<Boolean> aufrufe = new ArrayList<>();
        private boolean fehlschlagen;
        private boolean sammelpostfachFehlschlagen;

        TestWechsel() {
            super(null, null, null);
        }

        @Override
        public List<MandantCode> mandanten() {
            return List.of(new MandantCode("probe-a"), new MandantCode("probe-b"));
        }

        @Override
        public MandantenErgebnis rotieren(MandantCode mandant, boolean ausfuehren) {
            if (fehlschlagen) {
                throw new IllegalStateException("synthetische Ausnahme");
            }
            aufrufe.add(ausfuehren);
            return new MandantenErgebnis(new Ergebnis(1, 1), new Ergebnis(1, 0));
        }

        @Override
        public Ergebnis sammelpostfach(boolean ausfuehren) {
            if (sammelpostfachFehlschlagen) {
                throw new IllegalStateException("synthetische Ausnahme");
            }
            return new Ergebnis(1, 1);
        }
    }
}
