package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort.Kandidat;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrCode;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrDaten;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.QrLeserPort;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Füllt fehlende QR-Zahlungsempfänger aus der unveränderten PDF/A nach, ohne ein Sprachmodell aufzurufen. */
@ApplicationScoped
public class QrEmpfaengerNachberechnen {

    private static final UUID ERSTE_ID = new UUID(0, 0);
    private static final int SEITENGROESSE = 100;
    private static final String ARBEITSRECHTE = "rwx------";
    private static final String DATEIRECHTE = "rw-------";

    private final DokumentQrEmpfaengerPort dokumente;
    private final AblagePort ablage;
    private final OcrPort ocr;
    private final QrLeserPort qrLeser;
    private final int renderSeitenMax;
    private final Duration renderZeitgrenze;
    private final long renderPixelMax;
    private final Path arbeit;

    public QrEmpfaengerNachberechnen(DokumentQrEmpfaengerPort dokumente, AblagePort ablage, OcrPort ocr,
                                     QrLeserPort qrLeser,
                                     @ConfigProperty(name = "archiv.ki.render-seiten-max") int renderSeitenMax,
                                     @ConfigProperty(name = "archiv.ki.render-zeitgrenze") Duration renderZeitgrenze,
                                     @ConfigProperty(name = "archiv.ki.render-pixel-max") long renderPixelMax,
                                     @ConfigProperty(name = "archiv.qr-empfaenger.arbeitsverzeichnis") Path arbeit) {
        this.dokumente = dokumente;
        this.ablage = ablage;
        this.ocr = ocr;
        this.qrLeser = qrLeser;
        this.renderSeitenMax = renderSeitenMax;
        this.renderZeitgrenze = renderZeitgrenze;
        this.renderPixelMax = renderPixelMax;
        this.arbeit = arbeit;
    }

    public Ergebnis ausfuehren(MandantCode mandant) throws IOException, InterruptedException {
        UUID nachId = ERSTE_ID;
        int geprueft = 0;
        int ergaenzt = 0;
        int nichtLesbar = 0;
        int qrLeserFristAbgelaufen = 0;
        while (true) {
            List<Kandidat> kandidaten = dokumente.kandidaten(nachId, SEITENGROESSE);
            if (kandidaten.isEmpty()) {
                return new Ergebnis(geprueft, ergaenzt, nichtLesbar, qrLeserFristAbgelaufen);
            }
            for (Kandidat kandidat : kandidaten) {
                nachId = kandidat.id();
                geprueft++;
                Optional<QrLesung> gelesen = qrDatenLesen(mandant, kandidat);
                if (gelesen.isEmpty()) {
                    nichtLesbar++;
                } else {
                    QrLesung lesung = gelesen.get();
                    if (lesung.fristAbgelaufen()) {
                        qrLeserFristAbgelaufen++;
                    }
                    if (lesung.daten().isPresent() && dokumente.qrDatenErgaenzen(kandidat, lesung.daten().get())) {
                        ergaenzt++;
                    }
                }
            }
        }
    }

    /**
     * Leer heisst «nicht lesbar»: Ein einzelnes defektes Dokument (unbekannter oder falscher Schlüssel, abweichende
     * SHA-256, PDF/A fehlt, Darstellung scheitert an Werkzeug, Zeit oder Grenzen) darf den Lauf nicht abbrechen, sonst
     * bliebe jeder weitere Lauf daran hängen. Störungen der Instanz (Arbeitsverzeichnis, Platte, Netz, Objektspeicher,
     * Werkzeugdienst nicht erreichbar) und Unterbrüche betreffen den ganzen Lauf und brechen ihn ab.
     */
    private Optional<QrLesung> qrDatenLesen(MandantCode mandant, Kandidat kandidat)
            throws IOException, InterruptedException {
        if (kandidat.ort() == null) {
            return Optional.empty();
        }
        DateiSchluessel schluessel = DateiSchluessel.pdfa(kandidat.jahr(), kandidat.id());
        if (!schluessel.pfad(kandidat.ort()).equals(kandidat.s3Schluessel())) {
            return Optional.empty();
        }
        Path verzeichnis = arbeitsverzeichnis();
        Path pdfa = verzeichnis.resolve("pdfa.pdf");
        try {
            return Optional.of(qrDatenAusPdfa(mandant, kandidat, schluessel, pdfa));
        } catch (PruefsummeAbweichend | IllegalArgumentException e) {
            return Optional.empty();
        } catch (OcrFehlgeschlagen e) {
            if (!dokumentDefekt(e)) {
                throw e;
            }
            return Optional.empty();
        } catch (FachFehler e) {
            if (e.code() != Fehlercode.NICHT_GEFUNDEN) {
                throw e;
            }
            return Optional.empty();
        } finally {
            try {
                Files.deleteIfExists(pdfa);
            } finally {
                Files.deleteIfExists(verzeichnis);
            }
        }
    }

