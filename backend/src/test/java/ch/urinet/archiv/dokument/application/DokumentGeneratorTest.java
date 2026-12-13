package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.adapter.out.konfiguration.GeschaeftsjahrKonfiguration;
import ch.urinet.archiv.dokument.domain.Dateityp;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.PflichtfelderFehlen;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DokumentGeneratorTest {

    @Test
    void prueftDiePdfVorDemLesenDerMetadatenUndLehntFehlendeArtAb() {
        List<String> aufrufe = new ArrayList<>();
        DokumentGenerator generator = generator(new DokumentErfassenProbe(aufrufe, false));

        assertThatThrownBy(() -> generator.annehmen("token:synthetisch", Path.of("probe.pdf"), "probe.pdf", () -> {
            aufrufe.add("metadaten");
            return new DokumentGenerator.Anfrage(ohneArt(), null, null, Set.of());
        })).isInstanceOf(PflichtfelderFehlen.class)
                .satisfies(fehler -> assertThat(((PflichtfelderFehlen) fehler).felder()).containsExactly("art"));

        assertThat(aufrufe).containsExactly("pdf", "metadaten");
    }

    @Test
    void lehntEineUngueltigePdfAbOhneDieMetadatenZuLesen() {
        List<String> aufrufe = new ArrayList<>();
        DokumentGenerator generator = generator(new DokumentErfassenProbe(aufrufe, true));

        assertThatThrownBy(() -> generator.annehmen("token:synthetisch", Path.of("ungueltig.pdf"), null, () -> {
            aufrufe.add("metadaten");
            return new DokumentGenerator.Anfrage(ohneArt(), null, null, Set.of());
        })).isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.DATEI_UNGUELTIG);

        assertThat(aufrufe).containsExactly("pdf");
    }

    private static DokumentGenerator generator(DokumentErfassen erfassen) {
        return new DokumentGenerator(erfassen, null, null, null, null, null, null, null, null, null,
                new GeschaeftsjahrKonfiguration("urinet"));
    }

    private static Bestaetigung ohneArt() {
        return new Bestaetigung(null, null, null, null, null, List.of(), null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, false, false, Map.of());
    }

    private static final class DokumentErfassenProbe extends DokumentErfassen {
        private final List<String> aufrufe;
        private final boolean fehler;

        private DokumentErfassenProbe(List<String> aufrufe, boolean fehler) {
            super(null, null, null, null, null, null, null);
            this.aufrufe = aufrufe;
            this.fehler = fehler;
        }

        @Override
        Geprueft pdfPruefen(Path datei) {
            aufrufe.add("pdf");
            if (fehler) {
                throw new FachFehler(Fehlercode.DATEI_UNGUELTIG);
            }
            return new Geprueft("a".repeat(64), 100, Instant.parse("2026-01-01T00:00:00Z"),
                    Dateityp.PDF, Optional.empty());
        }
    }
}
