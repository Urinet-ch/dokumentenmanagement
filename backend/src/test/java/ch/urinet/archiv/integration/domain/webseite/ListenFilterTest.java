package ch.urinet.archiv.integration.domain.webseite;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ListenFilterTest {

    @Test
    void akzeptiertHoechstens50Klassifikationen() {
        Map<String, List<String>> klassifikationen = new HashMap<>();
        for (int i = 0; i < 50; i++) {
            klassifikationen.put("gruppe_" + i, List.of("wert"));
        }

        assertThat(filter(klassifikationen).klassifikationen()).hasSize(50);
        klassifikationen.put("gruppe_50", List.of("wert"));
        assertUngueltig(klassifikationen);
    }

    @Test
    void akzeptiertHoechstens500WerteJeKlassifikation() {
        List<String> werte = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            werte.add("wert_" + i);
        }

        assertThat(filter(Map.of("gruppe", werte)).klassifikationen().get("gruppe")).hasSize(500);
        werte.add("wert_500");
        assertUngueltig(Map.of("gruppe", werte));
    }

    @Test
    void lehntLeereWertelisteAb() {
        assertUngueltig(Map.of("gruppe", List.of()));
    }

    @Test
    void lehntLeerenKlassifikationswertAb() {
        assertUngueltig(Map.of("gruppe", List.of("")));
    }

    @Test
    void lehntUngueltigenKlassifikationswertAb() {
        assertUngueltig(Map.of("gruppe", List.of("Ungueltig")));
    }

    @Test
    void doppelteKlassifikationswerteWerdenEinmalInEingabereihenfolgeUebernommen() {
        ListenFilter filter = filter(Map.of("gruppe", List.of("eins", "zwei", "eins")));

        assertThat(filter.klassifikationen().get("gruppe")).containsExactly("eins", "zwei");
    }

    @Test
    void spaetereAenderungenAnEingabemengenAendernDenFilterNicht() {
        Map<String, List<String>> klassifikationen = new HashMap<>();
        List<String> werte = new ArrayList<>(List.of("eins", "zwei"));
        klassifikationen.put("gruppe", werte);

        ListenFilter filter = filter(klassifikationen);
        werte.clear();
        klassifikationen.clear();

        assertThat(filter.klassifikationen()).containsOnlyKeys("gruppe");
        assertThat(filter.klassifikationen().get("gruppe")).containsExactly("eins", "zwei");
    }

    private static ListenFilter filter(Map<String, List<String>> klassifikationen) {
        return new ListenFilter(null, null, null, klassifikationen);
    }

    private static void assertUngueltig(Map<String, List<String>> klassifikationen) {
        assertThatThrownBy(() -> filter(klassifikationen))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }
}
