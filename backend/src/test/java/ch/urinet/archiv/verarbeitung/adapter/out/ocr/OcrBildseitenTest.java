package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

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

import static org.assertj.core.api.Assertions.assertThat;

class OcrBildseitenTest {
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
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite)).isTrue();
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
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite)).isFalse();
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
            assertThat(OcrMyPdfAdapter.istReineBildseite(seite)).isFalse();
        }
    }
}
