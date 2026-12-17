package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.domain.Dateipruefung;
import ch.urinet.archiv.ki.application.KiAusfall;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.OcrQuelle;
import ch.urinet.archiv.verarbeitung.domain.Quelltyp;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Wertet einen Ordner mit Originalen lokal aus und legt neben jedes Original eine Vorschlagsdatei
 * ({@code <Dateiname>.vorschlag.json}, Spec 09, Req 17.8–17.10): Text und OCR, Swiss QR Code, derselbe Prompt und
 * dasselbe Antwortschema wie die Erfassung, ein Modellaufruf mit höchstens einer Nachfrage. Es entstehen keine
 * Dokumente, Aufträge oder Verbrauchseinträge; die Originale bleiben unverändert. Nach aussen gehen nur laufende
 * Nummern und Status, nie Dateinamen oder Werte.
 */
@ApplicationScoped
public class LokaleVorschlagAuswertung {

    public static final String ENDUNG = ".vorschlag.json";
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final int KOPF = Dateipruefung.KOPF;

    private final OcrPort ocr;
    private final MetadatenExtraktion extraktion;
    private final VorschlagsdateiPort format;
    private final Path arbeitsverzeichnis;
    private final int renderSeitenMax;
    private final Duration renderZeitgrenze;
    private final long renderPixelMax;

    public LokaleVorschlagAuswertung(OcrPort ocr, MetadatenExtraktion extraktion,
                                     VorschlagsdateiPort format,
                                     @ConfigProperty(name = "archiv.ocr.arbeitsverzeichnis") Path arbeitsverzeichnis,
                                     @ConfigProperty(name = "archiv.ki.render-seiten-max") int renderSeitenMax,
                                     @ConfigProperty(name = "archiv.ki.render-zeitgrenze") Duration renderZeitgrenze,
                                     @ConfigProperty(name = "archiv.ki.render-pixel-max") long renderPixelMax) {
        this.ocr = ocr;
        this.extraktion = extraktion;
        this.format = format;
        this.arbeitsverzeichnis = arbeitsverzeichnis;
        this.renderSeitenMax = renderSeitenMax;
        this.renderZeitgrenze = renderZeitgrenze;
        this.renderPixelMax = renderPixelMax;
    }

    public enum Status {
        GESCHRIEBEN("geschrieben"),
        UEBERSPRUNGEN("übersprungen"),
        OHNE_ERGEBNIS("ohne Ergebnis"),
        FEHLER("Fehler");

        private final String text;

        Status(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /** Zähler je Status. */
    public record Ergebnis(int geschrieben, int uebersprungen, int ohneErgebnis, int fehler) {
        public int gesamt() {
            return geschrieben + uebersprungen + ohneErgebnis + fehler;
        }

        public boolean vollstaendig() {
            return ohneErgebnis == 0 && fehler == 0;
        }
    }

    /**
     * Wertet alle unterstützten Originale direkt im Ordner aus (ohne Unterordner, ohne Verknüpfungen), sortiert nach
     * Dateiname.
     *
     * @param meldung erhält je Original die laufende Nummer und den Status
     */
    public Ergebnis auswerten(MandantCode mandant, Path ordner, StatusMeldung meldung) throws IOException,
            InterruptedException {
        List<Path> kandidaten;
        try (Stream<Path> inhalt = Files.list(ordner)) {
            kandidaten = inhalt.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> !p.getFileName().toString().endsWith(ENDUNG))
                    .sorted().toList();
        }
        EnumMap<Status, Integer> zaehler = new EnumMap<>(Status.class);
        int nummer = 0;
        for (Path original : kandidaten) {
            Optional<Quelltyp> typ = typ(original);
            if (typ.isEmpty()) {
                continue;
            }
            nummer++;
            Status status;
            try {
                status = einzeln(mandant, original, typ.get());
            } catch (InterruptedException e) {
                throw e;
            } catch (IOException | RuntimeException e) {
                status = Status.FEHLER;
            }
            zaehler.merge(status, 1, Integer::sum);
            meldung.melden(nummer, status);
        }
        return new Ergebnis(zaehler.getOrDefault(Status.GESCHRIEBEN, 0), zaehler.getOrDefault(Status.UEBERSPRUNGEN, 0),
                zaehler.getOrDefault(Status.OHNE_ERGEBNIS, 0), zaehler.getOrDefault(Status.FEHLER, 0));
    }

    @FunctionalInterface
    public interface StatusMeldung {
        void melden(int nummer, Status status);
    }

    private Status einzeln(MandantCode mandant, Path original, Quelltyp typ) throws IOException, InterruptedException {
        String sha256 = sha256(original);
        Path ziel = original.resolveSibling(original.getFileName() + ENDUNG);
        if (passend(ziel, sha256)) {
            return Status.UEBERSPRUNGEN;
        }
        MetadatenExtraktion.Eingabe eingabe = eingabe(mandant, original, typ);
        MetadatenExtraktion.LokaleAntwort antwort;
        try {
            antwort = extraktion.rohvorschlag(eingabe);
        } catch (KiAusfall e) {
            return Status.FEHLER;
        }
        switch (antwort.status()) {
            case GUELTIG -> {
            }
            case OHNE_ERGEBNIS -> {
                return Status.OHNE_ERGEBNIS;
            }
            default -> {
                return Status.FEHLER;
            }
        }
        String modell = antwort.modell() == null ? "" : antwort.modell().strip();
        modell = modell.length() > 100 ? modell.substring(0, 100) : modell;
        byte[] inhalt = format.schreiben(Vorschlagsdatei.aus(sha256, modell, ohneSteuer(antwort.roh())));
        if (inhalt.length > Vorschlagsdatei.MAX_BYTES) {
            return Status.FEHLER;
        }
        atomarSchreiben(ziel, inhalt);
        return Status.GESCHRIEBEN;
    }