    private QrLesung qrDatenAusPdfa(MandantCode mandant, Kandidat kandidat, DateiSchluessel schluessel,
                                    Path pdfa) throws IOException, InterruptedException {
        kopierenUndPruefen(mandant, kandidat, schluessel, pdfa);
        Instant ende = Instant.now().plus(renderZeitgrenze);
        QrLeserPort.LeseErgebnis qrErgebnis = ocr.seitenbilder(pdfa,
                new OcrPort.Render(renderSeitenMax, false, renderPixelMax, renderZeitgrenze),
                seiten -> qrLeser.lesenMitFrist(kandidat.id(), seiten, ende));
        Optional<QrDaten> qrDaten = qrErgebnis.daten();
        if (qrDaten.isEmpty() || !qrDaten.get().gueltig()
                || qrDaten.get().zahlungsempfaenger() == null
                || qrDaten.get().zahlungsempfaenger().isBlank()) {
            return new QrLesung(Optional.empty(), qrErgebnis.fristAbgelaufen());
        }
        QrDaten qr = qrDaten.get();
        return new QrLesung(Optional.of(new SwissQrDaten(true, null, qr.anzahl(),
                new SwissQrCode(qr.iban(), qr.referenztyp(), qr.referenz(), qr.betrag(), qr.waehrung(),
                        qr.zahlungsempfaenger()))), qrErgebnis.fristAbgelaufen());
    }

    private void kopierenUndPruefen(MandantCode mandant, Kandidat kandidat, DateiSchluessel schluessel, Path ziel)
            throws IOException {
        MessageDigest sha256 = sha256();
        try (DateiStrom strom = ablage.oeffnen(mandant, kandidat.ort(), schluessel, kandidat.s3Version());
             DigestInputStream inhalt = new DigestInputStream(strom.inhalt(), sha256);
             OutputStream ausgabe = Files.newOutputStream(ziel,
                     java.nio.file.StandardOpenOption.WRITE)) {
            inhalt.transferTo(ausgabe);
        }
        if (!kandidat.sha256().equals(HexFormat.of().formatHex(sha256.digest()))) {
            throw new PruefsummeAbweichend();
        }
    }

    /** Werkzeugfehler, Zeit und Grenzen liegen am Dokument; Ein-/Ausgabe und ein fehlender Werkzeugdienst nicht. */
    private static boolean dokumentDefekt(OcrFehlgeschlagen e) {
        if (e instanceof WerkzeugNichtErreichbar) {
            return false;
        }
        return switch (e.art()) {
            case ZEITUEBERSCHREITUNG, RESSOURCEN_GRENZE, PIXEL_GRENZE, SEITEN_GRENZE, TEXTERKENNUNG, WERKZEUG -> true;
            case EIN_AUSGABE -> false;
        };
    }

    /** Die geladene PDF/A weicht von der gespeicherten Prüfsumme ab: ein Fehler dieses Dokuments, kein Abbruchgrund. */
    static final class PruefsummeAbweichend extends RuntimeException {
        PruefsummeAbweichend() {
            super("SHA-256 der gespeicherten PDF/A stimmt nicht überein");
        }
    }

    private Path arbeitsverzeichnis() throws IOException {
        Path root = arbeit.toAbsolutePath().normalize();
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)
                && (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))) {
            throw new IOException("Arbeitsverzeichnis ist kein gewöhnliches Verzeichnis");
        }
        Files.createDirectories(root);
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString(ARBEITSRECHTE));
        Path verzeichnis = Files.createTempDirectory(root, "qr-empfaenger-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(ARBEITSRECHTE)));
        try {
            Files.createFile(verzeichnis.resolve("pdfa.pdf"),
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(DATEIRECHTE)));
            return verzeichnis;
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(verzeichnis);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
    }

    private record QrLesung(Optional<SwissQrDaten> daten, boolean fristAbgelaufen) {
    }

    public record Ergebnis(int geprueft, int ergaenzt, int nichtLesbar, int qrLeserFristAbgelaufen) {
        public Ergebnis(int geprueft, int ergaenzt, int nichtLesbar) {
            this(geprueft, ergaenzt, nichtLesbar, 0);
        }
    }
}
