package ch.urinet.archiv.steuer;

import ch.urinet.archiv.steuer.adapter.in.rest.SteuerTabellen;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import org.apache.commons.csv.CSVFormat;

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

public class SteuerTabellenSchritte {
    private SteuerExportZeile zeile;
    private byte[] csv;
    private byte[] xlsx;

    @Angenommen("eine Steuerexportzeile mit einem formelartigen Partnertext {string}")
    public void steuerexportzeile(String partner) {
        zeile = new SteuerExportZeile(2026, "CODE", "Test", LocalDate.of(2026, 1, 1), partner,
                new BigDecimal("12.34"), "CHF", "BESTAETIGT", UUID.randomUUID(), true, "Teilposition",
                new BigDecimal("12.34"), new BigDecimal("12.34"));
    }

    @Wenn("ich diese Zeile als CSV und XLSX ausgebe")
    public void ausgeben() throws Exception {
        ByteArrayOutputStream csvZiel = new ByteArrayOutputStream();
        ByteArrayOutputStream xlsxZiel = new ByteArrayOutputStream();
        SteuerTabellen.csv(csvZiel, List.of(zeile));
        SteuerTabellen.xlsx(xlsxZiel, List.of(zeile));
        csv = csvZiel.toByteArray();
        xlsx = xlsxZiel.toByteArray();
    }

    @Dann("enthalten beide Tabellen den neutralisierten Partnertext und den präzisen Betrag")
    public void pruefen() throws Exception {
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(new String(csv, StandardCharsets.UTF_8))).getRecords();
        assertThat(records.get(1).get(4)).isEqualTo("'=1+1");
        assertThat(records.get(1).get(5)).isEqualTo("12.34");
        Path datei = Files.createTempFile("steuerexport-test-", ".xlsx");
        try {
            Files.write(datei, xlsx);
            try (ZipFile zip = new ZipFile(datei.toFile());
                 var blatt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"));
                 var stile = zip.getInputStream(zip.getEntry("xl/styles.xml"))) {
                assertThat(new String(blatt.readAllBytes(), StandardCharsets.UTF_8))
                        .contains("<c r=\"E2\" t=\"inlineStr\" s=\"1\">",
                                "<t xml:space=\"preserve\">=1+1</t>", "<v>12.34</v>")
                        .doesNotContain("<f>");
                assertThat(new String(stile.readAllBytes(), StandardCharsets.UTF_8)).contains("quotePrefix=\"1\"");
            }
        } finally {
            Files.delete(datei);
        }
    }
}
