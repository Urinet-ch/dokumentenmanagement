package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerTabellenTest {
    private static final UUID DOKUMENT = UUID.fromString("12345678-0000-0000-0000-123456789012");

    @Test
    void csvSchuetztFormelpraefixeUndErhaeltTeilbetragUndSonderzeichen() throws Exception {
        List<String> texte = List.of("=1+1", "+1", "-1", "@test", "\tformel", "\rformel",
                "Text; \"A\"\nB");
        List<SteuerExportZeile> zeilen = texte.stream().map(SteuerTabellenTest::zeile).toList();
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.csv(ausgabe, zeilen);
        String csv = ausgabe.toString(StandardCharsets.UTF_8);
        assertThat(ausgabe.toByteArray()).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        assertThat(csv).startsWith("\uFEFFSteuerjahr;Kategoriecode;Kategorie;Belegdatum;Partner;Betrag;Währung;"
                + "Status;Dokumentreferenz;Teilbetrag;Begründung;Kategoriesumme;Jahressumme\r\n");
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(csv.substring(1))).getRecords();
        assertThat(records).hasSize(8);
        for (int i = 0; i < 6; i++) {
            assertThat(records.get(i + 1).get(4)).isEqualTo("'" + texte.get(i));
        }
        assertThat(records.get(7).get(4)).isEqualTo(texte.get(6));
        assertThat(records.get(1).get(5)).isEqualTo("1234567890.12");
        assertThat(records.get(1).get(9)).isEqualTo("Ja");
        assertThat(records.get(1).get(10)).isEqualTo("'=Begründung");
        assertThat(records.get(1).get(8)).isEqualTo("/dokument/" + DOKUMENT);
        assertThat(records.get(1).get(11)).isEqualTo("1234567890.12");
        assertThat(records.get(1).get(12)).isEqualTo("1234567890.12");
    }

    @Test
    void xlsxSchreibtTexteAlsDatenUndBetragPraezise(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.xlsx(ausgabe, List.of(zeile("=1+1"), zeile("+1"), zeile("-1"), zeile("@x"),
                zeile("\tformel"), zeile("\rformel")));
        Path datei = temp.resolve("test.xlsx");
        Files.write(datei, ausgabe.toByteArray());
        String blatt;
        String stile;
        try (ZipFile zip = new ZipFile(datei.toFile());
             var inhalt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
            blatt = new String(inhalt.readAllBytes(), StandardCharsets.UTF_8);
            try (var stilInhalt = zip.getInputStream(zip.getEntry("xl/styles.xml"))) {
                stile = new String(stilInhalt.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        assertThat(blatt).contains("<v>1234567890.12</v>", "<c r=\"E2\" t=\"inlineStr\" s=\"1\">")
                .doesNotContain("<f>");
        assertThat(stile).contains(
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>");
        assertThat(textZellen(blatt)).contains("=1+1", "+1", "-1", "@x", "\tformel", "\rformel", "=Begründung")
                .doesNotContain("'=1+1", "'+1", "'-1", "'@x", "'\tformel", "'\rformel");
        assertThat(stile).contains("quotePrefix=\"1\"");
    }

    @Test
    void xlsxFiltertUngueltigeCodepointsUndSchuetztDanachFormeln(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.xlsx(ausgabe, List.of(zeile("A\u0001B\u000BC\uFFFED\uFFFF\t\n\r\uD83D\uDE00\uD800Z"),
                zeile("\u0001=1+1")));
        Path datei = temp.resolve("zeichen.xlsx");
        Files.write(datei, ausgabe.toByteArray());
        try (ZipFile zip = new ZipFile(datei.toFile());
             var inhalt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
            String blatt = new String(inhalt.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(textZellen(blatt)).contains("ABCD\t\n\r\uD83D\uDE00Z", "=1+1");
            assertThat(blatt).contains("<c r=\"E3\" t=\"inlineStr\" s=\"1\">");
        }
    }

    @Test
    void negativeBetraegeBleibenPraeziseUndCsvWirdNeutralisiert(@TempDir Path temp) throws Exception {
        SteuerExportZeile negativ = new SteuerExportZeile(2026, "CODE", "Kategorie",
                LocalDate.of(2026, 1, 2), "Test", new BigDecimal("-0.01"), "CHF", "BESTAETIGT",
                DOKUMENT, true, "Teilposition", new BigDecimal("-0.01"), new BigDecimal("-0.01"));
        ByteArrayOutputStream csv = new ByteArrayOutputStream();
        ByteArrayOutputStream xlsx = new ByteArrayOutputStream();
        SteuerTabellen.csv(csv, List.of(negativ));
        SteuerTabellen.xlsx(xlsx, List.of(negativ));
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(csv.toString(StandardCharsets.UTF_8))).getRecords();
        assertThat(records.get(1).get(5)).isEqualTo("-0.01");
        Path datei = temp.resolve("negativ.xlsx");
        Files.write(datei, xlsx.toByteArray());
        try (ZipFile zip = new ZipFile(datei.toFile());
             var inhalt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
            assertThat(new String(inhalt.readAllBytes(), StandardCharsets.UTF_8)).contains("<v>-0.01</v>");
        }
    }

    @Test
    void alleTextspaltenUndZahlenInCsvUndXlsx(@TempDir Path temp) throws Exception {
        List<String> werte = List.of("=1", "+1", "-1", "@test", "\ttest", "\rtest");
        List<SteuerExportZeile> zeilen = werte.stream().map(wert -> new SteuerExportZeile(2026, wert, wert,
                LocalDate.of(2026, 1, 2), wert, new BigDecimal("-12.50"), wert, wert, DOKUMENT, false, wert,
                new BigDecimal("-23.45"), new BigDecimal("-34.56"))).toList();
        ByteArrayOutputStream csv = new ByteArrayOutputStream();
        ByteArrayOutputStream xlsx = new ByteArrayOutputStream();
        SteuerTabellen.csv(csv, zeilen);
        SteuerTabellen.xlsx(xlsx, zeilen);
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(csv.toString(StandardCharsets.UTF_8).substring(1))).getRecords();
        assertThat(records).hasSize(werte.size() + 1);
        for (int i = 0; i < werte.size(); i++) {
            var record = records.get(i + 1);
            for (int spalte : new int[]{1, 2, 4, 6, 7, 10}) {
                assertThat(record.get(spalte)).isEqualTo("'" + werte.get(i));
            }
            assertThat(record.get(0)).isEqualTo("2026");
            assertThat(record.get(5)).isEqualTo("-12.50");
            assertThat(record.get(11)).isEqualTo("-23.45");
            assertThat(record.get(12)).isEqualTo("-34.56");
        }

        Path datei = temp.resolve("spalten.xlsx");
        Files.write(datei, xlsx.toByteArray());
        try (ZipFile zip = new ZipFile(datei.toFile());
             var inhalt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
            String blatt = new String(inhalt.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(blatt).doesNotContain("<f>");
            for (int i = 0; i < werte.size(); i++) {
                int zeile = i + 2;
                for (String spalte : List.of("B", "C", "E", "G", "H", "K")) {
                    assertThat(blatt).contains("<c r=\"" + spalte + zeile + "\" t=\"inlineStr\" s=\"1\">");
                }
                assertThat(blatt).contains("<c r=\"A" + zeile + "\"><v>2026</v></c>",
                        "<c r=\"F" + zeile + "\" s=\"2\"><v>-12.50</v></c>",
                        "<c r=\"L" + zeile + "\" s=\"2\"><v>-23.45</v></c>",
                        "<c r=\"M" + zeile + "\" s=\"2\"><v>-34.56</v></c>");
            }
        }
    }

    @Test
    void xlsxSchliesstDenAntwortstromNicht() throws Exception {
        TrackingOutputStream ausgabe = new TrackingOutputStream();
        SteuerTabellen.xlsx(ausgabe, List.of(zeile("Partner")));
        assertThat(ausgabe.geschlossen).isFalse();
    }

    @Test
    void xlsxHatDeterministischeBytes() throws Exception {
        ByteArrayOutputStream erste = new ByteArrayOutputStream();
        ByteArrayOutputStream zweite = new ByteArrayOutputStream();
        SteuerTabellen.xlsx(erste, List.of(zeile("Partner")));
        SteuerTabellen.xlsx(zweite, List.of(zeile("Partner")));
        assertThat(erste.toByteArray()).isEqualTo(zweite.toByteArray());
    }

    @Test
    void xlsxSetztFuerAlleEintraegeDenGleichenZeitstempel(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.xlsx(ausgabe, List.of(zeile("Partner")));
        Path datei = temp.resolve("zeitstempel.xlsx");
        Files.write(datei, ausgabe.toByteArray());

        try (ZipFile zip = new ZipFile(datei.toFile())) {
            List<? extends ZipEntry> eintraege = zip.stream().toList();
            assertThat(eintraege.stream().map(ZipEntry::getName).toList())
                    .containsExactly("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml",
                            "xl/_rels/workbook.xml.rels", "xl/styles.xml", "xl/worksheets/sheet1.xml");
            assertThat(eintraege.stream().map(ZipEntry::getTimeLocal).toList())
                    .hasSize(6).containsOnly(LocalDateTime.of(1980, 1, 1, 0, 0));
        }
    }

    private static SteuerExportZeile zeile(String partner) {
        return new SteuerExportZeile(2026, "CODE", "Kategorie", LocalDate.of(2026, 1, 2), partner,
                new BigDecimal("1234567890.12"), "CHF", "BESTAETIGT", DOKUMENT, true, "=Begründung",
                new BigDecimal("1234567890.12"), new BigDecimal("1234567890.12"));
    }

    private static List<String> textZellen(String xml) throws XMLStreamException {
        XMLStreamReader reader = XMLInputFactory.newFactory().createXMLStreamReader(new StringReader(xml));
        List<String> texte = new ArrayList<>();
        while (reader.hasNext()) {
            if (reader.next() == XMLStreamReader.START_ELEMENT && reader.getLocalName().equals("t")) {
                texte.add(reader.getElementText());
            }
        }
        reader.close();
        return texte;
    }

    private static final class TrackingOutputStream extends ByteArrayOutputStream {
        private boolean geschlossen;

        @Override
        public void close() {
            geschlossen = true;
        }
    }
}
