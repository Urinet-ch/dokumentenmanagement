package ch.urinet.archiv.stapel.adapter.out.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ScanPdfPruefungTest {
    @TempDir
    Path arbeit;

    @Test
    void gueltigesPdfWirdGehashtUndSeitenGezaehlt() throws Exception {
        Path datei = arbeit.resolve("scan.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.addPage(new PDPage());
            pdf.save(datei.toFile());
        }
        var geprueft = ScanPdfPruefung.pruefsumme(datei);
        assertThat(geprueft.sha256()).matches("[0-9a-f]{64}");
        assertThat(geprueft.groesse()).isEqualTo(Files.size(datei));
        assertThat(ScanPdfPruefung.seiten(datei, geprueft.groesse(), 1024 * 1024, arbeit)).isEqualTo(2);
    }

    @Test
    void kaputtesPdfUndGrenzenWerdenAbgelehnt() throws Exception {
        Path datei = arbeit.resolve("scan.pdf");
        Files.writeString(datei, "%PDF-kaputt");
        assertThatExceptionOfType(ScanPdfPruefung.UngueltigesPdf.class)
                .isThrownBy(() -> ScanPdfPruefung.seiten(datei, Files.size(datei), 1024, arbeit))
                .extracting(ScanPdfPruefung.UngueltigesPdf::grund).isEqualTo("PDF");
        assertThatExceptionOfType(ScanPdfPruefung.UngueltigesPdf.class)
                .isThrownBy(() -> ScanPdfPruefung.seiten(datei, Files.size(datei), 1, arbeit))
                .extracting(ScanPdfPruefung.UngueltigesPdf::grund).isEqualTo("GROESSE");
        try (PDDocument pdf = new PDDocument()) {
            for (int i = 0; i < 301; i++) {
                pdf.addPage(new PDPage());
            }
            pdf.save(datei.toFile());
        }
        assertThatExceptionOfType(ScanPdfPruefung.UngueltigesPdf.class)
                .isThrownBy(() -> ScanPdfPruefung.seiten(datei, Files.size(datei), 1024 * 1024, arbeit))
                .extracting(ScanPdfPruefung.UngueltigesPdf::grund).isEqualTo("SEITENZAHL");
    }
}
