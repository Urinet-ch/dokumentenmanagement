package ch.urinet.archiv.integration.adapter.out.pdf;

import ch.urinet.archiv.integration.application.mail.TextPdfPort;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@link TextPdfPort} mit PDFBox (Spec 02, Aufgabe 6.1): A4, Helvetica 10 pt, Kopfzeilen fett, Zeilen am Rand
 * umbrochen. Für Mails wird Text bei {@link #erzeugen} auf {@value #MAX_ZEICHEN} Zeichen begrenzt und nicht in
 * Helvetica darstellbare Zeichen werden «?». {@link #erzeugenMitZeichenhinweis} verwendet Liberation Sans und gibt
 * nicht darstellbare Zeichen mit Hinweis als Unicode-Codepunkte aus. Bei Mails ist die {@code .eml} massgebend.
 */
@ApplicationScoped
public class PdfBoxTextPdf implements TextPdfPort {

    static final int MAX_ZEICHEN = 200_000;
    private static final float RAND = 50;
    private static final float GROESSE = 10;
    private static final float ZEILE = 13;

    @Override
    public void erzeugen(List<String> kopf, String text, Path ziel) {
        String inhalt = text.length() > MAX_ZEICHEN ? text.substring(0, MAX_ZEICHEN) + "\n[…]" : text;
        erzeugen(kopf, inhalt, ziel, false);
    }

    @Override
    public void erzeugenMitZeichenhinweis(List<String> kopf, String text, Path ziel) {
        erzeugen(kopf, text, ziel, true);
    }

    private void erzeugen(List<String> kopf, String text, Path ziel, boolean kodiert) {
        try (PDDocument dokument = new PDDocument()) {
            PDFont normal = kodiert ? unicodeSchrift(dokument) : new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDFont fett = kodiert ? normal : new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            if (kodiert) {
                kopf = kopf.stream().map(k -> kodieren(fett, k)).toList();
                text = "Hinweis: Nicht darstellbare Zeichen stehen als \\u{HEX}; "
                        + "ein umgekehrter Schrägstrich wird als \\\\ dargestellt.\n\n" + kodieren(normal, text);
            }
            float breite = PDRectangle.A4.getWidth() - 2 * RAND;
            Breiten breitenNormal = new Breiten(normal);
            Breiten breitenFett = new Breiten(fett);
            List<Zeile> zeilen = new ArrayList<>();
            for (String k : kopf) {
                umbrechen(darstellbar(fett, k, kodiert), breitenFett, breite)
                        .forEach(z -> zeilen.add(new Zeile(z, true)));
            }
            if (!kopf.isEmpty()) {
                zeilen.add(new Zeile("", false));
            }
            for (String absatz : text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1)) {
                umbrechen(darstellbar(normal, absatz, kodiert), breitenNormal, breite)
                        .forEach(z -> zeilen.add(new Zeile(z, false)));
            }
            PDPageContentStream seite = null;
            float y = 0;
            try {
                for (Zeile zeile : zeilen) {
                    if (seite == null || y < RAND) {
                        if (seite != null) {
                            seite.endText();
                            seite.close();
                        }
                        PDPage neu = new PDPage(PDRectangle.A4);
                        dokument.addPage(neu);
                        seite = new PDPageContentStream(dokument, neu);
                        seite.beginText();
                        y = PDRectangle.A4.getHeight() - RAND;
                        seite.newLineAtOffset(RAND, y);
                    }
                    seite.setFont(zeile.fett() ? fett : normal, GROESSE);
                    seite.showText(zeile.text());
                    seite.newLineAtOffset(0, -ZEILE);
                    y -= ZEILE;
                }
                if (seite == null) {
                    dokument.addPage(new PDPage(PDRectangle.A4));
                } else {
                    seite.endText();
                }
            } finally {
                if (seite != null) {
                    seite.close();
                }
            }
            dokument.getDocumentInformation().setTitle(
                    kodiert ? (kopf.isEmpty() ? "Text" : kopf.getFirst()) : "E-Mail");
            dokument.save(ziel.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Text-PDF nicht erzeugt", e);
        }
    }

    private static String kodieren(PDFont schrift, String text) {
        StringBuilder aus = new StringBuilder();
        text.codePoints().forEach(c -> {
            if (c == '\n') {
                aus.append('\n');
            } else if (c == '\\') {
                aus.append("\\\\");
            } else if (Character.isISOControl(c)) {
                aus.append("\\u{").append(Integer.toHexString(c).toUpperCase(Locale.ROOT)).append('}');
            } else {
                String zeichen = Character.toString(c);
                try {
                    schrift.encode(zeichen);
                    aus.append(zeichen);
                } catch (IllegalArgumentException e) {
                    aus.append("\\u{").append(Integer.toHexString(c).toUpperCase(Locale.ROOT)).append('}');
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        });
        return aus.toString();
    }

    private static PDFont unicodeSchrift(PDDocument dokument) throws IOException {
        try (InputStream ein = PDDocument.class.getResourceAsStream(
                "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf")) {
            if (ein == null) {
                throw new IllegalStateException("Schrift für das Text-PDF fehlt im PDFBox-Artefakt");
            }
            return PDType0Font.load(dokument, ein, true);
        }
    }

    /** Die strenge Variante lehnt nicht darstellbare Zeichen und Steuerzeichen ab. */
    static String darstellbar(PDFont schrift, String text, boolean streng) {
        StringBuilder aus = new StringBuilder();
        text.codePoints().forEach(c -> {
            if (c == '\t' && !streng) {
                aus.append(' ');
                return;
            }
            if (Character.isISOControl(c)) {
                if (streng) {
                    throw new IllegalArgumentException("Text-PDF enthält nicht darstellbare Zeichen");
                }
                return;
            }
            String zeichen = Character.toString(c);
            try {
                schrift.encode(zeichen);
                aus.append(zeichen);
            } catch (IOException | IllegalArgumentException e) {
                if (streng) {
                    throw new IllegalArgumentException("Text-PDF enthält nicht darstellbare Zeichen", e);
                }
                aus.append('?');
            }
        });
        return aus.toString();
    }

    /**
     * Umbruch an Leerzeichen; ein Wort breiter als die Zeile wird hart getrennt. Die Breite wächst Zeichen für Zeichen
     * mit, darum linear in der Länge des Absatzes, auch bei einem Wort aus 100'000 Zeichen.
     */
    static List<String> umbrechen(String absatz, Breiten breiten, float breite) {
        List<String> zeilen = new ArrayList<>();
        StringBuilder zeile = new StringBuilder();
        float belegt = 0;
        float leer = breiten.von(' ');
        for (String wort : absatz.split(" ", -1)) {
            float weite = breiten.von(wort);
            if (!zeile.isEmpty()) {
                if (belegt + leer + weite <= breite) {
                    zeile.append(' ').append(wort);
                    belegt += leer + weite;
                    continue;
                }
                zeilen.add(zeile.toString());
                zeile.setLength(0);
                belegt = 0;
            }
            if (weite <= breite) {
                zeile.append(wort);
                belegt = weite;
                continue;
            }
            for (int i = 0; i < wort.length(); ) {
                int c = wort.codePointAt(i);
                i += Character.charCount(c);
                float w = breiten.von(c);
                if (!zeile.isEmpty() && belegt + w > breite) {
                    zeilen.add(zeile.toString());
                    zeile.setLength(0);
                    belegt = 0;
                }
                zeile.appendCodePoint(c);
                belegt += w;
            }
        }
        zeilen.add(zeile.toString());
        return zeilen;
    }

    /** Breite je Zeichen einer Schrift in Punkt, zwischengespeichert. */
    static final class Breiten {
        private final PDFont schrift;
        private final Map<Integer, Float> je = new HashMap<>();

        Breiten(PDFont schrift) {
            this.schrift = schrift;
        }

        float von(String text) {
            float summe = 0;
            for (int i = 0; i < text.length(); ) {
                int c = text.codePointAt(i);
                i += Character.charCount(c);
                summe += von(c);
            }
            return summe;
        }

        float von(int zeichen) {
            return je.computeIfAbsent(zeichen, c -> {
                try {
                    return schrift.getStringWidth(Character.toString(c)) / 1000 * GROESSE;
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }

    private record Zeile(String text, boolean fett) {
    }
}
