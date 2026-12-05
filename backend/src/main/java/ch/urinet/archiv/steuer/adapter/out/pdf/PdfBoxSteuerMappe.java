package ch.urinet.archiv.steuer.adapter.out.pdf;

import ch.urinet.archiv.steuer.application.SteuerMappeInhalt;
import ch.urinet.archiv.steuer.application.SteuerMappePdf;
import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.time.LocalDate;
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

    @Override
    public Ergebnis erstellen(int steuerjahr, SteuerMappeInhalt inhalt, Map<UUID, Path> dateien, OutputStream ziel,
                              Path arbeitsverzeichnis) throws IOException {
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
                SteuerMappeGrenzen.seiten(dokumentseiten);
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
        SteuerMappeGrenzen.seiten(gesamtseiten);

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
                writer.zeile("Betrag: " + markierung.waehrung() + " " + markierung.betrag().toPlainString()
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
        return datum == null ? "ohne Datum" : datum.toString();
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
            List<String> zeilen = umbrechen(text, schrift, SCHRIFTGROESSE,
                    PDRectangle.A4.getWidth() - 2 * RAND);
            for (String zeile : zeilen) {
                if (y < RAND) {
                    inhalt.close();
                    neueSeite();
                }
                inhalt.beginText();
                inhalt.setFont(schrift, SCHRIFTGROESSE);
                inhalt.newLineAtOffset(RAND, y);
                inhalt.showText(zeile);
                inhalt.endText();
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
            StringBuilder darstellbar = new StringBuilder();
            for (int codepunkt : text.codePoints().toArray()) {
                if (Character.getType(codepunkt) == Character.FORMAT) {
                    continue;
                }
                if (Character.isISOControl(codepunkt) || codepunkt == 0x2028 || codepunkt == 0x2029) {
                    darstellbar.append(' ');
                } else {
                    String zeichen = new String(Character.toChars(codepunkt));
                    try {
                        schrift.encode(zeichen);
                        darstellbar.append(zeichen);
                    } catch (IllegalArgumentException e) {
                        darstellbar.append(String.format(Locale.ROOT, "[U+%04X]", codepunkt));
                    }
                }
            }
            String bereinigt = darstellbar.toString();
            List<String> result = new ArrayList<>();
            StringBuilder zeile = new StringBuilder();
            for (String wort : bereinigt.split("\\s+")) {
                String kandidat = zeile.isEmpty() ? wort : zeile + " " + wort;
                if (schrift.getStringWidth(kandidat) * groesse / 1000 <= breite) {
                    zeile.setLength(0);
                    zeile.append(kandidat);
                } else {
                    if (!zeile.isEmpty()) {
                        result.add(zeile.toString());
                    }
                    zeile.setLength(0);
                    for (String zeichen : grapheme(wort)) {
                        if (schrift.getStringWidth(zeichen) * groesse / 1000 > breite) {
                            throw new IOException("PDF-Zeichengruppe breiter als Satzbreite");
                        }
                        if (!zeile.isEmpty()
                                && schrift.getStringWidth(zeile + zeichen) * groesse / 1000 > breite) {
                            result.add(zeile.toString());
                            zeile.setLength(0);
                        }
                        zeile.append(zeichen);
                    }
                }
            }
            if (!zeile.isEmpty()) {
                result.add(zeile.toString());
            }
            return result.isEmpty() ? List.of("") : result;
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
