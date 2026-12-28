package ch.urinet.archiv.steuer.adapter.out.pdf;

import ch.urinet.archiv.steuer.application.SteuerMappeInhalt;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDMarkedContent;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.text.PDFMarkedContentExtractor;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxSteuerMappeTest {
    @Test
    void seitengrenzeLaesstDenGrenzwertZuUndLehntEineSeiteDarueberAb(@TempDir Path arbeit) throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Path datei = pdf(arbeit.resolve("synthetischer-beleg.pdf"));
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 3, 1), "Synthetischer Partner", 1,
                        "archiv/synthetisch/" + id + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Synthetische Kategorie", "A-1", "1.00")))));
        var grenzen = new SteuerMappeGrenzen(1, 2, 1024, 1024, 1024);
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();

        var ergebnis = new PdfBoxSteuerMappe().erstellen(2026, inhalt, Map.of(id, datei), ausgabe, arbeit, grenzen);

        assertThat(ergebnis.seiten()).isEqualTo(2);
        var eineSeiteZuWenig = new SteuerMappeGrenzen(1, 1, 1024, 1024, 1024);
        Path knappDaneben = Files.createDirectory(arbeit.resolve("knapp-darueber"));
        assertThatThrownBy(() -> new PdfBoxSteuerMappe().erstellen(2026, inhalt, Map.of(id, datei),
                new ByteArrayOutputStream(), knappDaneben, eineSeiteZuWenig))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.SEITEN));
    }

    @Test
    void ersatzUndWoertlicherCodeSindUnterscheidbarUndOriginaltextIstHinterlegt(@TempDir Path arbeit)
            throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID andereId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Path datei = pdf(arbeit.resolve("beleg.pdf"));
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 3, 1), "李", 1,
                        "archiv/2026/" + id + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie", "A-1", "1234.50"))),
                new SteuerMappeInhalt.Beleg(andereId, LocalDate.of(2026, 3, 2), "[U+674E]", 1,
                        "archiv/2026/" + andereId + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("B", "Kategorie", "B-1", "1.00")))));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        new PdfBoxSteuerMappe().erstellen(2026, inhalt, Map.of(id, datei, andereId, datei), ausgabe, arbeit,
                SteuerMappeGrenzen.STANDARD);

        try (var dokument = Loader.loadPDF(ausgabe.toByteArray())) {
            String text = new PDFTextStripper().getText(dokument);
            assertThat(text).contains("Datum: 01.03.2026 | Partner: 李",
                    "Betrag: CHF 1'234.50 | Seiten: 2- 2", "Partner: [U+674E]");
            var extractor = new PDFMarkedContentExtractor();
            extractor.processPage(dokument.getPage(0));
            assertThat(extractor.getMarkedContents()).extracting(m -> m.getActualText())
                    .contains("Datum: 01.03.2026 | Partner: 李", "Datum: 02.03.2026 | Partner: [U+674E]");
            assertThat(extractor.getMarkedContents()).extracting(PdfBoxSteuerMappeTest::sichtbar)
                    .contains("Datum: 01.03.2026 | Partner: [U+674E]",
                            "Datum: 02.03.2026 | Partner: \\[U+674E\\]");
        }
    }

    @Test
    void originaltextBleibtBeimUmbruchUndMaskiertenBackslashErhalten(@TempDir Path arbeit) throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Path datei = pdf(arbeit.resolve("beleg.pdf"));
        String partner = "W".repeat(90) + "李\\[U+674E]" + "W".repeat(90);
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 3, 1), partner, 1,
                        "archiv/2026/" + id + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie", "A-1", "1.00")))));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        new PdfBoxSteuerMappe().erstellen(2026, inhalt, Map.of(id, datei), ausgabe, arbeit,
                SteuerMappeGrenzen.STANDARD);

        try (var dokument = Loader.loadPDF(ausgabe.toByteArray())) {
            var extractor = new PDFMarkedContentExtractor();
            extractor.processPage(dokument.getPage(0));
            assertThat(extractor.getMarkedContents()).extracting(m -> m.getActualText())
                    .anySatisfy(text -> assertThat(text).contains("李\\[U+674E]"));
            assertThat(extractor.getMarkedContents()).extracting(PdfBoxSteuerMappeTest::sichtbar)
                    .anySatisfy(text -> assertThat(text).contains("[U+674E]\\\\\\[U+674E\\]"));
            assertThat(new PDFTextStripper().getText(dokument)).contains("李\\[U+674E]");
        }
    }

    @Test
    void umbruchTrenntKeinKombinierendesZeichenVomGrundzeichen() throws Exception {
        try (PDDocument dokument = new PDDocument();
             var font = PDDocument.class.getResourceAsStream("/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            assertThat(font).isNotNull();
            var schrift = PDType0Font.load(dokument, font, true);
            float breite = schrift.getStringWidth("Wa") * 10 / 1000;
            assertThat(PdfBoxSteuerMappe.PageWriter.grapheme("WWa\u0301")).containsExactly("W", "W", "a\u0301");
            assertThat(PdfBoxSteuerMappe.PageWriter.umbrechen("WWa\u0301", schrift, 10, breite))
                    .containsExactly("W", "Wa\u0301");
        }
    }

    @Test
    void langeWoerterBleibenInnerhalbDesSeitenrands(@TempDir Path arbeit) throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        Path datei = pdf(arbeit.resolve("beleg.pdf"));
        String partner = "W".repeat(300);
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 3, 1), partner, 1,
                        "archiv/2026/" + id + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie", "A-1", "1.00")))));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        new PdfBoxSteuerMappe().erstellen(2026, inhalt, Map.of(id, datei), ausgabe, arbeit,
                SteuerMappeGrenzen.STANDARD);
        try (var dokument = Loader.loadPDF(ausgabe.toByteArray())) {
            List<TextPosition> positionen = new java.util.ArrayList<>();
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> zeichen) {
                    positionen.addAll(zeichen);
                }
            };
            stripper.getText(dokument);
            assertThat(positionen.stream().filter(p -> p.getUnicode().equals("W")).count()).isEqualTo(300);
            assertThat(positionen).allSatisfy(p ->
                    assertThat(p.getXDirAdj() + p.getWidthDirAdj())
                            .isLessThanOrEqualTo(dokument.getPage(0).getMediaBox().getWidth() - 42 + 0.1f));
            assertThat(positionen.stream().filter(p -> p.getUnicode().equals("W"))
                    .map(TextPosition::getYDirAdj).distinct().count()).isGreaterThan(1);
        }
    }

    @Test
    void nichtDarstellbareZeichenUndSteuerzeichenBrechenDieMappeNichtAb(@TempDir Path arbeit) throws Exception {
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID andereId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Path datei = pdf(arbeit.resolve("beleg.pdf"));
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(id, LocalDate.of(2026, 3, 1),
                        "Müller 李 😀\tAG\u0000Ende\u2028Zeile\u2029Absatz\u202Eabc\u202D\u200B\u200D\uFEFF", 1,
                        "archiv/2026/" + id + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie 李", "A-1", "1.00"))),
                new SteuerMappeInhalt.Beleg(andereId, LocalDate.of(2026, 3, 2), "王", 1,
                        "archiv/2026/" + andereId + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("B", "Kategorie B", "B-1", "1.00")))));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();

        var ergebnis = new PdfBoxSteuerMappe().erstellen(2026, inhalt,
                Map.of(id, datei, andereId, datei), ausgabe, arbeit, SteuerMappeGrenzen.STANDARD);

        assertThat(ergebnis.dokumente()).isEqualTo(2);
        assertThat(ergebnis.seiten()).isEqualTo(3);
        try (var dokument = Loader.loadPDF(ausgabe.toByteArray())) {
            String text = new PDFTextStripper().getText(dokument);
            assertThat(text).contains("Kategorie: Kategorie 李 (A)",
                    "Datum: 01.03.2026 | Partner: Müller 李 😀 AG Ende Zeile Absatzabc", "Partner: 王");
            assertThat(text).doesNotContain("\u202E", "\u202D", "\u200B", "\u200D", "\uFEFF");
            var extractor = new PDFMarkedContentExtractor();
            extractor.processPage(dokument.getPage(0));
            assertThat(extractor.getMarkedContents()).extracting(m -> m.getActualText())
                    .contains("Datum: 01.03.2026 | Partner: Müller 李 😀 AG Ende Zeile Absatzabc")
                    .allSatisfy(actualText ->
                            assertThat(actualText).doesNotContain("\u202E", "\u202D", "\u200B", "\u200D", "\uFEFF"));
            assertThat(extractor.getMarkedContents()).extracting(PdfBoxSteuerMappeTest::sichtbar)
                    .contains("Kategorie: Kategorie [U+674E] (A)",
                            "Datum: 01.03.2026 | Partner: Müller [U+674E] [U+1F600] AG Ende Zeile Absatzabc",
                            "Datum: 02.03.2026 | Partner: [U+738B]");
        }
    }

    @Test
    void inhaltsverzeichnisIstSortiertUndMehrereMarkierungenFuegenDasDokumentNurEinmalEin() throws Exception {
        Path arbeit = Files.createTempDirectory("steuer-mappe-test-");
        try {
            UUID zuerst = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID danach = UUID.fromString("00000000-0000-0000-0000-000000000002");
            Path pdfZuerst = pdf(arbeit.resolve("zuerst.pdf"));
            Path pdfDanach = pdf(arbeit.resolve("danach.pdf"));
            SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                    new SteuerMappeInhalt.Beleg(danach, LocalDate.of(2026, 3, 2), "Synthetischer Partner", 1,
                            "archiv/2026/" + danach + "/pdfa.pdf", "version", "0".repeat(64),
                                    List.of(markierung("B", "Kategorie B", "B-1", "3.00"))),
                    new SteuerMappeInhalt.Beleg(zuerst, LocalDate.of(2026, 3, 1), "Synthetischer Partner", 1,
                            "archiv/2026/" + zuerst + "/pdfa.pdf", "version", "0".repeat(64),
                            List.of(markierung("A1", "Kategorie A", "A-1", "1.00"),
                                    markierung("C", "Kategorie C", "C-2", "2.00")))
            ));
            java.io.ByteArrayOutputStream ausgabe = new java.io.ByteArrayOutputStream();
            var ergebnis = new PdfBoxSteuerMappe().erstellen(2026, inhalt,
                    Map.of(zuerst, pdfZuerst, danach, pdfDanach), ausgabe, arbeit, SteuerMappeGrenzen.STANDARD);
            assertThat(ergebnis.dokumente()).isEqualTo(2);
            assertThat(ergebnis.seiten()).isEqualTo(3);
            try (var pdf = Loader.loadPDF(ausgabe.toByteArray())) {
                String text = new PDFTextStripper().getText(pdf);
                assertThat(kategorieZeilen(text)).containsExactly(
                        "Kategorie: Kategorie A (A1)",
                        "Kategorie: Kategorie B (B)",
                        "Kategorie: Kategorie C (C)");
                assertThat(text).contains("Betrag: CHF 1.00", "Betrag: CHF 2.00", "Betrag: CHF 3.00",
                        "Seiten: 2- 2", "Seiten: 3- 3");
            }
        } finally {
            try (var pfade = Files.walk(arbeit)) {
                for (Path pfad : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(pfad);
                }
            }
        }
    }

    @Test
    void gleicheKategorieUndGleichesDatumWerdenNachDokumentIdSortiert(@TempDir Path arbeit) throws Exception {
        UUID kleinereId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID groessereId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID spaeteresDatum = UUID.fromString("00000000-0000-0000-0000-000000000003");
        // Unterschiedliche Seitenbreiten machen die angehängten Dokumente unterscheidbar.
        Path dateiKleinereId = pdf(arbeit.resolve("kleinere-id.pdf"), 301);
        Path dateiGroessereId = pdf(arbeit.resolve("groessere-id.pdf"), 302);
        Path dateiSpaeter = pdf(arbeit.resolve("spaeteres-datum.pdf"), 303);
        LocalDate datum = LocalDate.of(2026, 3, 1);
        SteuerMappeInhalt inhalt = new SteuerMappeInhalt(List.of(
                new SteuerMappeInhalt.Beleg(groessereId, datum, "Dokument ID 2", 1,
                        "archiv/synthetisch/" + groessereId + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie A", "A-2", "2.00"))),
                new SteuerMappeInhalt.Beleg(spaeteresDatum, datum.plusDays(1), "Späteres Datum", 1,
                        "archiv/synthetisch/" + spaeteresDatum + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie A", "A-3", "3.00"))),
                new SteuerMappeInhalt.Beleg(kleinereId, datum, "Dokument ID 1", 1,
                        "archiv/synthetisch/" + kleinereId + "/pdfa.pdf", "version", "0".repeat(64),
                        List.of(markierung("A", "Kategorie A", "A-1", "1.00")))));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();

        new PdfBoxSteuerMappe().erstellen(2026, inhalt,
                Map.of(kleinereId, dateiKleinereId, groessereId, dateiGroessereId, spaeteresDatum, dateiSpaeter),
                ausgabe, arbeit, SteuerMappeGrenzen.STANDARD);

        try (var dokument = Loader.loadPDF(ausgabe.toByteArray())) {
            String text = new PDFTextStripper().getText(dokument);
            assertThat(text).containsSubsequence("Partner: Dokument ID 1", "Partner: Dokument ID 2",
                    "Partner: Späteres Datum");
            int seiten = dokument.getNumberOfPages();
            assertThat(IntStream.range(seiten - 3, seiten)
                    .mapToObj(i -> Math.round(dokument.getPage(i).getMediaBox().getWidth())))
                    .containsExactly(301, 302, 303);
        }
    }

    private static List<String> kategorieZeilen(String text) {
        return text.lines().filter(zeile -> zeile.startsWith("Kategorie: ")).toList();
    }

    private static String sichtbar(PDMarkedContent inhalt) {
        return inhalt.getContents().stream().filter(TextPosition.class::isInstance)
                .map(TextPosition.class::cast).map(TextPosition::getUnicode)
                .collect(java.util.stream.Collectors.joining());
    }

    private static Path pdf(Path pfad) throws Exception {
        return pdf(pfad, 612);
    }

    private static Path pdf(Path pfad, float breite) throws Exception {
        try (var dokument = new org.apache.pdfbox.pdmodel.PDDocument()) {
            dokument.addPage(new org.apache.pdfbox.pdmodel.PDPage(
                    new org.apache.pdfbox.pdmodel.common.PDRectangle(breite, 792)));
            dokument.save(pfad.toFile());
        }
        return pfad;
    }

    private static SteuerMappeInhalt.Markierung markierung(String code, String name, String id, String betrag) {
        return new SteuerMappeInhalt.Markierung(UUID.nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                code, name, new BigDecimal(betrag), "CHF");
    }
}
