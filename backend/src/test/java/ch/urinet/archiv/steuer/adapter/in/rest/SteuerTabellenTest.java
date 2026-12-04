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
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerTabellenTest {
    private static final UUID DOKUMENT = UUID.fromString("12345678-0000-0000-0000-123456789012");

    @Test
    void csvSchuetztFormelpraefixeUndErhaeltTeilbetragUndSonderzeichen() throws Exception {
        List<String> texte = List.of("=1+1", "+1", "-1", "@test", "\tformel", "Text; \"A\"\nB");
        List<SteuerExportZeile> zeilen = texte.stream().map(SteuerTabellenTest::zeile).toList();
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.csv(ausgabe, zeilen);
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(ausgabe.toString(StandardCharsets.UTF_8))).getRecords();
        assertThat(records).hasSize(7);
        for (int i = 0; i < 5; i++) {
            assertThat(records.get(i + 1).get(4)).isEqualTo("'" + texte.get(i));
        }
        assertThat(records.get(6).get(4)).isEqualTo(texte.get(5));
        assertThat(records.get(1).get(5)).isEqualTo("1234567890.12");
        assertThat(records.get(1).get(9)).isEqualTo("Ja");
        assertThat(records.get(1).get(10)).isEqualTo("'=Begründung");
        assertThat(records.get(1).get(8)).isEqualTo("/dokumente/" + DOKUMENT);
        assertThat(records.get(1).get(11)).isEqualTo("1234567890.12");
        assertThat(records.get(1).get(12)).isEqualTo("1234567890.12");
    }

    @Test
    void xlsxSchreibtTexteAlsDatenUndBetragPraezise(@TempDir Path temp) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        SteuerTabellen.xlsx(ausgabe, List.of(zeile("=1+1"), zeile("+1"), zeile("-1"), zeile("@x"),
                zeile("\tformel")));
        Path datei = temp.resolve("test.xlsx");
        Files.write(datei, ausgabe.toByteArray());
        String blatt;
        try (ZipFile zip = new ZipFile(datei.toFile());
             var inhalt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
            blatt = new String(inhalt.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(blatt).contains("<v>1234567890.12</v>", "&apos;=1+1", "&apos;+1", "&apos;-1",
                "&apos;@x", "&apos;&#x9;formel", "&apos;=Begr&#xfc;ndung").doesNotContain("<f>");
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

    private static SteuerExportZeile zeile(String partner) {
        return new SteuerExportZeile(2026, "CODE", "Kategorie", LocalDate.of(2026, 1, 2), partner,
                new BigDecimal("1234567890.12"), "CHF", "BESTAETIGT", DOKUMENT, true, "=Begründung",
                new BigDecimal("1234567890.12"), new BigDecimal("1234567890.12"));
    }
}