    /** Ohne Steuervorschläge und ohne Sicherheit für Felder, die das Format v1 nicht trägt. */
    static Rohvorschlag ohneSteuer(Rohvorschlag roh) {
        var sicherheit = new EnumMap<Feld, java.math.BigDecimal>(Feld.class);
        sicherheit.putAll(roh.sicherheit());
        sicherheit.remove(Feld.QR_REFERENZ);
        sicherheit.remove(Feld.TAGS);
        return new Rohvorschlag(roh.art(), roh.titel(), roh.datum(), roh.partnerName(), roh.partnerUid(),
                roh.partnerIban(), roh.partnerEmail(), roh.belegnummer(), roh.richtung(), roh.betrag(),
                roh.waehrung(), roh.faelligkeit(), roh.qrReferenz(), roh.vertraulichkeit(), roh.tags(), sicherheit,
                roh.dynamischeWerte(), roh.dynamischeSicherheit());
    }

    private MetadatenExtraktion.Eingabe eingabe(MandantCode mandant, Path original, Quelltyp typ)
            throws IOException, InterruptedException {
        UUID id = UUID.randomUUID();
        LocalDate heute = LocalDate.now(ZUERICH);
        Files.createDirectories(arbeitsverzeichnis);
        Path verzeichnis = Files.createTempDirectory(arbeitsverzeichnis, "vorschlag-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        try {
            OcrEingabe ocrEingabe = OcrEingabe.von(new OcrQuelle(typ, () -> Files.newInputStream(original)));
            return ocr.verarbeiten(ocrEingabe, ergebnis -> {
                if (ergebnis.pdfa().isEmpty()) {
                    return new MetadatenExtraktion.Eingabe(id, mandant, ergebnis.volltext(), Optional.empty(),
                            Optional.empty(), heute, Optional.empty());
                }
                Path pdfa = ergebnis.pdfa().get();
                Instant ende = Instant.now().plus(renderZeitgrenze);
                String layout = ocr.layoutText(pdfa, rest(ende));
                String text = layout.isBlank() ? ergebnis.volltext() : layout;
                Optional<QrDaten> qr = Optional.empty();
                Optional<MetadatenExtraktion.Seitenbild> bild = Optional.empty();
                try {
                    qr = ocr.seitenbilder(pdfa, new OcrPort.Render(renderSeitenMax, false, renderPixelMax,
                            rest(ende)), seiten -> extraktion.qr(id, seiten));
                    if (typ.istBild()) {
                        bild = ocr.seitenbilder(pdfa, new OcrPort.Render(renderSeitenMax, true, renderPixelMax,
                                rest(ende)), seiten -> extraktion.bild(id, seiten));
                    }
                } catch (OcrFehlgeschlagen e) {
                    if (e.art() != OcrFehlgeschlagen.Art.ZEITUEBERSCHREITUNG) {
                        throw e;
                    }
                }
                return new MetadatenExtraktion.Eingabe(id, mandant, text, qr, bild, heute, Optional.empty());
            });
        } finally {
            loeschen(verzeichnis);
        }
    }

    private static Duration rest(Instant ende) {
        Duration rest = Duration.between(Instant.now(), ende);
        return rest.isNegative() || rest.isZero() ? Duration.ofMillis(1) : rest;
    }

    private static Optional<Quelltyp> typ(Path datei) {
        try (SeekableByteChannel kanal = Files.newByteChannel(datei, StandardOpenOption.READ)) {
            java.nio.ByteBuffer puffer = java.nio.ByteBuffer.allocate(KOPF);
            while (puffer.hasRemaining() && kanal.read(puffer) > 0) {
                // Kopf lesen
            }
            byte[] kopf = java.util.Arrays.copyOf(puffer.array(), puffer.position());
            return Dateipruefung.ausKopf(kopf, kanal.size()).map(t -> switch (t) {
                case PDF -> Quelltyp.PDF;
                case JPEG -> Quelltyp.JPEG;
                case PNG -> Quelltyp.PNG;
                case TIFF -> Quelltyp.TIFF;
                case HEIC, HEIF -> Quelltyp.HEIC;
            });
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /** {@code true}, wenn neben dem Original schon eine gültige Datei mit der Prüfsumme des Originals liegt. */
    private boolean passend(Path ziel, String sha256) {
        try {
            if (!Files.isRegularFile(ziel, LinkOption.NOFOLLOW_LINKS) || Files.size(ziel) > Vorschlagsdatei.MAX_BYTES) {
                return false;
            }
            return format.lesen(Files.readAllBytes(ziel)).sha256().equals(sha256);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String sha256(Path datei) throws IOException {
        try (InputStream in = Files.newInputStream(datei)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (DigestInputStream lesen = new DigestInputStream(in, digest)) {
                lesen.transferTo(java.io.OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 nicht verfügbar", e);
        }
    }

    /** Temporäre Datei im selben Ordner mit Rechten 600, dann atomar an den Zielnamen; nach Fehlern entfernt. */
    static void atomarSchreiben(Path ziel, byte[] inhalt) throws IOException {
        FileAttribute<?> rechte = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
        Path temp = Files.createTempFile(ziel.getParent(), "." + ziel.getFileName() + ".", ".tmp", rechte);
        try {
            Files.write(temp, inhalt, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temp, ziel, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, ziel, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void loeschen(Path verzeichnis) {
        try {
            Files.walkFileTree(verzeichnis, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) throws IOException {
                    Files.deleteIfExists(datei);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException e) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (NoSuchFileException e) {
            // schon entfernt
        } catch (IOException e) {
            // Aufräumen ist best effort; das Verzeichnis liegt im Arbeitsverzeichnis mit Rechten 700
        }
    }
}
