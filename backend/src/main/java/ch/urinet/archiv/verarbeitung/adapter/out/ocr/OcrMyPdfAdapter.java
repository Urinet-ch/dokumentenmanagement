package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.application.OcrPort;
import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrErgebnis;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.OcrQuelle;
import ch.urinet.archiv.verarbeitung.domain.PdfaFehlt;
import ch.urinet.archiv.verarbeitung.domain.Quelltyp;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.jboss.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Adapter des {@link OcrPort} mit OCRmyPDF, Tesseract, img2pdf, libheif und Poppler (design.md «Verarbeitung»; Req
 * 5.1, 5.2, 5.8–5.10). Ein Lauf kopiert die Quellen unter festen Namen ({@code quelle-<n>.<endung>}) in ein eigenes
 * Verzeichnis mit Rechten 700, ruft die Werkzeuge mit fester Argumentliste ohne Shell und löscht das Verzeichnis nach
 * der Verwertung. Kein Name und kein Inhalt aus der Eingabe erscheint in einer Befehlszeile oder im Log.
 */
public class OcrMyPdfAdapter implements OcrPort {

    private static final Logger LOG = Logger.getLogger(OcrMyPdfAdapter.class);

    /** Exit-Codes von OCRmyPDF ({@code ocrmypdf.ExitCode}). */
    static final int OCRMYPDF_EINGABE = 2;
    /** Seite hat schon Text, obwohl {@code pdftotext} keinen fand (z. B. erst ab Seite 51 oder nur Satzzeichen). */
    static final int OCRMYPDF_TEXT_VORHANDEN = 6;
    static final int OCRMYPDF_TEXTERKENNUNG = 7;
    static final int OCRMYPDF_VERSCHLUESSELT = 8;
    static final int OCRMYPDF_PDFA_GESCHEITERT = 10;
    static final int OCRMYPDF_BILDGROESSE = 15;

    private static final Pattern VORSCHAU = Pattern.compile("vorschau-(\\d+)\\.png");
    private static final Pattern HEIF_BILD = Pattern.compile("(?m)^image:\\s*(\\d+)x(\\d+)\\s+\\(id=\\d+\\)");
    private static final Pattern PDF_BILD =
            Pattern.compile("(?m)^\\s*(\\d+)\\s+\\d+\\s+(?:image|mask|smask|stencil)\\s+(\\d+)\\s+(\\d+)\\b[^\\r\\n]*");
    private static final Set<String> BILDSEITEN_OPERATOREN = Set.of("q", "Q", "cm", "re", "W", "W*", "n",
            "ri", "gs", "i", "d", "m", "l", "c", "v", "y", "h");
    private static final Pattern SPEICHER_FEHLER = Pattern.compile(
            "(?i)(cannot allocate memory|can not allocate memory|failed to allocate|memory allocation failed|"
                    + "out of memory|outofmemoryerror|not enough memory|std::bad_alloc|memoryerror|"
                    + "pixd not made|(?:malloc|calloc|realloc)\\s+(?:fail(?:ed|ure)?|error))");
    private static final Pattern VERSCHLUESSELT = Pattern.compile("(?im)^Encrypted:[ \\t]*yes[ \\t]*$");
    private static final Pattern PDFINFO_PASSWORT_FEHLER =
            Pattern.compile("(?im)^Command Line Error:[ \\t]*(?:Incorrect password|Password required)[ \\t]*$");
    /**
     * Seitenbilder ohne die teure PNG-Kompression (A4 mit 300 dpi: rund 0.15 s statt 6.5 s CPU je Seite; Nachtrag PR
     * #93): graue Seiten (QR) als TIFF mit LZW, farbige Seiten (Bildweg) als unkomprimiertes PPM ({@code pdftoppm} ohne
     * Format, Review PR #93), beide verlustfrei mit denselben Pixeln wie das PNG des Golden-Laufs. Ein farbiges TIFF
     * liest ImageIO nicht als {@code TYPE_3BYTE_BGR}, und das Skalieren in {@code AwtSeitenbild} bräuchte dann ein
     * volles Int-Raster (OOM mit {@code -Xmx112m}); das PPM liest {@code PpmLeser} direkt in diesen Typ.
     */
    private static final Pattern SEITE = Pattern.compile("seite-(\\d+)\\.(?:tif|ppm)");
    /** Auflösung des Golden-Laufs ({@code pdftoppm -r 300}). */
    static final int RENDER_DPI = 300;
    /** Eigene kurze Grenze: Ein grosses Formular darf die Frist der ganzen Verarbeitung nicht aufbrauchen (Req 5.11). */
    private static final Duration FORMULAR_ZEITGRENZE = Duration.ofSeconds(20);
    private static final int VORSCHAU_DPI = 72;
    static final int MIN_DPI = 10;
    private static final long MAX_SEITENINHALT_BYTES = 16L * 1024 * 1024;
    private static final long MAX_INHALT_BYTES = 64L * 1024 * 1024;
    private static final int INHALT_PRUEFINTERVALL = 1024;

    private final OcrEinstellungen einstellungen;
    private final Werkzeugstarter starter;
    private final Clock uhr;

    public OcrMyPdfAdapter(OcrEinstellungen einstellungen) {
        this(einstellungen, Clock.systemUTC());
    }

