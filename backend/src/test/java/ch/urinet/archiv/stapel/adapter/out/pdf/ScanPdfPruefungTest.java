package ch.urinet.archiv.stapel.adapter.out.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import ch.urinet.archiv.dokument.domain.Dateipruefung;
import ch.urinet.archiv.dokument.domain.Dateityp;
import ch.urinet.archiv.stapel.application.ScanPdfPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScanPdfPruefungTest {
    private final ScanPdfPruefung pruefung = new ScanPdfPruefung();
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
        var geprueft = pruefung.pruefsumme(datei);
        assertThat(geprueft.sha256()).matches("[0-9a-f]{64}");
        assertThat(geprueft.groesse()).isEqualTo(Files.size(datei));
        assertThat(pruefung.seiten(datei, geprueft.groesse(), 1024 * 1024, arbeit)).isEqualTo(2);
    }

    @Test
    void pdfOhneSeitenWirdSauberAbgelehntUndBleibtUnveraendert() throws Exception {
        Path datei = arbeit.resolve("ohne-seiten.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.save(datei.toFile());
        }
        byte[] original = Files.readAllBytes(datei);
        var pruefsumme = pruefung.pruefsumme(datei);

        assertThatExceptionOfType(ScanPdfPort.UngueltigesPdf.class)
                .isThrownBy(() -> pruefung.seiten(datei, pruefsumme.groesse(), 1024 * 1024, arbeit))
                .extracting(ScanPdfPort.UngueltigesPdf::grund).isEqualTo("SEITENZAHL");
        assertThat(Files.readAllBytes(datei)).isEqualTo(original);
        Path gueltig = arbeit.resolve("mit-seite.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(gueltig.toFile());
        }
        assertThat(pruefung.seiten(gueltig, Files.size(gueltig), 1024 * 1024, arbeit)).isOne();
    }

    @Test
    void pdfOhneSeitenBestehtDieGrobeStrukturpruefungDesNormalenUploads() throws Exception {
        Path datei = arbeit.resolve("ohne-seiten-normal.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.save(datei.toFile());
        }
        byte[] inhalt = Files.readAllBytes(datei);
        int kopfLaenge = Math.min(Dateipruefung.KOPF, inhalt.length);
        int endeLaenge = Math.min(Dateipruefung.ENDE, inhalt.length);

        assertThat(Dateipruefung.ausKopf(Arrays.copyOf(inhalt, kopfLaenge), inhalt.length))
                .contains(Dateityp.PDF);
        assertThat(Dateipruefung.lesbar(Dateityp.PDF, Arrays.copyOf(inhalt, kopfLaenge),
                Arrays.copyOfRange(inhalt, inhalt.length - endeLaenge, inhalt.length), inhalt.length)).isTrue();
    }

    @Test
    void kaputtesPdfUndGrenzenWerdenAbgelehnt() throws Exception {
        Path datei = arbeit.resolve("scan.pdf");
        Files.writeString(datei, "%PDF-kaputt");
        assertThatExceptionOfType(ScanPdfPort.UngueltigesPdf.class)
                .isThrownBy(() -> pruefung.seiten(datei, Files.size(datei), 1024, arbeit))
                .extracting(ScanPdfPort.UngueltigesPdf::grund).isEqualTo("PDF");
        assertThatExceptionOfType(ScanPdfPort.UngueltigesPdf.class)
                .isThrownBy(() -> pruefung.seiten(datei, Files.size(datei), 1, arbeit))
                .extracting(ScanPdfPort.UngueltigesPdf::grund).isEqualTo("GROESSE");
        try (PDDocument pdf = new PDDocument()) {
            for (int i = 0; i < 301; i++) {
                pdf.addPage(new PDPage());
            }
            pdf.save(datei.toFile());
        }
        assertThatExceptionOfType(ScanPdfPort.UngueltigesPdf.class)
                .isThrownBy(() -> pruefung.seiten(datei, Files.size(datei), 1024 * 1024, arbeit))
                .extracting(ScanPdfPort.UngueltigesPdf::grund).isEqualTo("SEITENZAHL");
    }

    @Test
    void scratchDateisystemfehlerWirdNichtAlsUngueltigesPdfBehandelt() throws Exception {
        Path datei = arbeit.resolve("scan.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(datei.toFile());
        }
        Path keinVerzeichnis = Files.writeString(arbeit.resolve("scratch"), "synthetisch");
        assertThatThrownBy(() -> pruefung.seiten(datei, Files.size(datei), 1024 * 1024, keinVerzeichnis))
                .isInstanceOf(java.io.IOException.class)
                .isNotInstanceOf(ScanPdfPort.UngueltigesPdf.class);
    }
}
