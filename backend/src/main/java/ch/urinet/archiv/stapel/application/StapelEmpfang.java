package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.DokumentArchivierungSperre;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@ApplicationScoped
public class StapelEmpfang {
    private static final Logger LOG = Logger.getLogger(StapelEmpfang.class);
    private static final Pattern FEHLERDATEI = Pattern.compile(
            "^([0-9a-fA-F-]{36})-([0-9a-fA-F-]{36})[.]pdf$");

    private final ScanPdfPort pruefung;
    private final StapelEmpfangSpeicher speichern;
    private final AblagePort ablage;
    private final DokumentArchivierungSperre sperre;
    private final Path arbeit;
    private final Path scanVerzeichnis;
    private final Map<String, MandantCode> scanZuordnung;
    private final Duration fehlerAufbewahrung;
    private final ScanPlatzWaechter platz;
    private final long maxGroesse;

    @Inject
    public StapelEmpfang(ScanPdfPort pruefung, StapelEmpfangSpeicher speichern, AblagePort ablage,
                         DokumentArchivierungSperre sperre,
                         @ConfigProperty(name = "archiv.arbeit.verzeichnis") String arbeit,
                         @ConfigProperty(name = "archiv.scan.verzeichnis") String scanVerzeichnis,
                         @ConfigProperty(name = "archiv.scan.mandanten") Optional<String> scanMandanten,
                         @ConfigProperty(name = "archiv.scan.fehler.aufbewahrung") Duration fehlerAufbewahrung,
                         @ConfigProperty(name = "archiv.scan.max-groesse") long maxGroesse,
                         ScanPlatzWaechter platz) {
        this(pruefung, speichern, ablage, sperre, arbeit, scanVerzeichnis,
                ScanVerzeichnisse.lesen(scanMandanten.orElse("")), fehlerAufbewahrung, maxGroesse, platz);
    }

    public StapelEmpfang(ScanPdfPort pruefung, StapelEmpfangSpeicher speichern, AblagePort ablage,
                         DokumentArchivierungSperre sperre, String arbeit, long maxGroesse) {
        this(pruefung, speichern, ablage, sperre, arbeit, null, Map.of(), Duration.ofDays(30), maxGroesse,
                new ScanPlatzWaechter(maxGroesse + 1, maxGroesse, maxGroesse,
                        (stufe, messung) -> false, ignored -> Long.MAX_VALUE));
    }

    StapelEmpfang(ScanPdfPort pruefung, StapelEmpfangSpeicher speichern, AblagePort ablage,
                  DokumentArchivierungSperre sperre, String arbeit, String scanVerzeichnis,
                  Map<String, MandantCode> scanZuordnung,
                  Duration fehlerAufbewahrung, long maxGroesse, ScanPlatzWaechter platz) {
        this.pruefung = pruefung;
        this.speichern = speichern;
        this.ablage = ablage;
        this.sperre = sperre;
        this.arbeit = Path.of(arbeit).resolve("scan");
        this.scanVerzeichnis = scanVerzeichnis == null ? null : Path.of(scanVerzeichnis).toAbsolutePath().normalize();
        this.scanZuordnung = Map.copyOf(scanZuordnung);
        if (fehlerAufbewahrung == null || fehlerAufbewahrung.isNegative() || fehlerAufbewahrung.isZero()) {
            throw new IllegalArgumentException("archiv.scan.fehler.aufbewahrung muss grösser als 0 sein");
        }
        this.fehlerAufbewahrung = fehlerAufbewahrung;
        this.platz = Objects.requireNonNull(platz);
        if (maxGroesse < 1 || maxGroesse > 200L * 1024 * 1024) {
            throw new IllegalArgumentException("Ungültige Grössengrenze für Scan-Eingang");
        }
        this.maxGroesse = maxGroesse;
    }