    OcrMyPdfAdapter(OcrEinstellungen einstellungen, Clock uhr) {
        this(einstellungen, new Werkzeugstarter(einstellungen, uhr), uhr);
    }

    OcrMyPdfAdapter(OcrEinstellungen einstellungen, Werkzeugstarter starter, Clock uhr) {
        this.einstellungen = einstellungen;
        this.starter = starter;
        this.uhr = uhr;
    }

    @Override
    public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
        Instant beginn = uhr.instant();
        Path lauf = laufverzeichnisAnlegen();
        try {
            OcrErgebnis ergebnis = new Lauf(lauf, beginn, einstellungen.zeitgrenze()).ausfuehren(eingabe);
            pruefeUnterbrechung();
            return verwertung.verwerten(ergebnis);
        } catch (IOException e) {
            throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Ein- oder Ausgabe der Verarbeitung "
                    + "gescheitert", e);
        } finally {
            loeschen(lauf);
        }
    }

    String formularwerteErgaenzen(Path eingang, String volltext, Path verzeichnis, Instant frist) {
        Instant ende = uhr.instant().plus(FORMULAR_ZEITGRENZE);
        Instant formularFrist = ende.isBefore(frist) ? ende : frist;
        try {
            return FormularSeitentext.ergaenzen(volltext,
                    PdfFormularwerte.lesen(eingang, verzeichnis, formularFrist, uhr), formularFrist, uhr);
        } catch (FormulartextGrenzeException e) {
            LOG.warn("Formulartext überschreitet die Speichergrenze; der bisherige Volltext bleibt erhalten");
            return volltext;
        } catch (IOException | RuntimeException | StackOverflowError e) {
            // StackOverflowError: sehr tief verschachtelte Felder; ein Formular verhindert die Verarbeitung nie
            LOG.warn("Formularwerte konnten nicht gelesen werden; der bisherige Volltext bleibt erhalten");
            return volltext;
        }
    }

    @Override
    public String layoutText(Path pdf, Duration zeitgrenze) throws InterruptedException {
        Instant beginn = uhr.instant();
        Path lauf = laufverzeichnisAnlegen();
        try {
            return new Lauf(lauf, beginn, zeitgrenze).layoutText(pdf);
        } catch (IOException e) {
            throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Ein- oder Ausgabe beim Lesen des Texts "
                    + "gescheitert", e);
        } finally {
            loeschen(lauf);
        }
    }

    @Override
    public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung) throws InterruptedException {
        Instant beginn = uhr.instant();
        Path lauf = laufverzeichnisAnlegen();
        try {
            List<Path> seiten = new Lauf(lauf, beginn, render.zeitgrenze()).seitenbilder(pdf, render);
            pruefeUnterbrechung();
            return verwertung.verwerten(seiten);
        } catch (IOException e) {
            throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Ein- oder Ausgabe beim Rendern "
                    + "gescheitert", e);
        } finally {
            loeschen(lauf);
        }
    }

    /**
     * Auflösung einer Seite: 300 dpi wie im Golden-Lauf, solange die Seite dann höchstens {@code pixelMax} Pixel hat
     * (A4 mit 300 dpi bleibt so unverändert), sonst die grösste ganze Zahl dpi darunter. Leer, wenn das Format nicht
     * lesbar ist oder auch {@value #MIN_DPI} dpi die Grenze sprengen. Je eine Zeile und Spalte Spielraum (Review PR
     * #120): {@code pdfinfo} rundet das Format, {@code pdftoppm} rechnet mit dem genauen und liefert dann eine Zeile
     * oder Spalte mehr.
     */
    static OptionalInt dpi(double breitePt, double hoehePt, long pixelMax) {
        return dpi(breitePt, hoehePt, pixelMax, RENDER_DPI);
    }

    private static OptionalInt dpi(double breitePt, double hoehePt, long pixelMax, int maxDpi) {
        if (!(breitePt > 0 && hoehePt > 0) || Double.isInfinite(breitePt) || Double.isInfinite(hoehePt)) {
            return OptionalInt.empty();
        }
        for (int dpi = maxDpi; dpi >= MIN_DPI; dpi = Math.min(dpi - 1,
                (int) Math.floor(72 * Math.sqrt(pixelMax / (breitePt * hoehePt))))) {
            if ((Math.ceil(breitePt * dpi / 72) + 1) * (Math.ceil(hoehePt * dpi / 72) + 1) <= pixelMax) {
                return OptionalInt.of(dpi);
            }
        }
        return OptionalInt.empty();
    }

    /**
     * Seitenzahl und Format je Seite aus der Ausgabe von {@code pdfinfo -box -f … -l …}: je Richtung das grössere aus
     * «Page size» (CropBox) und MediaBox, denn {@code pdftoppm} ohne {@code -cropbox} rendert die MediaBox (Review PR
     * #120; {@code -cropbox} würde die Pixel des Gates ändern). Eine Seite ohne lesbare MediaBox fehlt (wird nicht
     * gerendert).
     */
    record Seiteninfo(int seiten, Map<Integer, double[]> formate) {

        private static final Pattern SEITEN = Pattern.compile("(?m)^Pages:\\s+(\\d+)\\s*$");
        private static final Pattern FORMAT = Pattern.compile(
                "(?m)^Page\\s+(\\d+)\\s+size:\\s+([0-9.]+)\\s+x\\s+([0-9.]+)\\s+pts");
        private static final Pattern MEDIABOX = Pattern.compile(
                "(?m)^Page\\s+(\\d+)\\s+MediaBox:\\s+(-?[0-9.]+)\\s+(-?[0-9.]+)\\s+(-?[0-9.]+)\\s+(-?[0-9.]+)\\s*$");

        static Seiteninfo lesen(String ausgabe) {
            Matcher m = SEITEN.matcher(ausgabe);
            int seiten = 0;
            if (m.find()) {
                try {
                    seiten = Integer.parseInt(m.group(1));
                } catch (NumberFormatException e) {
                    // Ungültige Seitenzahl: wird vom Aufrufer als Werkzeugfehler abgelehnt.
                }
            }
            Map<Integer, double[]> formate = new HashMap<>();
            Matcher f = FORMAT.matcher(ausgabe);
            while (f.find()) {
                try {
                    groesser(formate, Integer.parseInt(f.group(1)), Double.parseDouble(f.group(2)),
                            Double.parseDouble(f.group(3)));
                } catch (NumberFormatException e) {
                    // Format nicht lesbar: Seite fehlt
                }
            }
            Set<Integer> mitMediaBox = new HashSet<>();
            Matcher b = MEDIABOX.matcher(ausgabe);
            while (b.find()) {
                try {
                    int seite = Integer.parseInt(b.group(1));
                    double breite = Math.abs(Double.parseDouble(b.group(4)) - Double.parseDouble(b.group(2)));
                    double hoehe = Math.abs(Double.parseDouble(b.group(5)) - Double.parseDouble(b.group(3)));
                    groesser(formate, seite, breite, hoehe);
                    mitMediaBox.add(seite);
                } catch (NumberFormatException e) {
                    // MediaBox nicht lesbar: Seite fehlt
                }
            }
            formate.keySet().retainAll(mitMediaBox);
            return new Seiteninfo(seiten, formate);
        }

        private static void groesser(Map<Integer, double[]> formate, int seite, double breite, double hoehe) {
            formate.merge(seite, new double[]{breite, hoehe},
                    (a, n) -> new double[]{Math.max(a[0], n[0]), Math.max(a[1], n[1])});
        }
    }

    private Path laufverzeichnisAnlegen() {
        try {
            Files.createDirectories(einstellungen.arbeitsverzeichnis());
            return Files.createTempDirectory(einstellungen.arbeitsverzeichnis(), "lauf-",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } catch (IOException e) {
            throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Arbeitsverzeichnis nicht anlegbar", e);
        }
    }

    /** Ein Lauf in einem Verzeichnis; alle Pfade absolut, alle Namen fest. */
    private final class Lauf {

        private final Path verzeichnis;
        private final Instant beginn;
        private Instant frist;

        Lauf(Path verzeichnis, Instant beginn, Duration zeitgrenze) {
            this.verzeichnis = verzeichnis;
            this.beginn = beginn;
            this.frist = beginn.plus(zeitgrenze);
        }

        OcrErgebnis ausfuehren(OcrEingabe eingabe) throws IOException, InterruptedException {
            if (eingabe.quellen().size() > einstellungen.maxSeiten()) {
                throw seitenGrenze();
            }
            List<Path> quellen = kopieren(eingabe.quellen());
            Path eingang = eingabe.istPdf() ? quellen.getFirst() : bilderZuPdf(eingabe.quellen(), quellen);
            Optional<PdfaFehlt.Grund> pruefungsgrund =
                    pruefeSeiten(eingang, eingabe.istPdf() ? RENDER_DPI : VORSCHAU_DPI, eingabe.istPdf(), true);
            if (pruefungsgrund.isPresent()) {
                return ohnePdfa(pruefungsgrund.orElseThrow());
            }
            boolean textebene = eingabe.istPdf() && hatTextebene(eingang);
            Path pdfa = datei("pdfa.pdf");
            Werkzeugstarter.Lauf ocr = ocrmypdf(eingang, pdfa, textebene, false);
            boolean signaturUngueltig = false;
            if (ocr.exitCode() == OCRMYPDF_EINGABE && signiert(ocr)) {
                Files.deleteIfExists(pdfa);
                ocr = ocrmypdf(eingang, pdfa, textebene, true);
                signaturUngueltig = true;
            }
            if (ocr.exitCode() == OCRMYPDF_TEXT_VORHANDEN && !textebene) {
                Files.deleteIfExists(pdfa);
                textebene = true;
                ocr = ocrmypdf(eingang, pdfa, true, signaturUngueltig);
            }
            Optional<PdfaFehlt> fehlt = pdfaFehlt(ocr);
            Path fassung = fehlt.isEmpty() ? pdfa : eingang;
            String volltext = text(fassung, fehlt.isEmpty());
            if (eingabe.istPdf()) {
                volltext = formularwerteErgaenzen(eingang, volltext, verzeichnis, frist);
            }
            List<Path> vorschau = vorschau(fassung, fehlt.isEmpty());
            return new OcrErgebnis(fehlt.isEmpty() ? Optional.of(pdfa) : Optional.empty(), fehlt, volltext, vorschau,
                    !textebene && fehlt.isEmpty(), signaturUngueltig && fehlt.isEmpty());
        }

        private List<Path> kopieren(List<OcrQuelle> quellen) throws IOException {
            List<Path> kopien = new ArrayList<>();
            for (int i = 0; i < quellen.size(); i++) {
                OcrQuelle quelle = quellen.get(i);
                Path ziel = datei("quelle-" + (i + 1) + "." + quelle.typ().endung());
                try (InputStream ein = quelle.inhalt().oeffnen()) {
                    Files.copy(ein, ziel);
                }
                kopien.add(ziel);
            }
            return kopien;
        }

        /** HEIC → JPEG ({@code heif-convert}), danach alle Bilder in Reihenfolge → ein PDF ({@code img2pdf}). */
        private Path bilderZuPdf(List<OcrQuelle> quellen, List<Path> kopien) throws IOException, InterruptedException {
            List<String> argumente = new ArrayList<>(List.of("-o", datei("bilder.pdf").toString()));
            for (int i = 0; i < kopien.size(); i++) {
                if (quellen.get(i).typ() == Quelltyp.HEIC) {
                    pruefeHeif(kopien.get(i));
                    Path jpeg = datei("heic-" + (i + 1) + ".jpg");
                    erfolgreich(Befehl.von("heif-convert", "--quiet", "-q", "92", kopien.get(i).toString(),
                            jpeg.toString()));
                    List<String> bilder = heicBilder(jpeg, i + 1);
                    for (String bild : bilder) {
                        pruefeBildkopf(Path.of(bild));
                    }
                    argumente.addAll(bilder);
                } else {
                    pruefeBildkopf(kopien.get(i));
                    argumente.add(kopien.get(i).toString());
                }
            }
            erfolgreich(new Befehl("img2pdf", argumente));
            return datei("bilder.pdf");
        }

        private void pruefeBildkopf(Path bild) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pruefe-bild", bild.toString(),
                    Long.toString(einstellungen.maxPixel()), Integer.toString(einstellungen.maxSeiten())),
                    verzeichnis, frist);
            if (lauf.exitCode() == 42) {
                throw pixelGrenze("Bild überschreitet die Pixelgrenze");
            }
            if (lauf.exitCode() == 43) {
                throw seitenGrenze();
            }
            if (!lauf.erfolgreich() || lauf.ausgabeAbgeschnitten()) {
                throw werkzeugFehler("Bildkopf", lauf);
            }
        }

        private void pruefeHeif(Path heic) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("heif-info", heic.toString()), verzeichnis,
                    frist);
            if (!lauf.erfolgreich()) {
                throw werkzeugFehler("heif-info", lauf);
            }
            if (lauf.ausgabeAbgeschnitten()) {
                throw werkzeugFehler("heif-info", lauf);
            }
            Matcher bild = HEIF_BILD.matcher(lauf.ausgabe());
            int anzahl = 0;
            while (bild.find()) {
                anzahl++;
                long pixel;
                try {
                    pixel = (long) Integer.parseInt(bild.group(1)) * Integer.parseInt(bild.group(2));
                } catch (NumberFormatException e) {
                    throw werkzeugFehler("heif-info", lauf);
                }
                if (pixel > einstellungen.maxPixel()) {
                    throw pixelGrenze("Bild überschreitet die Pixelgrenze");
                }
                if (anzahl > einstellungen.maxSeiten()) {
                    throw seitenGrenze();
                }
            }
            if (anzahl == 0) {
                throw werkzeugFehler("heif-info", lauf);
            }
        }

        private Optional<PdfaFehlt.Grund> pruefeSeiten(Path pdf, int mindestDpi) throws InterruptedException {
            return pruefeSeiten(pdf, mindestDpi, false, false);
        }

        private Optional<PdfaFehlt.Grund> pruefeSeiten(Path pdf, int mindestDpi, boolean bildDpiBeruecksichtigen,
                boolean bilderPruefen) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdfinfo", pdf.toString()), verzeichnis, frist);
            if (!lauf.erfolgreich()) {
                if (VERSCHLUESSELT.matcher(lauf.ausgabe()).find()
                        || PDFINFO_PASSWORT_FEHLER.matcher(lauf.ausgabe()).find()) {
                    return Optional.of(PdfaFehlt.Grund.VERSCHLUESSELT);
                }
                throw werkzeugFehler("pdfinfo", lauf);
            }
            if (lauf.ausgabeAbgeschnitten()) {
                return Optional.of(PdfaFehlt.Grund.PRUEFUNG);
            }
            int anzahl = Seiteninfo.lesen(lauf.ausgabe()).seiten();
            if (anzahl < 1) {
                throw werkzeugFehler("pdfinfo", lauf);
            }
            if (anzahl > einstellungen.maxSeiten()) {
                throw seitenGrenze();
            }
            Instant seitenfrist = beginn.plus(einstellungen.zeitgrenzeFuerSeiten(anzahl));
            if (seitenfrist.isBefore(frist)) {
                frist = seitenfrist;
            }
            if (mindestDpi == 0) {
                return Optional.empty();
            }
            Seiteninfo info = seiteninfo(pdf, 1, anzahl);
            Map<Integer, Integer> bildDpi = bilderPruefen ? pruefeBilder(pdf) : Map.of();
            Set<Integer> bildseiten = bildDpiBeruecksichtigen && !bildDpi.isEmpty()
                    ? reineBildseiten(pdf, anzahl) : Set.of();
            for (int nummer = 1; nummer <= anzahl; nummer++) {
                double[] format = info.formate().get(nummer);
                int seitenDpi = bildseiten.contains(nummer)
                        ? Math.min(mindestDpi, bildDpi.getOrDefault(nummer, mindestDpi)) : mindestDpi;
                OptionalInt dpi = format == null ? OptionalInt.empty()
                        : dpi(format[0], format[1], einstellungen.maxPixel(), Math.max(MIN_DPI, seitenDpi));
                if (dpi.isEmpty() || dpi.getAsInt() < seitenDpi) {
                    throw pixelGrenze("PDF-Seite überschreitet die Pixelgrenze");
                }
            }
            return Optional.empty();
        }

        private Set<Integer> reineBildseiten(Path pdf, int anzahl) {
            Set<Integer> seiten = new HashSet<>();
            var cache = MemoryUsageSetting.setupTempFileOnly(512L * 1024 * 1024).setTempDir(verzeichnis.toFile());
            if (!pruefungAktiv(frist, uhr)) {
                return seiten;
            }
            try (PDDocument dokument = Loader.loadPDF(pdf.toFile(), cache.streamCache)) {
                if (!pruefungAktiv(frist, uhr) || dokument.getNumberOfPages() != anzahl) {
                    return Set.of();
                }
                return OcrMyPdfAdapter.reineBildseiten(dokument, frist, uhr);
            } catch (IOException | RuntimeException e) {
                LOG.warn("PDF-Inhaltsprüfung fehlgeschlagen; bisherige Seitenprüfung bleibt aktiv");
                return Set.of();
            }
        }

        private Map<Integer, Integer> pruefeBilder(Path pdf) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdfimages", "-list", pdf.toString()),
                    verzeichnis, frist);
            if (!lauf.erfolgreich() || lauf.ausgabeAbgeschnitten()) {
                throw werkzeugFehler("pdfimages", lauf);
            }
            Matcher bild = PDF_BILD.matcher(lauf.ausgabe());
            Map<Integer, Integer> bildDpi = new HashMap<>();
            while (bild.find()) {
                long pixel;
                int seite;
                int aufloesung;
                try {
                    pixel = Math.multiplyExact(Long.parseLong(bild.group(2)), Long.parseLong(bild.group(3)));
                    seite = Integer.parseInt(bild.group(1));
                    String[] spalten = bild.group().trim().split("\\s+");
                    if (spalten.length < 14 || seite < 1) {
                        throw new NumberFormatException("Unvollständige Bildauflösung");
                    }
                    aufloesung = Math.max(ppi(spalten[12]), ppi(spalten[13]));
                } catch (NumberFormatException | ArithmeticException e) {
                    throw werkzeugFehler("pdfimages", lauf);
                }
                if (pixel > einstellungen.maxPixel()) {
                    throw pixelGrenze("Bild überschreitet die Pixelgrenze");
                }
                bildDpi.merge(seite, aufloesung, Math::max);
            }
            return bildDpi;
        }

        private int ppi(String wert) {
            if (wert.equals("-")) {
                return RENDER_DPI;
            }
            double ppi = Double.parseDouble(wert);
            if (!Double.isFinite(ppi)) {
                throw new NumberFormatException("Ungültige Bildauflösung");
            }
            return ppi > 0 ? Math.max(MIN_DPI, (int) Math.ceil(ppi)) : RENDER_DPI;
        }

        /**
         * {@code heif-convert} schreibt bei mehreren Bildern in einer Datei {@code heic-<n>-1.jpg}, {@code -2} usw.;
         * Zusatzbilder (Tiefe, Alpha) nur mit {@code --with-aux}, darum nicht.
         */
        private List<String> heicBilder(Path jpeg, int nummer) throws IOException {
            if (Files.exists(jpeg, LinkOption.NOFOLLOW_LINKS)) {
                return List.of(datei(jpeg.getFileName().toString()).toString());
            }
            Pattern muster = Pattern.compile("heic-" + nummer + "-(\\d+)\\.jpg");
            List<String> bilder = nummeriert(muster);
            if (bilder.isEmpty()) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, "heif-convert lieferte kein Bild");
            }
            return bilder;
        }

        /** Textebene vorhanden, wenn {@code pdftotext} Buchstaben oder Ziffern liefert (Req 5.2). */
        private boolean hatTextebene(Path pdf) throws IOException, InterruptedException {
            Path text = datei("textebene.txt");
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdftotext", "-q", "-enc", "UTF-8", "-l", "50",
                    pdf.toString(), text.toString()), verzeichnis, frist);
            if (!lauf.erfolgreich() || !Files.exists(text, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            boolean vorhanden = lese(text).codePoints()
                    .anyMatch(Character::isLetterOrDigit);
            Files.delete(text);
            return vorhanden;
        }

        private Werkzeugstarter.Lauf ocrmypdf(Path eingang, Path ausgang, boolean textebene, boolean signaturFreigeben)
                throws InterruptedException {
            List<String> argumente = new ArrayList<>(List.of("--output-type", "pdfa-2", "--rotate-pages", "--deskew",
                    "--max-image-mpixels", BigDecimal.valueOf(einstellungen.maxPixel()).movePointLeft(6)
                            .stripTrailingZeros().toPlainString(),
                    "-l", "deu+eng", "--jobs", Integer.toString(einstellungen.jobs()), "--oversample",
                    Integer.toString(MIN_DPI)));
            if (textebene) {
                argumente.add("--skip-text");
            }
            if (signaturFreigeben) {
                argumente.add("--invalidate-digital-signatures");
            }
            argumente.add(eingang.toString());
            argumente.add(ausgang.toString());
            return starter.ausfuehren(new Befehl("ocrmypdf", argumente), verzeichnis, frist);
        }

        private boolean signiert(Werkzeugstarter.Lauf lauf) {
            return lauf.ausgabe().toLowerCase(Locale.ROOT).contains("digital signature");
        }

        /** Req 5.9: verschlüsselt oder keine gültige PDF/A → {@code pdfa_fehlt}. */
        private Optional<PdfaFehlt> pdfaFehlt(Werkzeugstarter.Lauf lauf) throws IOException {
            return switch (lauf.exitCode()) {
                case 0 -> {
                    if (!Files.isRegularFile(datei("pdfa.pdf"), LinkOption.NOFOLLOW_LINKS)) {
                        throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, "ocrmypdf lieferte keine Datei");
                    }
                    yield Optional.empty();
                }
                case OCRMYPDF_VERSCHLUESSELT -> Optional.of(new PdfaFehlt(PdfaFehlt.Grund.KONVERTIERUNG));
                case OCRMYPDF_PDFA_GESCHEITERT -> {
                    Files.deleteIfExists(datei("pdfa.pdf"));
                    yield Optional.of(new PdfaFehlt(PdfaFehlt.Grund.KONVERTIERUNG));
                }
                default -> throw werkzeugFehler("ocrmypdf", lauf);
            };
        }

        /** Volltext mit {@code \f} als Seitentrenner; ohne PDF/A nur soweit lesbar (Req 5.9). */
        private String text(Path pdf, boolean pflicht) throws IOException, InterruptedException {
            Path text = datei("volltext.txt");
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdftotext", "-q", "-layout", "-enc", "UTF-8",
                    pdf.toString(), text.toString()), verzeichnis, frist);
            if (!lauf.erfolgreich() || !Files.exists(text, LinkOption.NOFOLLOW_LINKS)) {
                if (pflicht) {
                    throw werkzeugFehler("pdftotext", lauf);
                }
                return "";
            }
            return lese(text);
        }

        /** PNG je Seite mit 72 dpi; ohne PDF/A nur soweit lesbar (Req 5.9). */
        private List<Path> vorschau(Path pdf, boolean pflicht) throws IOException, InterruptedException {
            Optional<PdfaFehlt.Grund> pruefungsgrund = pruefeSeiten(pdf, VORSCHAU_DPI);
            if (pruefungsgrund.isPresent()) {
                if (pflicht) {
                    throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG,
                            "PDF-Seiten konnten nicht geprüft werden");
                }
                return List.of();
            }
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdftoppm", "-q", "-r", "72", "-png",
                    pdf.toString(), datei("vorschau").toString()), verzeichnis, frist);
            if (!lauf.erfolgreich()) {
                if (pflicht) {
                    throw werkzeugFehler("pdftoppm", lauf);
                }
                return List.of();
            }
            return nummeriert(VORSCHAU).stream().map(Path::of).toList();
        }

        /** Wie im Golden-Lauf ({@code Ocr}): {@code pdftotext -layout -enc UTF-8}; das PDF zuerst ins Laufverzeichnis. */
        String layoutText(Path pdf) throws IOException, InterruptedException {
            Path kopie = datei("modell.pdf");
            Files.copy(pdf, kopie);
            if (pruefeSeiten(kopie, 0).isPresent()) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG,
                        "PDF-Seiten konnten nicht geprüft werden");
            }
            Path text = datei("layout.txt");
            erfolgreich(Befehl.von("pdftotext", "-q", "-layout", "-enc", "UTF-8", kopie.toString(), text.toString()));
            if (!Files.isRegularFile(text, LinkOption.NOFOLLOW_LINKS)) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, "pdftotext lieferte keine Datei");
            }
            return lese(text);
        }

        /**
         * Seiten Seite für Seite mit der Auflösung aus {@link #dpi} (Format aus {@link Seiteninfo}), farbig als PPM
         * (Pixel wie {@code pdftoppm -r 300 -png} im Golden-Lauf) oder mit {@code -gray} als TIFF mit LZW (siehe
         * {@link #SEITE}); das PDF wird zuerst ins Laufverzeichnis kopiert.
         */
        List<Path> seitenbilder(Path pdf, Render render) throws IOException, InterruptedException {
            Path kopie = datei("seiten.pdf");
            Files.copy(pdf, kopie);
            int maxSeiten = Math.min(render.maxSeiten(), einstellungen.maxSeiten());
            long pixelMax = Math.min(render.pixelMax(), einstellungen.maxPixel());
            Seiteninfo info = seiteninfo(kopie, 1, maxSeiten);
            List<Integer> nummern = new ArrayList<>();
            for (int i = 1; i <= Math.min(info.seiten(), maxSeiten); i++) {
                nummern.add(i);
            }
            Map<Integer, double[]> formate = new HashMap<>(info.formate());
            if (info.seiten() > maxSeiten) {
                nummern.add(info.seiten());
                formate.putAll(seiteninfo(kopie, info.seiten(), info.seiten()).formate());
            }
            for (int nummer : nummern) {
                double[] format = formate.get(nummer);
                OptionalInt dpi = format == null ? OptionalInt.empty() : dpi(format[0], format[1], pixelMax);
                if (dpi.isEmpty()) {
                    LOG.infof("Seite %d nicht gerendert: Format ausserhalb der Grenze", nummer);
                    continue;
                }
                List<String> argumente = new ArrayList<>(List.of("-q", "-r", Integer.toString(dpi.getAsInt()),
                        "-f", Integer.toString(nummer), "-l", Integer.toString(nummer)));
                if (!render.farbig()) {
                    argumente.addAll(List.of("-gray", "-tiff", "-tiffcompression", "lzw"));
                }
                argumente.addAll(List.of(kopie.toString(), datei("seite").toString()));
                erfolgreich(new Befehl("pdftoppm", argumente));
            }
            return nummeriert(SEITE).stream().map(Path::of).toList();
        }

        private Seiteninfo seiteninfo(Path pdf, int von, int bis) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(Befehl.von("pdfinfo", "-box", "-f", Integer.toString(von),
                    "-l", Integer.toString(bis), pdf.toString()), verzeichnis, frist);
            if (!lauf.erfolgreich() || lauf.ausgabeAbgeschnitten()) {
                throw werkzeugFehler("pdfinfo", lauf);
            }
            return Seiteninfo.lesen(lauf.ausgabe());
        }

        /** Dateien im Laufverzeichnis nach der Nummer der ersten Gruppe sortiert (pdftoppm füllt mit Nullen auf). */
        private List<String> nummeriert(Pattern muster) throws IOException {
            try (Stream<Path> dateien = Files.list(verzeichnis)) {
                return dateien.map(p -> muster.matcher(p.getFileName().toString()))
                        .filter(Matcher::matches)
                        .sorted(Comparator.comparingInt(m -> Integer.parseInt(m.group(1))))
                        .map(m -> datei(m.group()).toString())
                        .toList();
            }
        }

        private void erfolgreich(Befehl befehl) throws InterruptedException {
            Werkzeugstarter.Lauf lauf = starter.ausfuehren(befehl, verzeichnis, frist);
            if (!lauf.erfolgreich()) {
                throw werkzeugFehler(befehl.programm(), lauf);
            }
        }

        private Path datei(String name) {
            Path pfad = verzeichnis.resolve(name).normalize();
            try {
                Path wurzel = einstellungen.arbeitsverzeichnis().toRealPath();
                Path auftrag = verzeichnis.toRealPath();
                if (Files.isSymbolicLink(verzeichnis) || !wurzel.equals(auftrag.getParent())
                        || !pfad.getParent().toRealPath().equals(auftrag) || Files.isSymbolicLink(pfad)
                        || (Files.exists(pfad, LinkOption.NOFOLLOW_LINKS)
                                && !Files.isRegularFile(pfad, LinkOption.NOFOLLOW_LINKS))) {
                    throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG,
                            "Werkzeugdatei liegt ausserhalb des Auftragsverzeichnisses");
                }
            } catch (IOException e) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE,
                        "Werkzeugdatei kann nicht geprüft werden", e);
            }
            return pfad;
        }

        private String lese(Path pfad) throws IOException {
            Path sicher = datei(pfad.getFileName().toString());
            try (var eingabe = Channels.newInputStream(Files.newByteChannel(sicher,
                    Set.of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)))) {
                return new String(eingabe.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
    }

    static Set<Integer> reineBildseiten(PDDocument dokument, Instant frist, Clock uhr) throws IOException {
        Set<Integer> seiten = new HashSet<>();
        long gelesenGesamt = 0;
        for (int nummer = 1; nummer <= dokument.getNumberOfPages(); nummer++) {
            if (!pruefungAktiv(frist, uhr)) {
                continue;
            }
            long verbleibend = MAX_INHALT_BYTES - gelesenGesamt;
            if (verbleibend <= 0) {
                continue;
            }
            Seiteninhalt inhalt = leseSeiteninhalt(dokument.getPage(nummer - 1),
                    Math.min(MAX_SEITENINHALT_BYTES, verbleibend), frist, uhr);
            gelesenGesamt += inhalt.gelesen();
            if (inhalt.vollstaendig()
                    && istReineBildseite(dokument.getPage(nummer - 1), inhalt.bytes(), frist, uhr)) {
                seiten.add(nummer);
            }
        }
        return seiten;
    }

    private static Seiteninhalt leseSeiteninhalt(PDPage seite, long grenze, Instant prueffrist, Clock uhr) {
        long gelesen = 0;
        ByteArrayOutputStream inhalt = new ByteArrayOutputStream();
        try (InputStream strom = seite.getContents()) {
            byte[] puffer = new byte[8192];
            while (true) {
                if (!pruefungAktiv(prueffrist, uhr)) {
                    return new Seiteninhalt(null, gelesen, false);
                }
                int anfrage = (int) Math.min(puffer.length, grenze - gelesen + 1);
                int anzahl = strom.read(puffer, 0, anfrage);
                if (anzahl < 0) {
                    return new Seiteninhalt(inhalt.toByteArray(), gelesen, true);
                }
                gelesen += anzahl;
                if (gelesen > grenze) {
                    return new Seiteninhalt(null, gelesen, false);
                }
                inhalt.write(puffer, 0, anzahl);
            }
        } catch (IOException | RuntimeException e) {
            return new Seiteninhalt(null, gelesen, false);
        }
    }

    static boolean istReineBildseite(PDPage seite, byte[] inhalt, Instant frist, Clock uhr) throws IOException {
        if (!pruefungAktiv(frist, uhr)) {
            return false;
        }
        for (var annotation : seite.getAnnotations()) {
            if (!pruefungAktiv(frist, uhr) || annotation.getCOSObject().containsKey(COSName.AP)) {
                return false;
            }
        }
        PDFStreamParser parser = new PDFStreamParser(inhalt);
        Object letzterOperand = null;
        int operanden = 0;
        int tokenzahl = 0;
        boolean bild = false;
        Object token;
        while ((token = parser.parseNextToken()) != null) {
            if (++tokenzahl > 100_000
                    || tokenzahl % INHALT_PRUEFINTERVALL == 0 && !pruefungAktiv(frist, uhr)) {
                return false;
            }
            if (token instanceof Operator operator) {
                String name = operator.getName();
                if (name.equals("Do")) {
                    if (operanden != 1 || !(letzterOperand instanceof COSName bildname)
                            || seite.getResources() == null
                            || !(seite.getResources().getXObject(bildname) instanceof PDImageXObject)) {
                        return false;
                    }
                    bild = true;
                } else if (!BILDSEITEN_OPERATOREN.contains(name)) {
                    return false;
                }
                letzterOperand = null;
                operanden = 0;
            } else {
                letzterOperand = token;
                operanden++;
            }
        }
        return bild && operanden == 0 && pruefungAktiv(frist, uhr);
    }

    private static boolean pruefungAktiv(Instant frist, Clock uhr) {
        return !Thread.currentThread().isInterrupted() && uhr.instant().isBefore(frist);
    }

    private record Seiteninhalt(byte[] bytes, long gelesen, boolean vollstaendig) {
    }

    static OcrFehlgeschlagen werkzeugFehler(String programm, Werkzeugstarter.Lauf lauf) {
        LOG.warnf("Werkzeug %s endet mit Exit-Code %d (Kategorie %s)", programm, lauf.exitCode(),
                Werkzeugstarter.fehlerkategorie(lauf.ausgabe()));
        if (programm.equals("ocrmypdf") && lauf.exitCode() == OCRMYPDF_BILDGROESSE
                && lauf.ausgabe().contains("DecompressionBombError")) {
            return pixelGrenze("Bild überschreitet die Pixelgrenze");
        }
        if (lauf.exitCode() == -9 || lauf.exitCode() == 137 || SPEICHER_FEHLER.matcher(lauf.ausgabe()).find()) {
            return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE,
                    programm + " wurde wegen einer Ressourcengrenze beendet");
        }
        if (programm.equals("ocrmypdf") && lauf.exitCode() == OCRMYPDF_TEXTERKENNUNG) {
            return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.TEXTERKENNUNG,
                    "ocrmypdf: Texterkennung fehlgeschlagen");
        }
        return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, programm + " endete mit Exit-Code "
                + lauf.exitCode());
    }

    private static OcrFehlgeschlagen seitenGrenze() {
        LOG.warn("OCR-Seitengrenze überschritten");
        return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.SEITEN_GRENZE,
                "Eingabe überschreitet die Seitengrenze");
    }

    private static OcrFehlgeschlagen pixelGrenze(String meldung) {
        LOG.warnf("OCR-Pixelgrenze: %s", meldung);
        return new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.PIXEL_GRENZE, meldung);
    }

    private static OcrErgebnis ohnePdfa(PdfaFehlt.Grund grund) {
        return new OcrErgebnis(Optional.empty(), Optional.of(new PdfaFehlt(grund)), "", List.of(), false, false);
    }

    private static void pruefeUnterbrechung() throws InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException("Verarbeitung unterbrochen");
        }
    }

    /** Löscht das Laufverzeichnis; scheitert das, bleibt es liegen, und das Log nennt nur den Namen. */
    private static void loeschen(Path lauf) {
        try {
            Files.walkFileTree(lauf, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) throws IOException {
                    Files.delete(datei);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path verzeichnis, IOException fehler) throws IOException {
                    Files.delete(verzeichnis);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOG.warnf("Laufverzeichnis %s nicht gelöscht (%s)", lauf.getFileName(), e.getClass().getSimpleName());
        }
    }
}
