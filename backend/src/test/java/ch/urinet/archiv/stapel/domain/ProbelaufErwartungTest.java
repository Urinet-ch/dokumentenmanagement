package ch.urinet.archiv.stapel.domain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ch.urinet.archiv.stapel.domain.StapelTrenner.Profil.STAPEL;
import static org.assertj.core.api.Assertions.assertThat;

class ProbelaufErwartungTest {
    private static final Path ERWARTUNG = Path.of("../tools/probelauf/erwartung.json");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final BigDecimal SCHWELLE = new BigDecimal("0.005");
    private static final BigDecimal KNAPP_LEER = new BigDecimal("0.001");
    private static final BigDecimal INHALT = new BigDecimal("0.1");

    @Test
    void erwartungEntsprichtDerStapelTrennung() throws Exception {
        JsonNode erwartung = JSON.readTree(ERWARTUNG.toFile());
        int seitenGesamt = erwartung.path("stapel").path("seitenGesamt").intValue();
        Set<Integer> inhaltsseiten = new HashSet<>();
        Map<Integer, TrennblattCode> codes = new HashMap<>();

        for (JsonNode dokument : erwartung.path("dokumente")) {
            for (JsonNode seite : dokument.path("seiten")) {
                int nummer = seite.intValue();
                inhaltsseiten.add(nummer);
            }
        }
        for (JsonNode trennblatt : erwartung.path("stapel").path("trennblaetter")) {
            String art = trennblatt.path("art").isNull() ? null : trennblatt.path("art").textValue();
            for (JsonNode seite : trennblatt.path("seiten")) {
                codes.put(seite.intValue(), TrennblattCode.trenn(art));
            }
        }
        for (JsonNode deckblatt : erwartung.path("stapel").path("ordnerDeckblaetter")) {
            TrennblattCode code = TrennblattCode.ordner(deckblatt.path("titel").textValue());
            for (JsonNode seite : deckblatt.path("seiten")) {
                codes.put(seite.intValue(), code);
            }
        }

        Set<Integer> leereSeiten = new HashSet<>();
        erwartung.path("leereSeiten").forEach(seite -> leereSeiten.add(seite.intValue()));
        Set<Integer> knappLeereSeiten = new HashSet<>();
        erwartung.path("knappLeereSeiten").forEach(seite -> knappLeereSeiten.add(seite.intValue()));
        List<AnalysierteSeite> analysierteSeiten = new ArrayList<>();
        Set<Integer> trennseiten = new HashSet<>();
        Set<Integer> deckblattseiten = new HashSet<>();
        for (int nummer = 1; nummer <= seitenGesamt; nummer++) {
            TrennblattCode code = codes.get(nummer);
            BigDecimal tinte;
            if (code != null) {
                if (code.typ() == TrennblattCode.Typ.TRENN) {
                    trennseiten.add(nummer);
                } else {
                    deckblattseiten.add(nummer);
                }
                tinte = new BigDecimal("0.04");
            } else if (leereSeiten.contains(nummer)) {
                tinte = knappLeereSeiten.contains(nummer) ? KNAPP_LEER : BigDecimal.ZERO;
            } else {
                tinte = INHALT;
            }
            analysierteSeiten.add(SeitenAnalyse.einstufen(nummer, code, tinte, SCHWELLE));
        }

        StapelTrenner.Ergebnis ergebnis = StapelTrenner.trennen(
                STAPEL, seitenGesamt, analysierteSeiten, Set.of("QUITTUNG"));

        assertThat(ergebnis.dokumente()).hasSameSizeAs(erwartung.path("dokumente"));
        for (int index = 0; index < ergebnis.dokumente().size(); index++) {
            StapelTrenner.Dokument erhalten = ergebnis.dokumente().get(index);
            JsonNode soll = erwartung.path("dokumente").get(index);
            List<Integer> seiten = new ArrayList<>();
            soll.path("seiten").forEach(seite -> seiten.add(seite.intValue()));
            assertThat(erhalten.seiten()).isEqualTo(seiten);
            assertThat(erhalten.artHinweis()).isEqualTo(textOderNull(soll.path("artVorbelegt")));
            assertThat(erhalten.ordnerHinweis()).isEqualTo(textOderNull(soll.path("ordnerHinweis")));
            assertThat(erhalten.ohneTrennblatt()).isEqualTo(soll.path("ohneTrennblatt").booleanValue());
            assertThat(erhalten.seiten().getFirst()).isEqualTo(soll.path("seitenbereich").path("von").intValue());
            assertThat(erhalten.seiten().getLast()).isEqualTo(soll.path("seitenbereich").path("bis").intValue());
        }

        JsonNode bilanz = erwartung.path("seitenbilanz");
        assertThat(ergebnis.bilanz()).isEqualTo(new StapelTrenner.Bilanz(
                bilanz.path("gescannt").intValue(),
                bilanz.path("inhalt").intValue(),
                bilanz.path("trenn").intValue(),
                bilanz.path("ordner").intValue(),
                bilanz.path("leer").intValue()));
        assertThat(ergebnis.bilanz().inhalt()).isEqualTo(inhaltsseiten.size());
        assertThat(ergebnis.bilanz().trenn()).isEqualTo(trennseiten.size());
        assertThat(ergebnis.bilanz().ordner()).isEqualTo(deckblattseiten.size());
        assertThat(analysierteSeiten.stream().filter(AnalysierteSeite::knappLeer)
                .map(AnalysierteSeite::nummer)).containsExactlyInAnyOrderElementsOf(knappLeereSeiten);
    }

    private static String textOderNull(JsonNode wert) {
        return wert.isNull() ? null : wert.textValue();
    }
}
