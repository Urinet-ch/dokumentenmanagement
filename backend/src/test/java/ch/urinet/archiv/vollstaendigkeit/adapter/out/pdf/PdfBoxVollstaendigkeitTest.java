package ch.urinet.archiv.vollstaendigkeit.adapter.out.pdf;

import ch.urinet.archiv.integration.adapter.out.pdf.PdfBoxTextPdf;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBestand;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxVollstaendigkeitTest {

    @TempDir
    Path verzeichnis;

    private final PdfBoxVollstaendigkeit pdf = new PdfBoxVollstaendigkeit(new PdfBoxTextPdf());

    @Test
    void pdfEnthaeltStatusOffeneUndBegruendeteLueckenOhneGruppeninhalt() throws Exception {
        UUID gruppe = UUID.randomUUID();
        var begruendung = new VollstaendigkeitBerichtDaten.Begruendung(
                "Nicht angefallen: č und ł", "testbenutzer", Instant.parse("2026-11-28T10:00:00Z"));
        var bericht = bericht(List.of(
                new VollstaendigkeitBerichtDaten.Luecke("eins", gruppe, "2026-01", begruendung),
                new VollstaendigkeitBerichtDaten.Luecke("zwei", null, "2026-02", null)));
        Path ziel = verzeichnis.resolve("bericht.pdf");

        pdf.schreiben(bericht, ziel);

        try (PDDocument dokument = Loader.loadPDF(ziel.toFile())) {
            String text = new PDFTextStripper().getText(dokument);
            assertThat(text).contains("Vollständigkeitsbericht 2026", "Status: nicht vollständig",
                    "Quellen offen: 1", "Eingangskorb vollständig einsehbar: nein",
                    "Alle Lücken geprüft: nein", "Regel: monatlich", gruppe.toString(),
                    "2026-01", "begründet", "Nicht angefallen: č und ł", "testbenutzer", "28.11.2026 11:00:00",
                    "2026-02", "offen");
        }
    }

    @Test
    void unvollstaendigeErgebnisseKoennenNichtAlsVollstaendigAusgegebenWerden() {
        var offenerBestand = new VollstaendigkeitBestand.Stand(1, 0, true, 0);
        var kategorie = new VollstaendigkeitBerichtDaten.Kategorie("folge", "BELEG",
                List.of(new VollstaendigkeitBerichtDaten.Luecke("eins", null, "123", null)));
        assertThatThrownBy(() -> new VollstaendigkeitBerichtDaten(2026, offenerBestand, true, false,
                List.of(kategorie))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VollstaendigkeitBerichtDaten(2026,
                new VollstaendigkeitBestand.Stand(0, 0, true, 0), true, false, List.of(kategorie)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void alleLueckenStehenAuchBeiMehrseitigemBerichtImPdf() throws Exception {
        var luecken = IntStream.range(0, 200)
                .mapToObj(i -> new VollstaendigkeitBerichtDaten.Luecke("key-" + i, null, "SYN-" + i, null)).toList();
        Path ziel = verzeichnis.resolve("mehrseitig.pdf");
        pdf.schreiben(bericht(luecken), ziel);

        try (PDDocument dokument = Loader.loadPDF(ziel.toFile())) {
            assertThat(dokument.getNumberOfPages()).isGreaterThan(1);
            assertThat(new PDFTextStripper().getText(dokument)).contains("SYN-0", "SYN-199");
        }
    }

    @Test
    void langeBerichteWerdenNichtGekuerzt() throws Exception {
        var grund = new VollstaendigkeitBerichtDaten.Begruendung("x".repeat(200_001), "test", Instant.EPOCH);
        Path ziel = verzeichnis.resolve("lang.pdf");
        pdf.schreiben(bericht(List.of(new VollstaendigkeitBerichtDaten.Luecke("eins", null, "2026-01", grund))), ziel);

        try (PDDocument dokument = Loader.loadPDF(ziel.toFile())) {
            long anzahl = new PDFTextStripper().getText(dokument).chars().filter(c -> c == 'x').count();
            assertThat(anzahl).isEqualTo(200_001);
        }
    }

    @Test
    void nichtDarstellbareBegruendungenWerdenMitHinweisEindeutigKodiert() throws Exception {
        var grund = new VollstaendigkeitBerichtDaten.Begruendung(
                "Nicht angefallen \uD83D\uDE00\t\\u{1F600}", "test", Instant.EPOCH);
        var bericht = bericht(List.of(new VollstaendigkeitBerichtDaten.Luecke("eins", null, "2026-01", grund)));
        Path ziel = verzeichnis.resolve("kodiert.pdf");

        pdf.schreiben(bericht, ziel);

        try (PDDocument dokument = Loader.loadPDF(ziel.toFile())) {
            assertThat(new PDFTextStripper().getText(dokument))
                    .contains("Nicht darstellbare Zeichen", "\\u{1F600}\\u{9}\\\\u{1F600}");
        }
    }

    private static VollstaendigkeitBerichtDaten bericht(List<VollstaendigkeitBerichtDaten.Luecke> luecken) {
        return new VollstaendigkeitBerichtDaten(2026, new VollstaendigkeitBestand.Stand(1, 0, false, 2),
                false, true, List.of(new VollstaendigkeitBerichtDaten.Kategorie("monatlich", "BELEG", luecken)));
    }
}
