package ch.urinet.archiv.spike.golden;

import ch.urinet.archiv.spike.golden.Erwartung.Mandant;
import ch.urinet.archiv.spike.golden.SwissQrLeser.QrDaten;
import ch.urinet.archiv.spike.golden.Vergleich.Feld;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.Result;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Ein Beleg: OCR → Swiss QR → genau ein KI-Aufruf (bei Schemafehler eine Nachfrage, Req 7.3) → Nachbearbeitung → Vergleich. */
@ApplicationScoped
public class GoldenPipeline {

    /** Was das Modell erhält: Seitenbild (Original ist ein Bild, oder --k1) oder OCR-Text. */
    public enum Eingabe { BILD, TEXT }

    public record BelegErgebnis(Erwartung erwartung, Nachbearbeitung.Ergebnis vorschlag, Map<Feld, Boolean> richtig,
                                boolean qrGefunden, int aufrufe, long tokensEin, long tokensAus,
                                boolean tokensUnvollstaendig, long ocrMs, long kiMs, String fehler, Eingabe eingabe) {

        public boolean gateRichtig() {
            for (Feld f : Vergleich.GATE_FELDER) {
                if (!richtig.get(f)) {
                    return false;
                }
            }
            return true;
        }
    }

    @Inject
    MetadatenExtraktor extraktor;
    @Inject
    TokenZaehler zaehler;

    @ConfigProperty(name = "golden.ocr.image")
    String image;
    @ConfigProperty(name = "golden.ocr.sprachen")
    String sprachen;
    @ConfigProperty(name = "golden.ocr.zeitgrenze")
    Duration zeitgrenze;
    @ConfigProperty(name = "golden.eigene-arten")
    List<String> eigeneArten;
    @ConfigProperty(name = "golden.eingangsdatum")
    LocalDate eingangsdatum;

    /** Weg nach dem Typ des Originals (Inhalt, Req 3.3), nie nach der Kategorie der Erwartung; --k1 schickt jeden Beleg als Bild. */
    static Eingabe eingabe(Erwartung e, boolean k1) {
        if (k1) {
            return Eingabe.BILD;
        }
        try {
            return Dateityp.erkenne(e.datei()).istBild() ? Eingabe.BILD : Eingabe.TEXT;
        } catch (IOException ex) {
            return Eingabe.TEXT;
        }
    }

