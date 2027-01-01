package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfFormularwerteTest {
    @Test
    void liestNurSichtbareTextUndAnzeigewerteAufIhrerSeite() throws Exception {
        byte[] datei;
        try (PDDocument dokument = new PDDocument(); var aus = new ByteArrayOutputStream()) {
            PDPage erste = new PDPage();
            PDPage zweite = new PDPage();
            dokument.addPage(erste);
            dokument.addPage(zweite);
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);

            PDTextField text = new PDTextField(formular);
            text.setPartialName("text");
            text.getCOSObject().setString(COSName.V, "Alpha\nBeta");
            formular.getFields().add(text);
            zweite.getAnnotations().add(text.getWidgets().getFirst());

            PDTextField passwort = new PDTextField(formular);
            passwort.setPartialName("passwort");
            passwort.setPassword(true);
            passwort.getCOSObject().setString(COSName.V, "Geheimwert");
            formular.getFields().add(passwort);
            erste.getAnnotations().add(passwort.getWidgets().getFirst());

            PDTextField verborgen = new PDTextField(formular);
            verborgen.setPartialName("verborgen");
            verborgen.getCOSObject().setString(COSName.V, "Unsichtbar");
            verborgen.getWidgets().getFirst().setHidden(true);
            formular.getFields().add(verborgen);
            erste.getAnnotations().add(verborgen.getWidgets().getFirst());

            PDComboBox auswahl = new PDComboBox(formular);
            auswahl.setPartialName("auswahl");
            auswahl.setOptions(List.of("export"), List.of("Anzeigewert"));
            auswahl.getCOSObject().setString(COSName.V, "export");
            formular.getFields().add(auswahl);
            erste.getAnnotations().add(auswahl.getWidgets().getFirst());

            PDCheckBox box = new PDCheckBox(formular);
            box.setPartialName("box");
            box.getCOSObject().setName(COSName.V, "Markiert");
            formular.getFields().add(box);
            erste.getAnnotations().add(box.getWidgets().getFirst());
            dokument.save(aus);
            datei = aus.toByteArray();
        }
        try (PDDocument dokument = Loader.loadPDF(datei)) {
            assertThat(PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(10), Clock.systemUTC()))
                    .containsExactly(new PdfFormularwerte.Wert(2, "Alpha\nBeta"),
                            new PdfFormularwerte.Wert(1, "Anzeigewert"));
        }
    }

    @Test
    void ergaenztProSeiteNormalisiertUndOhneDuplikate() {
        String text = FormularSeitentext.ergaenzen("Cafe\u0301\n\fZweite Seite\f", List.of(
                new PdfFormularwerte.Wert(1, "Café"),
                new PdfFormularwerte.Wert(2, "Cafe\u0301"),
                new PdfFormularwerte.Wert(2, "Erste\fZweite"),
                new PdfFormularwerte.Wert(3, "ausserhalb")));
        assertThat(text).isEqualTo("Café\n\fZweite Seite\nCafé\n\nErste Zweite\n\f");
    }

    @Test
    void fehlendesFormularUndAbgelaufeneFrist() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage());
            assertThat(PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(10), Clock.systemUTC())).isEmpty();
            assertThatThrownBy(() -> PdfFormularwerte.lesen(dokument, Instant.EPOCH, Clock.systemUTC()))
                    .isInstanceOf(java.io.IOException.class);
        }
    }

    @Test
    void kaputtesFormularWirdNichtDurchDenLeserRepariert() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage());
            var formular = new COSDictionary();
            formular.setString(COSName.FIELDS, "ungültig");
            dokument.getDocumentCatalog().getCOSObject().setItem(COSName.ACRO_FORM, formular);
            try {
                PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(10), Clock.systemUTC());
            } catch (RuntimeException | java.io.IOException erwartet) {
                assertThat(formular.getString(COSName.FIELDS)).isEqualTo("ungültig");
            }
            assertThat(formular.getString(COSName.FIELDS)).isEqualTo("ungültig");
        }
    }
}
