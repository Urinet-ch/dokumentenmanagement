package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.DokumentArchivierungSperre;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;
import java.util.UUID;
import java.util.Locale;

@ApplicationScoped
public class StapelEmpfang {
    private static final Logger LOG = Logger.getLogger(StapelEmpfang.class);

    private final ScanPdfPort pruefung;
    private final StapelEmpfangSpeicher speichern;
    private final AblagePort ablage;
    private final DokumentArchivierungSperre sperre;
    private final Path arbeit;
    private final long maxGroesse;

    public StapelEmpfang(ScanPdfPort pruefung, StapelEmpfangSpeicher speichern, AblagePort ablage,
                         DokumentArchivierungSperre sperre,
                         @ConfigProperty(name = "archiv.arbeit.verzeichnis") String arbeit,
                         @ConfigProperty(name = "archiv.scan.max-groesse") long maxGroesse) {
        this.pruefung = pruefung;
        this.speichern = speichern;
        this.ablage = ablage;
        this.sperre = sperre;
        this.arbeit = Path.of(arbeit).resolve("scan");
        if (maxGroesse < 1 || maxGroesse > 200L * 1024 * 1024) {
            throw new IllegalArgumentException("Ungültige Grössengrenze für Scan-Eingang");
        }
        this.maxGroesse = maxGroesse;
    }

    public void annehmen(MandantCode mandant, ScanProfil profil, Path datei, BasicFileAttributes beobachtet)
            throws IOException {
        boolean wiederaufnahme = beansprucht(datei, mandant, profil);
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
                    return;
                }
                if (geprueft.groesse() > maxGroesse || geprueft.groesse() == 0) {
                    fehler(uebernahme, fehlerOrdner(datei, mandant, profil), id, "GROESSE");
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
                        return;
                    }
                    AbgelegteDatei abgelegt = ablage.ablegenStapelEingang(mandant, id, kopie);
                    if (!abgelegt.schluessel().equals(StapelSchluessel.eingang(id))
                            || !abgelegt.sha256().equals(geprueft.sha256()) || abgelegt.groesse() != geprueft.groesse()
                            || abgelegt.versionId() == null || abgelegt.versionId().isBlank()) {
                        throw new IllegalStateException("Stapel-Ablage stimmt nicht mit dem Eingang überein");
                    }
                    speichern.anlegen(mandant, id, profil, geprueft.sha256(), seiten, abgelegt);
                    Files.delete(uebernahme);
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

    private Path beanspruchen(Path datei, MandantCode mandant, ScanProfil profil,
                              BasicFileAttributes beobachtet, ScanPdfPort.Pruefsumme erwartet) throws IOException {
        Path privat = datei.getParent().getParent().getParent().resolve(".worker")
                .resolve(mandant.wert()).resolve(profil.name().toLowerCase(Locale.ROOT));
        Files.createDirectories(privat);
        Path beansprucht = privat.resolve(UUID.randomUUID() + ".pdf");
        try {
            Files.move(datei, beansprucht);
        } catch (java.nio.file.NoSuchFileException e) {
            return null;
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
        Files.writeString(begruendung, "Scan " + id + ": " + grund + "\n", StandardOpenOption.CREATE_NEW);
        try {
            Files.move(uebernahme, fehler.resolve(dateiId + ".pdf"), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.deleteIfExists(begruendung);
            throw e;
        }
        LOG.warnf("Scan fehlgeschlagen: stapel=%s grund=%s", id, grund);
    }

    private Path fehlerOrdner(Path datei, MandantCode mandant, ScanProfil profil) {
        if (beansprucht(datei, mandant, profil)) {
            return datei.getParent().getParent().getParent().getParent()
                    .resolve("scan-" + mandant.wert());
        }
        return datei.getParent().getParent();
    }

    private void zuruecklegen(Path uebernahme, Path ursprung, MandantCode mandant, ScanProfil profil, UUID id)
            throws IOException {
        try {
            Files.move(uebernahme, ursprung);
        } catch (java.nio.file.FileAlreadyExistsException e) {
            Path wiederhergestellt = ursprung.resolveSibling(id + "-wiederhergestellt-" + UUID.randomUUID() + ".pdf");
            try {
                Files.move(uebernahme, wiederhergestellt);
                speichern.fehler(id, "SCAN");
            } catch (IOException ruecklageFehler) {
                speichern.fehler(id, "SCAN");
                throw new IOException("Scan-Datei konnte nicht zurückgelegt werden", ruecklageFehler);
            }
        }
    }

    private boolean beansprucht(Path datei, MandantCode mandant, ScanProfil profil) {
        Path parent = datei.toAbsolutePath().normalize().getParent();
        return parent != null && parent.getFileName().toString().equals(profil.name().toLowerCase(Locale.ROOT))
                && parent.getParent() != null && parent.getParent().getFileName().toString().equals(mandant.wert())
                && parent.getParent().getParent() != null
                && parent.getParent().getParent().getFileName().toString().equals(".worker");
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