    public BelegErgebnis verarbeite(Erwartung e, Mandant mandant, String systemPrompt, List<Dokumentarten.Art> arten,
                                    Path cache, boolean k1) {
        Eingabe weg = eingabe(e, k1);
        boolean alsBild = weg == Eingabe.BILD;
        long start = System.nanoTime();
        Ocr.Resultat ocr;
        Optional<QrDaten> qr;
        try {
            ocr = ocrMitCache(e.datei(), cache);
            qr = SwissQrLeser.lies(ocr.seiten());
        } catch (IOException | InterruptedException | RuntimeException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return fehlschlag(e, weg, 0, 0, 0, false, (System.nanoTime() - start) / 1_000_000, 0, "OCR: " + Ocr.grund(ex));
        }
        long ocrMs = (System.nanoTime() - start) / 1_000_000;

        String text = Prompt.gekuerzt(ocr.text());
        long kiStart = System.nanoTime();
        int aufrufe = 0;
        long ein = 0, aus = 0;
        Result<MetadatenVorschlag> antwort = null;
        String fehler = null;
        Image bild = null;
        if (alsBild) {
            try {
                bild = Seitenbild.aus(ocr.seiten());
            } catch (IOException | RuntimeException ex) {
                return fehlschlag(e, weg, 0, 0, 0, false, ocrMs, 0, "Bild: " + KiFehler.grund(ex));
            }
        }
        zaehler.zuruecksetzen();
        try {
            aufrufe++;
            antwort = alsBild
                    ? extraktor.extrahiereBild(systemPrompt, Prompt.benutzerBild(Prompt.qr(qr)), bild)
                    : extraktor.extrahiere(systemPrompt, Prompt.benutzer(Prompt.qr(qr), text));
        } catch (RuntimeException ex) {
            if (KiFehler.istSchemafehler(ex)) {
                fehler = "Schemafehler";
                try {
                    aufrufe++;
                    antwort = alsBild
                            ? extraktor.nachfrageBild(systemPrompt, Prompt.nachfrageBild(Prompt.qr(qr), fehler),
                                    bild)
                            : extraktor.nachfrage(systemPrompt, Prompt.nachfrage(Prompt.qr(qr), text, fehler));
                } catch (RuntimeException ex2) {
                    fehler = fehler + ", Nachfrage: " + KiFehler.grund(ex2);
                }
            } else {
                fehler = KiFehler.grund(ex);
            }
        }
        long kiMs = (System.nanoTime() - kiStart) / 1_000_000;
        // Tokens aller Aufrufe inkl. eines nicht parsebaren Erstaufrufs; fehlt eine Antwort (Timeout, HTTP), unvollständig
        TokenZaehler.Stand stand = zaehler.stand();
        boolean unvollstaendig;
        if (stand.antworten() > 0) {
            ein = stand.ein();
            aus = stand.aus();
            unvollstaendig = stand.antworten() < aufrufe;
        } else if (antwort != null && antwort.tokenUsage() != null) {
            TokenUsage t = antwort.tokenUsage();
            ein = t.inputTokenCount() == null ? 0 : t.inputTokenCount();
            aus = t.outputTokenCount() == null ? 0 : t.outputTokenCount();
            unvollstaendig = aufrufe > 1;
        } else {
            unvollstaendig = aufrufe > 0;
        }
        if (antwort == null || antwort.content() == null) {
            return fehlschlag(e, weg, aufrufe, ein, aus, unvollstaendig, ocrMs, kiMs, "KI: " + fehler);
        }
        Nachbearbeitung.Ergebnis v = Nachbearbeitung.bearbeite(antwort.content(), qr, ocr.text(), mandant, arten,
                eigeneArten, eingangsdatum);
        Map<Feld, Boolean> richtig = new EnumMap<>(Feld.class);
        richtig.put(Feld.ART, Vergleich.art(e.art(), v.art()));
        richtig.put(Feld.DATUM, Vergleich.datum(e.datum(), v.datum()));
        richtig.put(Feld.PARTNER, Vergleich.partner(e.partner(), v.partner()));
        richtig.put(Feld.BETRAG, Vergleich.betrag(e.betrag(), v.betrag()));
        richtig.put(Feld.BELEGNUMMER, Vergleich.belegnummer(e.belegnummer(), v.belegnummer()));
        return new BelegErgebnis(e, v, richtig, qr.isPresent(), aufrufe, ein, aus, unvollstaendig, ocrMs, kiMs,
                aufrufe > 1 ? "Nachfrage nach " + fehler : null, weg);
    }

    private static BelegErgebnis fehlschlag(Erwartung e, Eingabe weg, int aufrufe, long ein, long aus,
                                            boolean unvollstaendig, long ocrMs, long kiMs, String fehler) {
        Map<Feld, Boolean> falsch = new EnumMap<>(Feld.class);
        for (Feld f : Feld.values()) {
            falsch.put(f, false);
        }
        return new BelegErgebnis(e, null, falsch, false, aufrufe, ein, aus, unvollstaendig, ocrMs, kiMs, fehler, weg);
    }

    /** OCR-Ergebnis je Dateiinhalt (SHA-256) und Image zwischenspeichern, damit Prompt-Iterationen nicht neu OCRen. */
    private Ocr.Resultat ocrMitCache(Path datei, Path cache) throws IOException, InterruptedException {
        Path arbeit = cache.resolve(sha256(datei).substring(0, 24) + "-" + image.replaceAll("[^A-Za-z0-9.]", "_"));
        Optional<Ocr.Resultat> fertig = Ocr.ausCache(arbeit);
        if (fertig.isPresent()) {
            return fertig.get();
        }
        return new Ocr(image, sprachen, zeitgrenze).verarbeite(datei, arbeit);
    }

    private static String sha256(Path datei) throws IOException {
        try (InputStream in = new DigestInputStream(Files.newInputStream(datei), MessageDigest.getInstance("SHA-256"))) {
            DigestInputStream d = (DigestInputStream) in;
            d.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(d.getMessageDigest().digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
