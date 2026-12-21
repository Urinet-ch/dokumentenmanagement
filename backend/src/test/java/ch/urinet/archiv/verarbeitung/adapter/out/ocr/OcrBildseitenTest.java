package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationText;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OcrBildseitenTest {
    private static final Clock UHR = Clock.systemUTC();

    @Test
    void bildMitPfadClipIstReineBildseite() throws IOException {
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.addRect(0, 0, 100, 100);
                inhalt.clip();
                inhalt.drawImage(LosslessFactory.createFromImage(dokument,
                        new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY)), 0, 0);
            }
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite, seite.getContents().readAllBytes(),
                    Instant.now().plusSeconds(5), UHR)).isTrue();
        }
    }

    @Test
    void formUndAnnotationMitErscheinungsbildSindKeineReinenBildseiten() throws IOException {
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument,
                        new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY)), 0, 0);
                PDFormXObject form = new PDFormXObject(dokument);
                form.setBBox(new PDRectangle(10, 10));
                inhalt.drawForm(form);
            }
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite, seite.getContents().readAllBytes(),
                    Instant.now().plusSeconds(5), UHR)).isFalse();
        }
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            try (var inhalt = new PDPageContentStream(dokument, seite)) {
                inhalt.drawImage(LosslessFactory.createFromImage(dokument,
                        new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY)), 0, 0);
            }
            var annotation = new PDAnnotationText();
            annotation.getCOSObject().setItem(COSName.AP, new COSDictionary());
            seite.getAnnotations().add(annotation);
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite, seite.getContents().readAllBytes(),
                    Instant.now().plusSeconds(5), UHR)).isFalse();
        }
    }

    @Test
    void starkKomprimierterSeiteninhaltUeber16MiBFaelltInUnterZweiSekundenAufKonservativZurueck()
            throws IOException {
        byte[] pdf = OcrTestdateien.pdfMitInhaltsstroemen(2121, 2903, 20 * 1024 * 1024);
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            Instant frist = Instant.now().plusSeconds(10);
            long start = System.nanoTime();

            Set<Integer> bildseiten = OcrMyPdfAdapter.reineBildseiten(dokument, frist, UHR);

            assertThat(bildseiten).isEmpty();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        }
    }

    @Test
    void gesamtgrenze64MiBBehaeltNurVorherGepruefteSeitenBei() throws IOException {
        int seitenBytes = 13 * 1024 * 1024;
        byte[] pdf = OcrTestdateien.pdfMitInhaltsstroemen(612, 792, seitenBytes, seitenBytes, seitenBytes,
                seitenBytes, seitenBytes);
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            assertThat(OcrMyPdfAdapter.reineBildseiten(dokument, Instant.now().plusSeconds(30), UHR))
                    .containsExactly(1, 2, 3, 4);
        }
    }

    @Test
    void abgelaufeneFristUndUnterbrechungLockernNieDiePruefung() throws IOException {
        byte[] pdf = OcrTestdateien.pdfMitInhaltsstroemen(612, 792, 100);
        try (PDDocument dokument = Loader.loadPDF(pdf)) {
            assertThat(OcrMyPdfAdapter.reineBildseiten(dokument, Instant.EPOCH,
                    Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))).isEmpty();
            Thread.currentThread().interrupt();
            try {
                assertThat(OcrMyPdfAdapter.reineBildseiten(dokument, Instant.now().plusSeconds(5), UHR)).isEmpty();
            } finally {
                Thread.interrupted();
            }
        }
    }
}
