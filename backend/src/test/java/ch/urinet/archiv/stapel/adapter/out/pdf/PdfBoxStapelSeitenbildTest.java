package ch.urinet.archiv.stapel.adapter.out.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxStapelSeitenbildTest {

    @TempDir
    Path verzeichnis;

    @Test
    void rendertEineOriginalseiteAlsPngUndBegrenztSeitenzahlUndBildflaeche() throws Exception {
        Path pdf = verzeichnis.resolve("original.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(72, 72)));
            dokument.save(pdf.toFile());
        }

        byte[] bild = new PdfBoxStapelSeitenbild().png(pdf, 1);
        assertThat(bild).startsWith((byte) 0x89, (byte) 0x50, (byte) 0x4e, (byte) 0x47);
        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(pdf, 2))
                .isInstanceOf(IOException.class);

        Path zuGross = verzeichnis.resolve("zu-gross.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(5_000, 4_000)));
            dokument.save(zuGross.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(zuGross, 1))
                .isInstanceOf(IOException.class);

        Path grosseEinheit = verzeichnis.resolve("grosse-einheit.pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(72, 72));
            seite.setUserUnit(10_000);
            dokument.addPage(seite);
            dokument.save(grosseEinheit.toFile());
        }
        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(grosseEinheit, 1))
                .isInstanceOf(IOException.class);
    }
}
