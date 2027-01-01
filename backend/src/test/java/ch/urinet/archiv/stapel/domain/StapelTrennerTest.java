package ch.urinet.archiv.stapel.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static ch.urinet.archiv.stapel.domain.StapelTrenner.Meldungsart.*;
import static ch.urinet.archiv.stapel.domain.StapelTrenner.Profil.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StapelTrennerTest {
    private static final Set<String> ARTEN = Set.of("QUITTUNG");

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("faelle")
    void trenntUndBilanziert(StapelTrenner.Profil profil, String eingabe, List<StapelTrenner.Dokument> dokumente,
                             StapelTrenner.Bilanz bilanz, List<StapelTrenner.Meldung> meldungen) {
        var ergebnis = StapelTrenner.trennen(profil, eingabe.length(), seiten(eingabe), ARTEN);
        assertThat(ergebnis.dokumente()).isEqualTo(dokumente);
        assertThat(ergebnis.bilanz()).isEqualTo(bilanz);
        assertThat(ergebnis.meldungen()).isEqualTo(meldungen);
    }

    static Stream<Arguments> faelle() {
        return Stream.of(
                f(STAPEL, "", List.of(), b(0, 0, 0, 0, 0)),
                f(STAPEL, "I", List.of(d("1", null, null, true)), b(1, 1, 0, 0, 0)),
                f(STAPEL, "II", List.of(d("1,2", null, null, true)), b(2, 2, 0, 0, 0)),
                f(STAPEL, "L", List.of(), b(1, 0, 0, 0, 1), m(NUR_LEERSEITEN, 1)),
                f(STAPEL, "LL", List.of(), b(2, 0, 0, 0, 2), m(NUR_LEERSEITEN, 1)),
                f(STAPEL, "ILI", List.of(d("1,3", null, null, true)), b(3, 2, 0, 0, 1)),
                f(STAPEL, "TI", List.of(d("2", null, null, false)), b(2, 1, 1, 0, 0)),
                f(STAPEL, "AI", List.of(d("2", "QUITTUNG", null, false)), b(2, 1, 1, 0, 0)),
                f(STAPEL, "TTI", List.of(d("3", null, null, false)), b(3, 1, 2, 0, 0)),
                f(STAPEL, "AAI", List.of(d("3", "QUITTUNG", null, false)), b(3, 1, 2, 0, 0)),
                f(STAPEL, "ITI", List.of(d("1", null, null, true), d("3", null, null, false)), b(3, 2, 1, 0, 0)),
                f(STAPEL, "OTI", List.of(d("3", null, "Ordner", false)), b(3, 1, 1, 1, 0)),
                f(STAPEL, "OAI", List.of(d("3", "QUITTUNG", "Ordner", false)), b(3, 1, 1, 1, 0)),
                f(STAPEL, "OITI", List.of(d("2", null, "Ordner", false), d("4", null, "Ordner", false)), b(4, 2, 1, 1, 0)),
                f(STAPEL, "OIPI", List.of(d("2", null, "Ordner", false), d("4", null, "Andere", false)), b(4, 2, 0, 2, 0)),
                f(STAPEL, "XI", List.of(d("2", null, null, false)), b(2, 1, 1, 0, 0), m(ART_INAKTIV, 1)),
                f(STAPEL, "TLT", List.of(), b(3, 0, 2, 0, 1), m(NUR_LEERSEITEN, 2)),
                f(STAPEL, "IT", List.of(d("1", null, null, true)), b(2, 1, 1, 0, 0)),
                f(EINZELN, "ITOLI", List.of(d("1,2,3,5", null, null, false)), b(5, 4, 0, 0, 1),
                        m(TRENNBLATT_IM_EINZELPROFIL, 2), m(TRENNBLATT_IM_EINZELPROFIL, 3)),
                f(GLAS, "AI", List.of(d("1,2", null, null, false)), b(2, 2, 0, 0, 0),
                        m(TRENNBLATT_IM_EINZELPROFIL, 1)),
                f(EINZELN, "LL", List.of(), b(2, 0, 0, 0, 2), m(NUR_LEERSEITEN, 1))
        );
    }

    @Test
    void fehlerhafteSeitenbilanzWirdNichtAlsErgebnisAusgegeben() {
        assertThatThrownBy(() -> StapelTrenner.trennen(STAPEL, 2, seiten("I"), ARTEN))
                .isInstanceOf(IllegalArgumentException.class);
        var doppelt = seiten("II");
        assertThatThrownBy(() -> StapelTrenner.trennen(STAPEL, 2, List.of(doppelt.get(0), doppelt.get(0)), ARTEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StapelTrenner.Bilanz(2, 1, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leereRueckseitenUndTrennblattAmEndeErzeugenKeinLeeresDokument() {
        StapelTrenner.Ergebnis ergebnis = StapelTrenner.trennen(STAPEL, 7, seiten("ILITLLT"), ARTEN);

        assertThat(ergebnis.dokumente()).containsExactly(d("1,3", null, null, true));
        assertThat(ergebnis.dokumente()).flatExtracting(StapelTrenner.Dokument::seiten)
                .containsExactly(1, 3);
        assertThat(ergebnis.bilanz()).isEqualTo(b(7, 2, 2, 0, 3));
        assertThat(ergebnis.meldungen()).containsExactly(m(NUR_LEERSEITEN, 5));
    }

    @Test
    void trenntHundertSeitenOhneSeitenverlustOderDuplikate() {
        StapelTrenner.Ergebnis ergebnis = StapelTrenner.trennen(STAPEL, 100, seiten("I".repeat(100)), ARTEN);

        assertThat(ergebnis.dokumente()).singleElement().satisfies(dokument -> {
            assertThat(dokument.seiten()).containsExactlyElementsOf(
                    java.util.stream.IntStream.rangeClosed(1, 100).boxed().toList());
            assertThat(dokument.ohneTrennblatt()).isTrue();
        });
        assertThat(ergebnis.bilanz()).isEqualTo(b(100, 100, 0, 0, 0));
    }

    @Test
    void alsEinDokumentUebernimmtAuchTrennUndLeerseitenOhneSieZuVerlieren() {
        List<AnalysierteSeite> eingabe = seiten("ITOLI");

        StapelTrenner.Ergebnis ergebnis = StapelTrenner.alsEinDokument(eingabe.size(), eingabe);

        assertThat(ergebnis.dokumente()).containsExactly(d("1,2,3,4,5", null, null, false));
        assertThat(ergebnis.bilanz()).isEqualTo(b(5, 2, 1, 1, 1));
    }

    @Test
    void inhaltsseiteMitCodeBleibtImDokumentUndWirdGemeldet() {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");
        List<AnalysierteSeite> eingabe = List.of(
                new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, code, new BigDecimal("0.07")),
                SeitenAnalyse.einstufen(2, TrennblattCode.trenn(null), new BigDecimal("0.04"),
                        new BigDecimal("0.005")));

        StapelTrenner.Ergebnis ergebnis = StapelTrenner.trennen(STAPEL, 2, eingabe, ARTEN);

        assertThat(ergebnis.dokumente()).containsExactly(d("1", null, null, true));
        assertThat(ergebnis.meldungen()).containsExactly(m(SEITENINHALT_MIT_CODE, 1));
        assertThat(ergebnis.bilanz()).isEqualTo(b(2, 1, 1, 0, 0));
    }

    @Test
    void trennblattGrenzeLiegtBeiZehnProzent() {
        TrennblattCode code = TrennblattCode.trenn("QUITTUNG");

        assertThat(SeitenAnalyse.einstufen(1, code, new BigDecimal("0.10"), new BigDecimal("0.005")).typ())
                .isEqualTo(AnalysierteSeite.Typ.TRENN);
        assertThat(SeitenAnalyse.einstufen(1, code, new BigDecimal("0.1001"), new BigDecimal("0.005")).typ())
                .isEqualTo(AnalysierteSeite.Typ.INHALT);
    }

    private static Arguments f(StapelTrenner.Profil p, String seiten, List<StapelTrenner.Dokument> dokumente,
                               StapelTrenner.Bilanz bilanz, StapelTrenner.Meldung... meldungen) {
        return Arguments.of(p, seiten, dokumente, bilanz, List.of(meldungen));
    }

    private static StapelTrenner.Bilanz b(int gesamt, int inhalt, int trenn, int ordner, int leer) {
        return new StapelTrenner.Bilanz(gesamt, inhalt, trenn, ordner, leer);
    }

    private static StapelTrenner.Dokument d(String seiten, String art, String ordner, boolean ohne) {
        return new StapelTrenner.Dokument(Stream.of(seiten.split(",")).map(Integer::valueOf).toList(), art, ordner, ohne);
    }

    private static StapelTrenner.Meldung m(StapelTrenner.Meldungsart art, int seite) {
        return new StapelTrenner.Meldung(art, seite);
    }

    private static List<AnalysierteSeite> seiten(String typen) {
        List<AnalysierteSeite> ergebnis = new ArrayList<>();
        for (int i = 0; i < typen.length(); i++) {
            char typ = typen.charAt(i);
            TrennblattCode code = switch (typ) {
                case 'T' -> TrennblattCode.trenn(null);
                case 'A' -> TrennblattCode.trenn("QUITTUNG");
                case 'X' -> TrennblattCode.trenn("INAKTIV");
                case 'O' -> TrennblattCode.ordner("Ordner");
                case 'P' -> TrennblattCode.ordner("Andere");
                default -> null;
            };
            BigDecimal tinte = code != null ? new BigDecimal("0.04") : typ == 'L' ? BigDecimal.ZERO : BigDecimal.ONE;
            ergebnis.add(SeitenAnalyse.einstufen(i + 1, code, tinte, new BigDecimal("0.005")));
        }
        return ergebnis;
    }
}
