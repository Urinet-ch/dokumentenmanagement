package ch.urinet.archiv.steuer.adapter.out.pdf;

import ch.urinet.archiv.steuer.application.SteuerMappeInhalt;
import ch.urinet.archiv.steuer.application.SteuerMappePdf;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.documentinterchange.markedcontent.PDPropertyList;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@ApplicationScoped
public class PdfBoxSteuerMappe implements SteuerMappePdf {
    private static final long MAX_SCRATCH = 512L * 1024 * 1024;
    private static final String SCHRIFT = "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";
    private static final float RAND = 42;
    private static final float ZEILENABSTAND = 14;
    private static final float SCHRIFTGROESSE = 10;
    private static final DateTimeFormatter DATUM_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT);

    @Override
    public Ergebnis erstellen(int steuerjahr, SteuerMappeInhalt inhalt, Map<UUID, Path> dateien, OutputStream ziel,
                              Path arbeitsverzeichnis, SteuerMappeGrenzen grenzen) throws IOException {
        List<SteuerMappeInhalt.Beleg> belege = inhalt.belege().stream()
                .sorted(Comparator.comparing(SteuerMappeInhalt.Beleg::sortierKategorie)
                        .thenComparing(SteuerMappeInhalt.Beleg::datum,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(SteuerMappeInhalt.Beleg::dokumentId))
                .toList();
        Map<UUID, Integer> seitenJeDokument = new HashMap<>();
        int dokumentseiten = 0;
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH)
                .setTempDir(arbeitsverzeichnis.toFile());
        for (SteuerMappeInhalt.Beleg beleg : belege) {
            Path datei = dateien.get(beleg.dokumentId());
            if (datei == null) {
                throw new IOException("PDF/A-Datei der Mappe fehlt");
            }
            try (PDDocument pdf = Loader.loadPDF(datei.toFile(), cache.streamCache)) {
                int seiten = pdf.getNumberOfPages();
                if (seiten != beleg.seiten()) {
                    throw new IOException("Seitenzahl der archivierten PDF/A-Datei weicht ab");
                }
                dokumentseiten = Math.addExact(dokumentseiten, seiten);
                grenzen.seiten(dokumentseiten);
                seitenJeDokument.put(beleg.dokumentId(), seiten);
            }
        }

        Path vorlaeufig = arbeitsverzeichnis.resolve("inhaltsverzeichnis-vorlaeufig.pdf");
        int verzeichnisSeiten = verzeichnisErstellen(steuerjahr, belege, seitenJeDokument, Map.of(), vorlaeufig,
                arbeitsverzeichnis);
        Map<UUID, Seitenbereich> bereiche = seitenbereiche(belege, seitenJeDokument, verzeichnisSeiten);
        Path verzeichnis = arbeitsverzeichnis.resolve("inhaltsverzeichnis.pdf");
        int endgueltigeSeiten = verzeichnisErstellen(steuerjahr, belege, seitenJeDokument, bereiche, verzeichnis,
                arbeitsverzeichnis);
        if (endgueltigeSeiten != verzeichnisSeiten) {
            throw new IOException("Seitenzahl des Inhaltsverzeichnisses änderte sich");
        }
        long gesamtseiten = (long) verzeichnisSeiten + dokumentseiten;
        grenzen.seiten(gesamtseiten);

        PDFMergerUtility merger = new PDFMergerUtility();
        merger.addSource(verzeichnis.toFile());
        for (SteuerMappeInhalt.Beleg beleg : belege) {
            merger.addSource(dateien.get(beleg.dokumentId()).toFile());
        }
        merger.setDestinationStream(ziel);
        merger.mergeDocuments(cache.streamCache);
        return new Ergebnis(belege.size(), Math.toIntExact(gesamtseiten));
    }

    private static Map<UUID, Seitenbereich> seitenbereiche(List<SteuerMappeInhalt.Beleg> belege,
                                                            Map<UUID, Integer> seiten, int verzeichnisSeiten) {
        Map<UUID, Seitenbereich> bereiche = new HashMap<>();
        int naechsteSeite = verzeichnisSeiten + 1;
        for (SteuerMappeInhalt.Beleg beleg : belege) {
            int ende = naechsteSeite + seiten.get(beleg.dokumentId()) - 1;
            bereiche.put(beleg.dokumentId(), new Seitenbereich(naechsteSeite, ende));
            naechsteSeite = ende + 1;
        }
        return bereiche;
    }

    private static int verzeichnisErstellen(int steuerjahr, List<SteuerMappeInhalt.Beleg> belege,
                                             Map<UUID, Integer> seiten, Map<UUID, Seitenbereich> bereiche,
                                             Path ziel, Path arbeitsverzeichnis) throws IOException {
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_SCRATCH)
                .setTempDir(arbeitsverzeichnis.toFile());
        try (PDDocument dokument = new PDDocument(cache.streamCache)) {
            PDFont schrift;
            try (InputStream font = PDDocument.class.getResourceAsStream(SCHRIFT)) {
                if (font == null) {
                    throw new IOException("PDF-Schrift fehlt");
                }
                schrift = PDType0Font.load(dokument, font, true);
            }
            PageWriter writer = new PageWriter(dokument, schrift, steuerjahr);
            if (belege.isEmpty()) {
                writer.zeile("Keine bestätigten Markierungen für dieses Steuerjahr.");
            }
            List<Verzeichniszeile> zeilen = belege.stream()
                    .flatMap(beleg -> beleg.markierungen().stream().map(m -> new Verzeichniszeile(beleg, m)))
                    .sorted(Comparator.comparing((Verzeichniszeile z) -> z.markierung().kategorieCode())
                            .thenComparing(z -> z.beleg().datum(), Comparator.nullsLast(Comparator.naturalOrder()))
                            .thenComparing(z -> z.beleg().dokumentId())
                            .thenComparing(z -> z.markierung().id()))
                    .toList();
            for (Verzeichniszeile zeile : zeilen) {
                SteuerMappeInhalt.Beleg beleg = zeile.beleg();
                SteuerMappeInhalt.Markierung markierung = zeile.markierung();
                Seitenbereich bereich = bereiche.get(beleg.dokumentId());
                String seitenText = bereich == null ? "Seiten: 0000-0000"
                        : "Seiten: " + String.format(Locale.ROOT, "%4d-%4d", bereich.von(), bereich.bis());
                writer.zeile("Kategorie: " + markierung.kategorieName() + " (" + markierung.kategorieCode() + ")");
                writer.zeile("Datum: " + datum(beleg.datum()) + " | Partner: " + partner(beleg.partner()));
                writer.zeile("Betrag: " + markierung.waehrung() + " " + betrag(markierung.betrag())
                        + " | " + seitenText);
                writer.zeile("");
            }
            writer.schliessen();
            dokument.save(ziel.toFile());
            return dokument.getNumberOfPages();
        }
    }

    private record Verzeichniszeile(SteuerMappeInhalt.Beleg beleg, SteuerMappeInhalt.Markierung markierung) {
    }

    private static String datum(LocalDate datum) {
        return datum == null ? "ohne Datum" : datum.format(DATUM_FORMAT);
    }

    private static String betrag(BigDecimal betrag) {
        DecimalFormatSymbols symbole = DecimalFormatSymbols.getInstance(Locale.ROOT);
        symbole.setGroupingSeparator('\'');
        symbole.setDecimalSeparator('.');
        DecimalFormat format = new DecimalFormat("#,##0.00", symbole);
        format.setRoundingMode(RoundingMode.UNNECESSARY);
        return format.format(betrag);
    }

    private static String partner(String partner) {
        return partner == null || partner.isBlank() ? "ohne Partner" : partner;
    }

    private record Seitenbereich(int von, int bis) {
    }

    static final class PageWriter {
        private final PDDocument dokument;
        private final PDFont schrift;
        private final int steuerjahr;
        private PDPageContentStream inhalt;
        private float y;

        private PageWriter(PDDocument dokument, PDFont schrift, int steuerjahr) throws IOException {
            this.dokument = dokument;
            this.schrift = schrift;
            this.steuerjahr = steuerjahr;
            neueSeite();
        }

        private void zeile(String text) throws IOException {
            List<TextZeile> zeilen = zeilen(text, schrift, SCHRIFTGROESSE,
                    PDRectangle.A4.getWidth() - 2 * RAND);
            for (TextZeile zeile : zeilen) {
                if (y < RAND) {
                    inhalt.close();
                    neueSeite();
                }
                boolean ersetzt = !zeile.sichtbar().equals(zeile.original());
                if (ersetzt) {
                    COSDictionary eigenschaften = new COSDictionary();
                    eigenschaften.setString(COSName.getPDFName("ActualText"), zeile.original());
                    inhalt.beginMarkedContent(COSName.getPDFName("Span"), PDPropertyList.create(eigenschaften));
                }
                inhalt.beginText();
                inhalt.setFont(schrift, SCHRIFTGROESSE);
                inhalt.newLineAtOffset(RAND, y);
                inhalt.showText(zeile.sichtbar());
                inhalt.endText();
                if (ersetzt) {
                    inhalt.endMarkedContent();
                }
                y -= ZEILENABSTAND;
            }
        }

        private void neueSeite() throws IOException {
            PDPage seite = new PDPage(PDRectangle.A4);
            dokument.addPage(seite);
            inhalt = new PDPageContentStream(dokument, seite);
            y = PDRectangle.A4.getHeight() - RAND;
            inhalt.beginText();
            inhalt.setFont(schrift, 15);
            inhalt.newLineAtOffset(RAND, y);
            inhalt.showText("Inhaltsverzeichnis - Steuerjahr " + steuerjahr);
            inhalt.endText();
            y -= ZEILENABSTAND * 2;
        }

        private void schliessen() throws IOException {
            inhalt.close();
        }

        static List<String> umbrechen(String text, PDFont schrift, float groesse, float breite)
                throws IOException {
            return zeilen(text, schrift, groesse, breite).stream().map(TextZeile::sichtbar).toList();
        }

        private record TextZeile(String sichtbar, String original) {
        }

        private static List<TextZeile> zeilen(String text, PDFont schrift, float groesse, float breite)
                throws IOException {
            StringBuilder bereinigt = new StringBuilder();
            for (int codepunkt : text.codePoints().toArray()) {
                if (Character.getType(codepunkt) == Character.FORMAT) {
                    continue;
                }
                if (Character.isISOControl(codepunkt) || codepunkt == 0x2028 || codepunkt == 0x2029) {
                    bereinigt.append(' ');
                } else {
                    bereinigt.appendCodePoint(codepunkt);
                }
            }
            List<TextZeile> result = new ArrayList<>();
            StringBuilder zeile = new StringBuilder();
            StringBuilder original = new StringBuilder();
            for (String wort : bereinigt.toString().split("\\s+")) {
                String sichtbar = darstellen(wort, schrift);
                String kandidat = zeile.isEmpty() ? sichtbar : zeile + " " + sichtbar;
                if (schrift.getStringWidth(kandidat) * groesse / 1000 <= breite) {
                    if (!zeile.isEmpty()) original.append(' ');
                    zeile.setLength(0);
                    zeile.append(kandidat);
                    original.append(wort);
                } else {
                    if (!zeile.isEmpty()) {
                        result.add(new TextZeile(zeile.toString(), original.toString()));
                    }
                    zeile.setLength(0);
                    original.setLength(0);
                    for (String zeichen : grapheme(wort)) {
                        String darstellung = darstellen(zeichen, schrift);
                        if (schrift.getStringWidth(darstellung) * groesse / 1000 > breite) {
                            throw new IOException("PDF-Zeichengruppe breiter als Satzbreite");
                        }
                        if (!zeile.isEmpty()
                                && schrift.getStringWidth(zeile + darstellung) * groesse / 1000 > breite) {
                            result.add(new TextZeile(zeile.toString(), original.toString()));
                            zeile.setLength(0);
                            original.setLength(0);
                        }
                        zeile.append(darstellung);
                        original.append(zeichen);
                    }
                }
            }
            if (!zeile.isEmpty()) {
                result.add(new TextZeile(zeile.toString(), original.toString()));
            }
            return result.isEmpty() ? List.of(new TextZeile("", "")) : result;
        }

        private static String darstellen(String text, PDFont schrift) throws IOException {
            StringBuilder sichtbar = new StringBuilder();
            for (int codepunkt : text.codePoints().toArray()) {
                String zeichen = new String(Character.toChars(codepunkt));
                if (codepunkt == '[' || codepunkt == ']' || codepunkt == '\\') {
                    sichtbar.append('\\');
                }
                try {
                    schrift.encode(zeichen);
                    sichtbar.append(zeichen);
                } catch (IllegalArgumentException e) {
                    sichtbar.append(String.format(Locale.ROOT, "[U+%04X]", codepunkt));
                }
            }
            return sichtbar.toString();
        }

        static List<String> grapheme(String wort) {
            BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
            iterator.setText(wort);
            List<String> result = new ArrayList<>();
            for (int anfang = iterator.first(), ende = iterator.next(); ende != BreakIterator.DONE;
                 anfang = ende, ende = iterator.next()) {
                result.add(wort.substring(anfang, ende));
            }
            return result;
        }
    }
}
