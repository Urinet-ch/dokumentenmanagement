package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.integration.adapter.out.pdf.PdfBoxTextPdf;
import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.pdf.PdfBoxVollstaendigkeit;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VollstaendigkeitAuswertungTest {

    @TempDir
    Path verzeichnis;

    private static final VollstaendigkeitBestand.Stand ERFUELLT =
            new VollstaendigkeitBestand.Stand(0, 0, true, 0);
    private static final VollstaendigkeitAuswertung.Begruendung GRUND =
            new VollstaendigkeitAuswertung.Begruendung("Nicht angefallen", "testbenutzer", Instant.EPOCH);

    @Test
    void begruendungenGeltenNurFuerDiePassendeRegelArtGruppeUndLuecke() {
        var bericht = bericht(2, null, null,
                List.of(reihe(1, "2026-01"), reihe(1, "2026-01")), List.of("gruppe-a", "gruppe-b"));
        var schluessel = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe-a", "2026-01");

        var teilweise = VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT, Map.of(schluessel, GRUND));

        assertThat(teilweise.vollstaendig()).isFalse();
        assertThat(teilweise.luecken()).hasSize(2);
        assertThat(teilweise.luecken().getFirst().begruendung()).isEqualTo(GRUND);
        assertThat(teilweise.luecken().getLast().begruendung()).isNull();

        var andereGruppe = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, andereGruppe, GRUND)).vollstaendig()).isTrue();
        var andereArt = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ANDERE_ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, andereArt, GRUND)).vollstaendig()).isFalse();
        var anderesJahr = new VollstaendigkeitAuswertung.Schluessel("regel", 2025, "ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, anderesJahr, GRUND)).vollstaendig()).isFalse();
    }

    @Test
    void abgeschnitteneReihenOderLueckenSindNieVollstaendig() {
        var grund = Map.of(new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe", "2026-01"), GRUND);
        var zeilenAbgeschnitten = bericht(2, null, null, List.of(reihe(1, "2026-01")), List.of("gruppe"));
        var lueckenAbgeschnitten = bericht(1, null, null, List.of(reihe(2, "2026-01")), List.of("gruppe"));

        assertThat(VollstaendigkeitAuswertung.auswerten(zeilenAbgeschnitten, ERFUELLT, grund).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(lueckenAbgeschnitten, ERFUELLT, grund).vollstaendig()).isFalse();
    }

    @Test
    void unbekannterBestandOderNichtPruefbareRegelVerhindertVollstaendigkeit() {
        var leer = bericht(0, null, null, List.of(), List.of());
        var eingeschraenkt = new VollstaendigkeitBestand.Stand(0, 0, false, 0);
        var quelleOffen = new VollstaendigkeitBestand.Stand(1, 0, true, 0);

        assertThat(VollstaendigkeitAuswertung.auswerten(leer, ERFUELLT, Map.of()).vollstaendig()).isTrue();
        assertThat(VollstaendigkeitAuswertung.auswerten(leer, eingeschraenkt, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(leer, quelleOffen, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                bericht(0, "Nicht prüfbar", null, List.of(), List.of()), ERFUELLT, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                bericht(0, null, 1L, List.of(), List.of()), ERFUELLT, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                new Lueckenbericht.BerichtIntern(2026, List.of(), 0), ERFUELLT, Map.of()).vollstaendig()).isFalse();
    }

    @Test
    void ausgabeEnthaeltNurUndurchsichtigeGruppenIdUndKeineInternenGruppenschluessel() throws Exception {
        String interneGruppe = "synthetischer-gruppeninhalt";
        var reihe = new Lueckenbericht.Reihe(null, null, null, 0, 2, List.of("2026-01", "2026-02"));
        var bericht = bericht(1, null, null, List.of(reihe), List.of(interneGruppe));
        var schluessel = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", interneGruppe, "2026-01");
        var zweite = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", interneGruppe, "2026-02");
        UUID id = UUID.randomUUID();
        int[] aufrufe = {0};

        var ausgabe = VollstaendigkeitAuswertung.bericht(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, zweite, GRUND), gruppe -> {
                    aufrufe[0]++;
                    assertThat(gruppe).isEqualTo(new VollstaendigkeitAuswertung.Gruppe("regel", "ART", interneGruppe));
                    return id;
                }, luecke -> "synthetische-kennung");

        assertThat(ausgabe.vollstaendig()).isTrue();
        assertThat(ausgabe.geschaeftsjahr()).isEqualTo(2026);
        assertThat(aufrufe[0]).isEqualTo(1);
        assertThat(ausgabe.kategorien()).singleElement().satisfies(kategorie ->
                assertThat(kategorie.luecken()).hasSize(2).allSatisfy(luecke -> {
                    assertThat(luecke.gruppe()).isEqualTo(id);
                    assertThat(luecke.begruendung().text()).isEqualTo(GRUND.text());
                }));
        String json = new ObjectMapper().findAndRegisterModules().writeValueAsString(ausgabe);
        assertThat(json).contains(id.toString(), "2026-01").doesNotContain(interneGruppe);
        Path pdf = verzeichnis.resolve("bericht.pdf");
        new PdfBoxVollstaendigkeit(new PdfBoxTextPdf()).schreiben(ausgabe, pdf);
        try (var dokument = Loader.loadPDF(pdf.toFile())) {
            assertThat(new PDFTextStripper().getText(dokument)).contains(id.toString(), "2026-01", GRUND.text())
                    .doesNotContain(interneGruppe);
        }
    }

    @Test
    void ordnetLueckenNurDerPassendenRegelUndArtZu() {
        var bericht = new Lueckenbericht.BerichtIntern(2026, List.of(
                kategorie("regel-a", "ART_A", "2026-01"),
                kategorie("regel-a", "ART_B", "2026-02"),
                kategorie("regel-b", "ART_A", "2026-03")), 0);

        var ausgabe = VollstaendigkeitAuswertung.bericht(bericht, ERFUELLT, Map.of(),
                gruppe -> UUID.randomUUID(), VollstaendigkeitAuswertung.Schluessel::fehlend);

        assertThat(ausgabe.kategorien()).hasSize(3);
        assertThat(ausgabe.kategorien().get(0).luecken())
                .extracting(VollstaendigkeitBerichtDaten.Luecke::wert).containsExactly("2026-01");
        assertThat(ausgabe.kategorien().get(1).luecken())
                .extracting(VollstaendigkeitBerichtDaten.Luecke::wert).containsExactly("2026-02");
        assertThat(ausgabe.kategorien().get(2).luecken())
                .extracting(VollstaendigkeitBerichtDaten.Luecke::wert).containsExactly("2026-03");
    }

    private static Lueckenbericht.KategorieIntern kategorie(String regel, String art, String fehlend) {
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, art, "MONAT",
                null, 0, null, 1, List.of(reihe(1, fehlend)));
        return new Lueckenbericht.KategorieIntern(kategorie, regel, List.of("gruppe"));
    }

    private static Lueckenbericht.Reihe reihe(long anzahl, String fehlend) {
        return new Lueckenbericht.Reihe(null, null, null, 0, anzahl, List.of(fehlend));
    }

    private static Lueckenbericht.BerichtIntern bericht(long reihenGesamt, String hinweis, Long ohneZuordnung,
                                                        List<Lueckenbericht.Reihe> reihen, List<String> gruppen) {
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, "ART", "MONAT",
                hinweis, 0, ohneZuordnung, reihenGesamt, reihen);
        return new Lueckenbericht.BerichtIntern(2026,
                List.of(new Lueckenbericht.KategorieIntern(kategorie, "regel", gruppen)), 0);
    }
}
