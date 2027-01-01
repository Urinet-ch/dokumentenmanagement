package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSInputStream;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.pdmodel.interactive.form.PDCheckBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDComboBox;
import org.apache.pdfbox.pdmodel.interactive.form.PDNonTerminalField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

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
    void grossesRealistischesFormularBleibtVollstaendigLesbar() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            List<String> beispielwerte = List.of("Muster AG, Musterweg 12, 6462 Seedorf",
                    "Referenz 2026-003, Datum 08.11.2026", "Rechnungsbetrag CHF 1'234.50, Zahlungsfrist 30 Tage",
                    "Kontakt kontakt@example.invalid, Rückfrage an Sachbearbeitung");
            StringBuilder volltext = new StringBuilder();
            for (int seiteNr = 0; seiteNr < 40; seiteNr++) {
                PDPage seite = new PDPage();
                dokument.addPage(seite);
                volltext.append("Seite ").append(seiteNr + 1).append('\f');
                for (int feldNr = 0; feldNr < 20; feldNr++) {
                    String wert = beispielwerte.get(feldNr % beispielwerte.size());
                    PDTextField feld = new PDTextField(formular);
                    feld.setPartialName("feld" + seiteNr + "-" + feldNr);
                    feld.getCOSObject().setString(COSName.V, wert);
                    formular.getFields().add(feld);
                    seite.getAnnotations().add(feld.getWidgets().getFirst());
                }
            }

            var werte = PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20), Clock.systemUTC());
            String ergaenzt = FormularSeitentext.ergaenzen(volltext.toString(), werte);

            assertThat(werte).hasSize(800)
                    .contains(new PdfFormularwerte.Wert(1, beispielwerte.getFirst()),
                            new PdfFormularwerte.Wert(40, beispielwerte.getLast()));
            String letzteSeite = ergaenzt.substring(ergaenzt.lastIndexOf('\f', ergaenzt.length() - 2) + 1);
            assertThat(letzteSeite).contains("Seite 40", beispielwerte.getLast());
        }
    }

    @Test
    void sehrLangerWertInUnsichtbaremFeldVerhindertAndereFelderNicht() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDTextField verborgen = new PDTextField(formular);
            verborgen.setPartialName("verborgen");
            verborgen.getCOSObject().setString(COSName.V, "x".repeat(
                    2 * PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN + 1));
            verborgen.getWidgets().getFirst().setHidden(true);
            formular.getFields().add(verborgen);
            seite.getAnnotations().add(verborgen.getWidgets().getFirst());
            PDTextField sichtbar = new PDTextField(formular);
            sichtbar.setPartialName("sichtbar");
            sichtbar.getCOSObject().setString(COSName.V, "Sichtbarer Wert");
            formular.getFields().add(sichtbar);
            seite.getAnnotations().add(sichtbar.getWidgets().getFirst());

            assertThat(PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20), Clock.systemUTC()))
                    .containsExactly(new PdfFormularwerte.Wert(1, "Sichtbarer Wert"));
        }
    }

    @Test
    void prueftSehrLangenRohwertVorDerDekodierung() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDTextField feld = new PDTextField(formular);
            feld.setPartialName("lang");
            feld.getCOSObject().setString(COSName.V, "x".repeat(2 * PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN + 1));
            formular.getFields().add(feld);
            seite.getAnnotations().add(feld.getWidgets().getFirst());

            assertThatThrownBy(() -> PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20),
                    Clock.systemUTC()))
                    .isInstanceOf(FormulartextGrenzeException.class)
                    .hasMessage("Formulartext-Grenze überschritten");
        }
    }

    @Test
    void geerbterWertWirdGelesen() throws Exception {
        assertThat(mitGeerbtemWert(new COSString("Geerbter Wert")))
                .containsExactly(new PdfFormularwerte.Wert(1, "Geerbter Wert"));
    }

    @Test
    void prueftAuchEinenGeerbtenRohwert() {
        // 2 MiB + 1 Leerzeichen: ohne Vorprüfung fiele der Wert erst nach dem Dekodieren als leer weg
        assertThatThrownBy(() -> mitGeerbtemWert(
                new COSString(" ".repeat(2 * PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN + 1))))
                .isInstanceOf(FormulartextGrenzeException.class);
    }

    @Test
    void wertAlsDatenstromWirdNichtAusgepackt() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            COSStream strom = new COSStream() {
                @Override
                public String toTextString() {
                    throw new AssertionError("Datenstrom dekodiert");
                }

                @Override
                public COSInputStream createInputStream() {
                    throw new AssertionError("Datenstrom dekodiert");
                }
            };
            try (var ausgabe = strom.createOutputStream(COSName.FLATE_DECODE)) {
                ausgabe.write(new byte[3 * PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN]);
            }
            textfeld(formular, seite, "strom", strom);
            textfeld(formular, seite, "text", new COSString("Gewöhnlicher Wert"));

            assertThat(PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20), Clock.systemUTC()))
                    .containsExactly(new PdfFormularwerte.Wert(1, "Gewöhnlicher Wert"));
        }
    }

    @Test
    void zaehltMehrfachVerwendeteAuswahlwerteBeiJederVerwendung() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            PDComboBox auswahl = new PDComboBox(formular);
            auswahl.setPartialName("auswahl");
            COSArray paar = new COSArray();
            paar.add(new COSString("a"));
            paar.add(new COSString("x".repeat(1024 * 1024)));
            COSArray optionen = new COSArray();
            for (int i = 0; i < 3; i++) {
                optionen.add(paar);
            }
            auswahl.getCOSObject().setItem(COSName.OPT, optionen);
            auswahl.getCOSObject().setString(COSName.V, "b");
            formular.getFields().add(auswahl);
            seite.getAnnotations().add(auswahl.getWidgets().getFirst());

            assertThatThrownBy(() -> PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20),
                    Clock.systemUTC())).isInstanceOf(FormulartextGrenzeException.class);
        }
    }

    private static List<PdfFormularwerte.Wert> mitGeerbtemWert(COSString wert) throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            PDNonTerminalField gruppe = new PDNonTerminalField(formular);
            gruppe.setPartialName("gruppe");
            gruppe.getCOSObject().setItem(COSName.V, wert);
            PDTextField kind = new PDTextField(formular);
            kind.setPartialName("kind");
            kind.getCOSObject().setItem(COSName.PARENT, gruppe);
            gruppe.setChildren(List.of(kind));
            formular.getFields().add(gruppe);
            seite.getAnnotations().add(kind.getWidgets().getFirst());
            return PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20), Clock.systemUTC());
        }
    }

    private static void textfeld(PDAcroForm formular, PDPage seite, String name, COSBase wert) throws Exception {
        PDTextField feld = new PDTextField(formular);
        feld.setPartialName(name);
        feld.getCOSObject().setItem(COSName.V, wert);
        formular.getFields().add(feld);
        seite.getAnnotations().add(feld.getWidgets().getFirst());
    }

    @Test
    void begrenztFruehVieleLangeWerteUeberVieleSeiten(@TempDir Path tempDir) throws Exception {
        Path pdf = tempDir.resolve("formular.pdf");
        String langerWert = "X".repeat(4096);
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            for (int seiteNr = 0; seiteNr < 256; seiteNr++) {
                PDPage seite = new PDPage();
                dokument.addPage(seite);
                for (int feldNr = 0; feldNr < 4; feldNr++) {
                    PDTextField feld = new PDTextField(formular);
                    feld.setPartialName("feld" + seiteNr + "-" + feldNr);
                    feld.getCOSObject().setString(COSName.V, langerWert);
                    formular.getFields().add(feld);
                    seite.getAnnotations().add(feld.getWidgets().getFirst());
                }
            }
            dokument.save(pdf.toFile());
        }

        assertThatThrownBy(() -> PdfFormularwerte.lesen(pdf, tempDir, Instant.now().plusSeconds(20),
                Clock.systemUTC()))
                .isInstanceOf(FormulartextGrenzeException.class)
                .hasMessage("Formulartext-Grenze überschritten");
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
    void wertImLaengerenWortWirdErgaenzt() {
        assertThat(ergaenzt("Kunzmann AG, Jahr 2012, Betrag 1250.00\n\f", "Kunz", "12", "1250", "AG", "1250.00"))
                .isEqualTo("Kunzmann AG, Jahr 2012, Betrag 1250.00\n\nKunz\n\n12\n\n1250\n\f");
    }

    @Test
    void andereAbstaendeUndZeilenumbruecheGeltenAlsVorhanden() {
        String seite = "Erste Zeile\n      Zweite   Zeile\n\f";
        assertThat(ergaenzt(seite, "Erste Zeile\nZweite Zeile", "Erste Zeile\rZweite Zeile", "Zweite Zeile"))
                .isEqualTo(seite);
    }

    @Test
    void gleicherWertInZweiFeldernWirdEinmalErgaenzt() {
        assertThat(ergaenzt("Seite\n\f", "Kunz", "Kunz")).isEqualTo("Seite\n\nKunz\n\f");
    }

    @Test
    void formulartextGrenzeVerwirftDieGesamteErgaenzung() {
        String volltext = "Seiteninhalt\n\f";
        assertThatThrownBy(() -> FormularSeitentext.ergaenzen(volltext, List.of(
                new PdfFormularwerte.Wert(1, "z".repeat(PdfFormularwerte.MAX_FORMULARTEXT_ZEICHEN - 4)),
                new PdfFormularwerte.Wert(1, "weitere Ergänzung"))))
                .isInstanceOf(FormulartextGrenzeException.class)
                .hasMessage("Formulartext-Grenze überschritten");
        assertThat(volltext).isEqualTo("Seiteninhalt\n\f");
    }

    @Test
    void vieleFelderAufVielenSeitenBleibenInDerZeit() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            for (int i = 0; i < 3000; i++) {
                PDPage seite = new PDPage();
                dokument.addPage(seite);
                PDTextField feld = new PDTextField(formular);
                feld.setPartialName("feld" + i);
                feld.getCOSObject().setString(COSName.V, "Wert" + i);
                formular.getFields().add(feld);
                seite.getAnnotations().add(feld.getWidgets().getFirst());
            }

            var werte = PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(20), Clock.systemUTC());

            assertThat(werte).hasSize(3000).last().isEqualTo(new PdfFormularwerte.Wert(3000, "Wert2999"));
        }
    }

    private static String ergaenzt(String seiten, String... werte) {
        return FormularSeitentext.ergaenzen(seiten,
                Stream.of(werte).map(wert -> new PdfFormularwerte.Wert(1, wert)).toList());
    }

    @Test
    void feldOhneEintragInDerSeiteWirdNichtAngezeigtUndFehltImText() throws Exception {
        try (PDDocument dokument = new PDDocument()) {
            PDPage seite = new PDPage();
            dokument.addPage(seite);
            PDAcroForm formular = new PDAcroForm(dokument);
            dokument.getDocumentCatalog().setAcroForm(formular);
            PDTextField feld = new PDTextField(formular);
            feld.setPartialName("verwaist");
            feld.getCOSObject().setString(COSName.V, "Verwaist");
            feld.getWidgets().getFirst().setPage(seite);
            formular.getFields().add(feld);

            assertThat(PdfFormularwerte.lesen(dokument, Instant.now().plusSeconds(10), Clock.systemUTC())).isEmpty();
        }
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
