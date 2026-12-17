package ch.urinet.archiv.ki.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RechnungsinformationenTest {

    @Test
    void beispielDerSyntaxdefinition() {
        var daten = Rechnungsinformationen.parse(
                "//S1/10/10201409/11/190512/20/1400.000-53/30/106017086/31/180508/32/7.7/40/2:10;0:30")
                .orElseThrow();

        assertThat(daten.belegnummer()).isEqualTo("10201409");
        assertThat(daten.belegdatum()).isEqualTo(LocalDate.of(2019, 5, 12));
        assertThat(daten.uid()).isEqualTo("CHE-106.017.086");
        assertThat(daten.faelligkeit()).isEqualTo(LocalDate.of(2019, 6, 11));
    }

    @Test
    void maskierungenUndUnbekannteTags() {
        var daten = Rechnungsinformationen.parse("//S1/10/AB\\/11\\/CD\\\\EF/99/ignored\\/40\\/0:1"
                + "/11/240229/40/0:30").orElseThrow();
        assertThat(daten.belegnummer()).isEqualTo("AB/11/CD\\EF");
        assertThat(daten.belegdatum()).isEqualTo(LocalDate.of(2024, 2, 29));
        assertThat(daten.faelligkeit()).isEqualTo(LocalDate.of(2024, 3, 30));
    }

    @Test
    void ungueltigesTagBeeintraechtigtAndereNicht() {
        var daten = Rechnungsinformationen.parse("//S1/10/AB\\xCD/11/230229/30/106017087/40/0:30")
                .orElseThrow();
        assertThat(daten.belegnummer()).isNull();
        assertThat(daten.belegdatum()).isNull();
        assertThat(daten.uid()).isNull();
        assertThat(daten.faelligkeit()).isNull();

        var anderes = Rechnungsinformationen.parse("//S1/10/ABC/30/000000010/11/241231/40/0:1")
                .orElseThrow();
        assertThat(anderes.belegnummer()).isEqualTo("ABC");
        assertThat(anderes.uid()).isNull();
        assertThat(anderes.faelligkeit()).isEqualTo(LocalDate.of(2025, 1, 1));
        assertThat(Rechnungsinformationen.parse("//S1/30/000000030").orElseThrow().uid()).isNull();
        assertThat(Rechnungsinformationen.parse("//S1/30/000000000").orElseThrow().uid())
                .isEqualTo("CHE-000.000.000");
    }

    @Test
    void faelligkeitNurMitDatumUndNullprozentKondition() {
        assertThat(Rechnungsinformationen.parse("//S1/11/240101/40/2:10;1:30")
                .orElseThrow().faelligkeit()).isNull();
        assertThat(Rechnungsinformationen.parse("//S1/40/0:30").orElseThrow().faelligkeit()).isNull();
        assertThat(Rechnungsinformationen.parse("//S1/11/240101/40/2:10;0.00:45;1:60")
                .orElseThrow().faelligkeit()).isEqualTo(LocalDate.of(2024, 2, 15));
        assertThat(Rechnungsinformationen.parse("//S1/11/240101/40/0:999999999999999999999")
                .orElseThrow().faelligkeit()).isNull();
        assertThat(Rechnungsinformationen.parse("//S1/11/240101/40/0:3x;0:5")
                .orElseThrow().faelligkeit()).isEqualTo(LocalDate.of(2024, 1, 6));
    }

    @Test
    void wiederholteTagsSindNichtEindeutig() {
        var daten = Rechnungsinformationen.parse("//S1/10/a/10/b/10/c/11/240101/11/240102/40/0:30")
                .orElseThrow();
        assertThat(daten.belegnummer()).isNull();
        assertThat(daten.belegdatum()).isNull();
        assertThat(daten.faelligkeit()).isNull();
    }

    @Test
    void nurS1PraefixWirdAngenommen() {
        assertThat(Rechnungsinformationen.parse(null)).isEmpty();
        assertThat(Rechnungsinformationen.parse("")).isEmpty();
        assertThat(Rechnungsinformationen.parse("//S1")).isEmpty();
        assertThat(Rechnungsinformationen.parse("//S2/10/ABC")).isEmpty();
        assertThat(Rechnungsinformationen.parse("//S1x/10/ABC")).isEmpty();
    }

    @Test
    void langeEingabeWirdOhneRueckverfolgungVerarbeitet() {
        var daten = Rechnungsinformationen.parse("//S1/99/" + "a".repeat(1_000_000)
                + "/11/240101/40/" + "1;".repeat(100_000) + "0:30").orElseThrow();
        assertThat(daten.faelligkeit()).isEqualTo(LocalDate.of(2024, 1, 31));
    }
}
