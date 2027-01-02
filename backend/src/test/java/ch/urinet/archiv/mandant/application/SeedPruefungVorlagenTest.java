package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.dokumentart.adapter.out.schema.NetworkntZusatzSchemaPruefer;
import ch.urinet.archiv.dokumentart.application.DokumentartPruefung;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.DokumentartVorlage;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SeedPruefungVorlagenTest {

    @Test
    void ungueltigeZweiteVorlageMeldetUrsacheUndBrichtWeiterePruefungenAb() {
        FachFehler ursache = new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        KontrollierterPruefer pruefer = new KontrollierterPruefer("ZWEITE", ursache);
        SeedPruefung seedPruefung = new SeedPruefung(pruefer);

        assertThatThrownBy(() -> seedPruefung.pruefen(new MandantCode("probe"), List.of(
                vorlage("ERSTE", List.of("titel")),
                vorlage("ZWEITE", List.of("betrag")),
                vorlage("DRITTE", List.of("datum")))))
                .isInstanceOfSatisfying(MandantFehler.class, fehler -> {
                    assertThat(fehler.grund()).isEqualTo(MandantFehler.Grund.SEED_UNGUELTIG);
                    assertThat(fehler.getMessage()).contains("ZWEITE", ursache.code().name());
                    assertThat(fehler.getCause()).isSameAs(ursache);
                });

        assertThat(pruefer.aufrufe()).extracting(Pruefaufruf::code).containsExactly("ERSTE", "ZWEITE");
    }

    @Test
    void gueltigeVorlagenWerdenMitIhrenKiFeldernGeprueft() {
        List<DokumentartVorlage> vorlagen = List.of(
                vorlage("ERSTE", List.of("titel")),
                vorlage("ZWEITE", List.of("betrag", "faelligkeit")));
        KontrollierterPruefer pruefer = new KontrollierterPruefer(null, null);

        assertThatNoException()
                .isThrownBy(() -> new SeedPruefung(pruefer).pruefen(new MandantCode("probe"), vorlagen));

        assertThat(pruefer.aufrufe()).containsExactly(
                new Pruefaufruf("ERSTE", List.of("titel")),
                new Pruefaufruf("ZWEITE", List.of("betrag", "faelligkeit")));
    }

    private static DokumentartVorlage vorlage(String code, List<String> kiFelder) {
        return new DokumentartVorlage(code, code, null, List.of(), List.of(), null, "NORMAL", null, null,
                false, true, false, List.of(), null, null, true, kiFelder, null, 0);
    }

    private record Pruefaufruf(String code, List<String> kiFelder) {
    }

    private static final class KontrollierterPruefer extends DokumentartPruefung {

        private final String ungueltigerCode;
        private final FachFehler fehler;
        private final List<Pruefaufruf> aufrufe = new ArrayList<>();

        private KontrollierterPruefer(String ungueltigerCode, FachFehler fehler) {
            super(new NetworkntZusatzSchemaPruefer(Duration.ofMillis(50), Duration.ofSeconds(2)));
            this.ungueltigerCode = ungueltigerCode;
            this.fehler = fehler;
        }

        @Override
        public void seedPruefen(Dokumentart art, List<String> kiFelder) {
            aufrufe.add(new Pruefaufruf(art.code(), List.copyOf(kiFelder)));
            if (art.code().equals(ungueltigerCode)) {
                throw fehler;
            }
        }

        private List<Pruefaufruf> aufrufe() {
            return List.copyOf(aufrufe);
        }
    }
}
