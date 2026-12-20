package ch.urinet.archiv.stapel.adapter.out.pdf;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.zip.DeflaterOutputStream;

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

    @Test
    void verwendetDieselbenGroessenUndSeitengrenzenWieDieVerarbeitung() throws Exception {
        Path pdf = verzeichnis.resolve("mehrseitig.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(72, 72)));
            dokument.addPage(new PDPage(new PDRectangle(72, 72)));
            dokument.save(pdf.toFile());
        }

        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild(1, 300,
                Duration.ofSeconds(30), Duration.ofMinutes(10)).png(pdf, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("Grössengrenze");
        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild(1_000_000, 1,
                Duration.ofSeconds(30), Duration.ofMinutes(10)).png(pdf, 1))
                .isInstanceOf(IOException.class);
    }

    @Test
    void beendetUndRaumtVorschauNachAblaufDerKonfiguriertenFristAuf() throws Exception {
        Path pdf = verzeichnis.resolve("zeitgrenze.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(72, 72)));
            dokument.save(pdf.toFile());
        }

        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild(1_000_000, 300,
                Duration.ofMillis(1), Duration.ofMinutes(10)).png(pdf, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("Zeitgrenze");
        try (var dateien = java.nio.file.Files.list(verzeichnis)) {
            assertThat(dateien.map(path -> path.getFileName().toString()))
                    .containsExactly("zeitgrenze.pdf");
        }
    }

    @Test
    void teiltDenProzessplatzMitDerSeitenanalyse() throws Exception {
        Path pdf = verzeichnis.resolve("gemeinsamer-platz.pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage(new PDRectangle(72, 72)));
            dokument.save(pdf.toFile());
        }

        assertThat(PdfBoxProzessPlatz.PLATZ.tryAcquire(1, TimeUnit.SECONDS)).isTrue();
        try {
            assertThatThrownBy(() -> new PdfBoxStapelSeitenbild(1_000_000, 300,
                    Duration.ofSeconds(3), Duration.ofSeconds(3)).png(pdf, 1))
                    .isInstanceOf(IOException.class).hasMessageContaining("Zeitgrenze");
            assertThatThrownBy(() -> new PdfBoxSeitenAnalyse(1_000_000, 300,
                    Duration.ofSeconds(3), Duration.ofSeconds(3)).analysieren(pdf, new BigDecimal("0.005")))
                    .isInstanceOf(IOException.class).hasMessageContaining("Gesamtzeitgrenze");
        } finally {
            PdfBoxProzessPlatz.PLATZ.release();
        }
    }

    @Test
    void kopiertOriginalErstMitRenderplatz() throws Exception {
        var kopiert = new java.util.concurrent.atomic.AtomicBoolean();
        assertThat(PdfBoxProzessPlatz.PLATZ.tryAcquire(1, TimeUnit.SECONDS)).isTrue();
        try {
            assertThatThrownBy(() -> new PdfBoxStapelSeitenbild(1_000_000, 300,
                    Duration.ofMillis(20), Duration.ofMillis(20)).png(() -> {
                        kopiert.set(true);
                        return verzeichnis.resolve("original.pdf");
                    }, 1)).isInstanceOf(IOException.class).hasMessageContaining("Zeitgrenze");
            assertThat(kopiert).isFalse();
        } finally {
            PdfBoxProzessPlatz.PLATZ.release();
        }
    }

    @Test
    void bildetArbeitsspeicherfehlerDesVorschauworkersAb() throws Exception {
        Path pdf = pdfMitRiesigemBild();

        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(pdf, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("Arbeitsspeichergrenze");
    }

    @Test
    void bildetRenderfehlerDesVorschauworkersAb() throws Exception {
        Path pdf = verzeichnis.resolve("ungueltig.pdf");
        Files.writeString(pdf, "kein PDF");

        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(pdf, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("PDF-Seite konnte nicht gerendert werden");
    }

    @Test
    void lehntPngAusgabeUeberDerBildgrenzeAb() throws Exception {
        Path pdf = pdfMitRauschen();

        assertThatThrownBy(() -> new PdfBoxStapelSeitenbild().png(pdf, 1))
                .isInstanceOf(IOException.class).hasMessageContaining("PDF-Seite konnte nicht gerendert werden");
    }

    private Path pdfMitRiesigemBild() throws IOException {
        Path pdf = verzeichnis.resolve("riesiges-bild.pdf");
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage(new PDRectangle(72, 72));
            dokument.addPage(seite);
            var bildStrom = dokument.getDocument().createCOSStream();
            bildStrom.setInt(COSName.WIDTH, 17_000);
            bildStrom.setInt(COSName.HEIGHT, 17_000);
            bildStrom.setInt(COSName.BITS_PER_COMPONENT, 8);
            bildStrom.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY);
            bildStrom.setItem(COSName.FILTER, COSName.FLATE_DECODE);
            try (OutputStream komprimiert = new DeflaterOutputStream(bildStrom.createRawOutputStream())) {
                byte[] nullen = new byte[1024 * 1024];
                long rest = 17_000L * 17_000L;
                while (rest > 0) {
                    int laenge = (int) Math.min(rest, nullen.length);
                    komprimiert.write(nullen, 0, laenge);
                    rest -= laenge;
                }
            }
            var bild = new PDImageXObject(new PDStream(bildStrom), seite.getResources());
            try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(bild, 0, 0, 72, 72);
            }
            dokument.save(pdf.toFile());
        }
        return pdf;
    }

    private Path pdfMitRauschen() throws IOException {
        Path pdf = verzeichnis.resolve("rauschen.pdf");
        BufferedImage bild = new BufferedImage(3_000, 3_000, BufferedImage.TYPE_3BYTE_BGR);
        try {
            new Random(1134).nextBytes(((DataBufferByte) bild.getRaster().getDataBuffer()).getData());
            try (PDDocument dokument = new PDDocument()) {
                PDPage seite = new PDPage(new PDRectangle(3_000, 3_000));
                dokument.addPage(seite);
                var bildXObject = LosslessFactory.createFromImage(dokument, bild);
                try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                    inhalt.drawImage(bildXObject, 0, 0, 3_000, 3_000);
                }
                dokument.save(pdf.toFile());
            }
        } finally {
            bild.flush();
        }
        return pdf;
    }
}