    public void annehmen(MandantCode mandant, ScanProfil profil, Path datei, BasicFileAttributes beobachtet)
            throws IOException {
        boolean wiederaufnahme = beansprucht(datei, mandant, profil);
        String dateiname = dateiname(datei);
        if (!unveraendert(datei, beobachtet)) {
            return;
        }
        ScanPdfPort.Pruefsumme geprueft;
        try {
            geprueft = pruefung.pruefsumme(datei);
        } catch (java.nio.file.NoSuchFileException e) {
            return;
        }
        if (!unveraendert(datei, beobachtet) || geprueft.groesse() != beobachtet.size()) {
            return;
        }
        platz.pruefen(datei);
        UUID id = UUID.nameUUIDFromBytes(("scan:" + mandant.wert() + ":" + geprueft.sha256())
                .getBytes(StandardCharsets.UTF_8));
        DokumentArchivierungSperre.Sperre gehalten;
        try {
            gehalten = sperre.sperren(mandant, id);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Scan-Empfang unterbrochen", e);
        }
        try (gehalten) {
            if (wiederaufnahme && !unveraendert(datei, beobachtet)) {
                return;
            }
            Path uebernahme = wiederaufnahme ? datei : beanspruchen(datei, mandant, profil, beobachtet, geprueft);
            if (uebernahme == null) {
                return;
            }
            speichern.empfangen(id, geprueft.sha256());
            LOG.infof("Stapel empfangen: mandant=%s stapel=%s sha256=%s", mandant.wert(), id, geprueft.sha256());
            try {
                if (speichern.vorhanden(geprueft.sha256())) {
                    speichern.dublette(id, geprueft.sha256());
                    Files.delete(uebernahme);
                    beanspruchungsverzeichnisEntfernen(uebernahme);
                    return;
                }
                if (geprueft.groesse() > maxGroesse || geprueft.groesse() == 0) {
                    fehler(uebernahme, fehlerOrdner(datei, mandant, profil), id, "GROESSE");
                    beanspruchungsverzeichnisEntfernen(uebernahme);
                    return;
                }
                Files.createDirectories(arbeit);
                Path kopie = Files.createTempFile(arbeit, "scan-", ".pdf");
                try {
                    try (InputStream eingabe = Files.newInputStream(uebernahme, LinkOption.NOFOLLOW_LINKS)) {
                        Files.copy(eingabe, kopie, StandardCopyOption.REPLACE_EXISTING);
                    }
                    if (!pruefung.pruefsumme(kopie).equals(geprueft)) {
                        throw new IOException("Beanspruchte Scan-Datei hat sich verändert");
                    }
                    int seiten;
                    try {
                        seiten = pruefung.seiten(kopie, geprueft.groesse(), maxGroesse, arbeit);
                    } catch (ScanPdfPort.UngueltigesPdf e) {
                        fehler(uebernahme, fehlerOrdner(datei, mandant, profil), id, e.grund());
                        beanspruchungsverzeichnisEntfernen(uebernahme);
                        return;
                    }
                    AbgelegteDatei abgelegt = ablage.ablegenStapelEingang(mandant, id, kopie);
                    if (!abgelegt.schluessel().equals(StapelSchluessel.eingang(id))
                            || !abgelegt.sha256().equals(geprueft.sha256()) || abgelegt.groesse() != geprueft.groesse()
                            || abgelegt.versionId() == null || abgelegt.versionId().isBlank()) {
                        throw new IllegalStateException("Stapel-Ablage stimmt nicht mit dem Eingang überein");
                    }
                    speichern.anlegen(mandant, id, profil, geprueft.sha256(), seiten, dateiname, abgelegt);
                    Files.delete(uebernahme);
                    beanspruchungsverzeichnisEntfernen(uebernahme);
                } finally {
                    Files.deleteIfExists(kopie);
                }
            } catch (IOException | RuntimeException e) {
                if (!wiederaufnahme && Files.exists(datei, LinkOption.NOFOLLOW_LINKS)
                        && Files.exists(uebernahme, LinkOption.NOFOLLOW_LINKS)) {
                    zuruecklegen(uebernahme, datei, mandant, profil, id);
                } else if (!wiederaufnahme && Files.exists(datei, LinkOption.NOFOLLOW_LINKS)) {
                    speichern.fehler(id, "SCAN");
                }
                throw e;
            }
        }
    }

    public void scanFehlgeschlagen(MandantCode mandant, Path datei) {
        UUID id = UUID.nameUUIDFromBytes(("scan-fehler:" + mandant.wert() + ":"
                + datei.toAbsolutePath().normalize()).getBytes(StandardCharsets.UTF_8));
        speichern.fehler(id, "SCAN");
    }

    public void sftpSitzungskontingentAlarm(UUID id) {
        speichern.sftpSitzungskontingentAlarm(id);
    }

    public void platzPruefen() throws IOException {
        if (scanVerzeichnis != null) {
            platz.pruefen(scanVerzeichnis);
        }
    }

    public int fehlerAufraeumen() throws IOException {
        if (scanVerzeichnis == null || scanZuordnung.isEmpty()) {
            return 0;
        }
        return fehlerAufraeumen(scanVerzeichnis, scanZuordnung.keySet(), fehlerAufbewahrung, Instant.now());
    }

    static int fehlerAufraeumen(Path scanWurzel, Set<String> scanOrdner, Duration aufbewahrung, Instant jetzt)
            throws IOException {
        if (aufbewahrung == null || aufbewahrung.isNegative() || aufbewahrung.isZero()) {
            throw new IllegalArgumentException("Aufbewahrung muss grösser als 0 sein");
        }
        Path wurzel = scanWurzel.toAbsolutePath().normalize();
        if (!Files.exists(wurzel, LinkOption.NOFOLLOW_LINKS)) {
            return 0;
        }
        if (!Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Scan-Wurzel fehlt oder ist ein Link");
        }
        Instant vor = jetzt.minus(aufbewahrung);
        int geloescht = 0;
        int fehler = 0;
        for (String scanOrdnerName : scanOrdner) {
            if (!scanOrdnerName.matches("scan-[a-z0-9]+(?:-[a-z0-9]+)*")) {
                throw new IllegalArgumentException("Ungültiges Scan-Verzeichnis");
            }
            Path mandantenVerzeichnis = wurzel.resolve(scanOrdnerName);
            if (!Files.isDirectory(mandantenVerzeichnis, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            Path fehlerVerzeichnis = mandantenVerzeichnis.resolve("fehler");
            if (!Files.isDirectory(fehlerVerzeichnis, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try (DirectoryStream<Path> dateien = Files.newDirectoryStream(fehlerVerzeichnis, "*.pdf")) {
                for (Path pdf : dateien) {
                    Matcher matcher = FEHLERDATEI.matcher(pdf.getFileName().toString());
                    if (!matcher.matches()) {
                        continue;
                    }
                    UUID stapelId;
                    try {
                        stapelId = UUID.fromString(matcher.group(1));
                    } catch (IllegalArgumentException e) {
                        continue;
                    }
                    Path grund = pdf.resolveSibling(pdf.getFileName().toString().replaceFirst("[.]pdf$", ".grund.txt"));
                    BasicFileAttributes pdfAttribute;
                    BasicFileAttributes grundAttribute;
                    try {
                        pdfAttribute = Files.readAttributes(pdf, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                        grundAttribute = Files.readAttributes(grund, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    } catch (java.nio.file.NoSuchFileException e) {
                        continue;
                    }
                    Instant abgelegtAm = pdfAttribute.lastModifiedTime().toInstant()
                            .isAfter(grundAttribute.lastModifiedTime().toInstant())
                            ? pdfAttribute.lastModifiedTime().toInstant() : grundAttribute.lastModifiedTime().toInstant();
                    if (!pdfAttribute.isRegularFile() || !grundAttribute.isRegularFile()
                            || !abgelegtAm.isBefore(vor)) {
                        continue;
                    }
                    try {
                        if (Files.deleteIfExists(pdf)) {
                            geloescht++;
                            LOG.infof("Scan-Fehlerdatei entfernt: kennung=%s stapel=%s",
                                    pdf.getFileName(), stapelId);
                        }
                        if (!Files.exists(pdf, LinkOption.NOFOLLOW_LINKS) && Files.deleteIfExists(grund)) {
                            geloescht++;
                            LOG.infof("Scan-Fehlerdatei entfernt: kennung=%s stapel=%s",
                                    grund.getFileName(), stapelId);
                        }
                    } catch (IOException e) {
                        fehler++;
                        Path datei = Files.exists(pdf, LinkOption.NOFOLLOW_LINKS) ? pdf : grund;
                        LOG.warnf("Stapel-Fehlerablage konnte nicht bereinigt werden: kennung=%s stapel=%s ursache=%s",
                                datei.getFileName(), stapelId, e.getClass().getName());
                    }
                }
            }
        }
        if (geloescht > 0 || fehler > 0) {
            LOG.infof("Stapel-Fehlerablage bereinigt: entfernt=%d nicht_entfernt=%d", geloescht, fehler);
        }
        return geloescht;
    }

    private Path beanspruchen(Path datei, MandantCode mandant, ScanProfil profil,
                              BasicFileAttributes beobachtet, ScanPdfPort.Pruefsumme erwartet) throws IOException {
        Path profilOrdner = datei.getParent().getParent().getParent().resolve(".worker")
                .resolve(mandant.wert()).resolve(profil.name().toLowerCase(Locale.ROOT));
        Files.createDirectories(profilOrdner);
        Path beanspruchungsverzeichnis = profilOrdner.resolve(UUID.randomUUID().toString());
        Files.createDirectory(beanspruchungsverzeichnis);
        Path beansprucht = beanspruchungsverzeichnis.resolve(datei.getFileName());
        try {
            Files.move(datei, beansprucht);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(beanspruchungsverzeichnis);
            } catch (IOException aufraeumFehler) {
                e.addSuppressed(aufraeumFehler);
            }
            if (e instanceof java.nio.file.NoSuchFileException) {
                return null;
            }
            throw e;
        }
        try {
            BasicFileAttributes nachVerschieben = Files.readAttributes(beansprucht, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (!nachVerschieben.isRegularFile() || !Objects.equals(nachVerschieben.fileKey(), beobachtet.fileKey())
                    || nachVerschieben.size() != beobachtet.size()
                    || !nachVerschieben.lastModifiedTime().equals(beobachtet.lastModifiedTime())
                    || !pruefung.pruefsumme(beansprucht).equals(erwartet)) {
                zuruecklegen(beansprucht, datei, mandant, profil, UUID.randomUUID());
                return null;
            }
            return beansprucht;
        } catch (IOException | RuntimeException e) {
            if (e instanceof java.nio.file.NoSuchFileException) {
                return null;
            }
            throw e;
        }
    }

    private void fehler(Path uebernahme, Path fehlerOrdner, UUID id, String grund) throws IOException {
        Path fehler = fehlerOrdner.resolve("fehler");
        Files.createDirectories(fehler);
        if (!Files.isDirectory(fehler, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Scan-Fehlerverzeichnis fehlt oder ist ein Link");
        }
        speichern.fehler(id, grund);
        String dateiId = id + "-" + UUID.randomUUID();
        Path begruendung = fehler.resolve(dateiId + ".grund.txt");
        Path pdf = fehler.resolve(dateiId + ".pdf");
        Files.writeString(begruendung, "Scan " + id + ": " + grund + "\n", StandardOpenOption.CREATE_NEW);
        try {
            Files.move(uebernahme, pdf, StandardCopyOption.ATOMIC_MOVE);
            FileTime abgelegt = FileTime.from(Instant.now());
            Files.setLastModifiedTime(pdf, abgelegt);
            Files.setLastModifiedTime(begruendung, abgelegt);
        } catch (IOException e) {
            if (!Files.exists(pdf, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(begruendung);
            }
            throw e;
        }
        LOG.warnf("Scan fehlgeschlagen: stapel=%s grund=%s", id, grund);
    }

    private Path fehlerOrdner(Path datei, MandantCode mandant, ScanProfil profil) {
        if (beansprucht(datei, mandant, profil)) {
            String scanOrdner = scanZuordnung.entrySet().stream()
                    .filter(eintrag -> eintrag.getValue().equals(mandant))
                    .map(Map.Entry::getKey)
                    .sorted()
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Scan-Verzeichnis für Mandant fehlt"));
            return scanVerzeichnis.resolve(scanOrdner);
        }
        return datei.getParent().getParent();
    }

    private void zuruecklegen(Path uebernahme, Path ursprung, MandantCode mandant, ScanProfil profil, UUID id)
            throws IOException {
        try {
            Files.move(uebernahme, ursprung);
            beanspruchungsverzeichnisEntfernen(uebernahme);
        } catch (java.nio.file.FileAlreadyExistsException e) {
            Path wiederhergestellt = ursprung.resolveSibling(id + "-wiederhergestellt-" + UUID.randomUUID() + ".pdf");
            try {
                Files.move(uebernahme, wiederhergestellt);
                beanspruchungsverzeichnisEntfernen(uebernahme);
                speichern.fehler(id, "SCAN");
            } catch (IOException ruecklageFehler) {
                speichern.fehler(id, "SCAN");
                throw new IOException("Scan-Datei konnte nicht zurückgelegt werden", ruecklageFehler);
            }
        }
    }

    private boolean beansprucht(Path datei, MandantCode mandant, ScanProfil profil) {
        Path parent = datei.toAbsolutePath().normalize().getParent();
        if (parent == null) {
            return false;
        }
        String profilName = profil.name().toLowerCase(Locale.ROOT);
        Path profilOrdner;
        if (parent.getFileName().toString().equals(profilName)) {
            profilOrdner = parent;
        } else {
            profilOrdner = parent.getParent();
            if (profilOrdner == null || !profilOrdner.getFileName().toString().equals(profilName)
                    || !uuidVerzeichnis(parent)) {
                return false;
            }
        }
        Path mandantenOrdner = profilOrdner.getParent();
        Path workerOrdner = mandantenOrdner == null ? null : mandantenOrdner.getParent();
        boolean mandantPasst = mandantenOrdner != null
                && mandantenOrdner.getFileName().toString().equals(mandant.wert());
        return mandantPasst && workerOrdner != null && workerOrdner.getFileName().toString().equals(".worker");
    }

    static String dateiname(Path datei) {
        Path name = Objects.requireNonNull(datei).getFileName();
        if (name == null) {
            throw new IllegalArgumentException("Scan-Dateiname fehlt");
        }
        String wert = name.toString();
        int codePoints = wert.codePointCount(0, wert.length());
        return codePoints <= 255 ? wert : wert.substring(0, wert.offsetByCodePoints(0, 255));
    }

    private static void beanspruchungsverzeichnisEntfernen(Path datei) {
        Path verzeichnis = datei.getParent();
        if (verzeichnis != null && uuidVerzeichnis(verzeichnis)) {
            try {
                Files.deleteIfExists(verzeichnis);
            } catch (IOException | SecurityException e) {
                LOG.warnf("Scan-Beanspruchungsverzeichnis konnte nicht entfernt werden: ursache=%s",
                        e.getClass().getName());
            }
        }
    }

    private static boolean uuidVerzeichnis(Path verzeichnis) {
        if (verzeichnis.getFileName() == null) {
            return false;
        }
        try {
            UUID.fromString(verzeichnis.getFileName().toString());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean unveraendert(Path datei, BasicFileAttributes erwartet) throws IOException {
        BasicFileAttributes aktuell;
        try {
            aktuell = Files.readAttributes(datei, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (java.nio.file.NoSuchFileException e) {
            return false;
        }
        return aktuell.isRegularFile() && aktuell.size() == erwartet.size()
                && aktuell.lastModifiedTime().equals(erwartet.lastModifiedTime())
                && Objects.equals(aktuell.fileKey(), erwartet.fileKey());
    }
}
