package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Ermittelt stabile Dateien nur in ausdrücklich konfigurierten Verzeichnissen. */
public final class ScanDateien {
    private static final Logger LOG = Logger.getLogger(ScanDateien.class);
    private final Path wurzel;
    private final Map<String, MandantCode> verzeichnisse;
    private final ScanStabilitaet stabilitaet;

    public ScanDateien(Path wurzel, Map<String, MandantCode> verzeichnisse, ScanStabilitaet stabilitaet) {
        this.wurzel = Objects.requireNonNull(wurzel).toAbsolutePath().normalize();
        this.verzeichnisse = Map.copyOf(verzeichnisse);
        this.stabilitaet = Objects.requireNonNull(stabilitaet);
        for (String verzeichnis : verzeichnisse.keySet()) {
            if (!verzeichnis.matches("scan-[a-z0-9]+(?:-[a-z0-9]+)*")) {
                throw new IllegalArgumentException("Ungültiges Scan-Verzeichnis");
            }
        }
    }

    public void abrufen(Instant jetzt, Empfang empfang) throws IOException {
        Set<Path> gesehen = new HashSet<>();
        if (!verzeichnisse.isEmpty() && !Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Scan-Wurzel fehlt oder ist ein Link");
        }
        wiederaufnehmen(empfang);
        IOException fehler = null;
        for (var zuordnung : verzeichnisse.entrySet()) {
            Path benutzer = wurzel.resolve(zuordnung.getKey());
            if (!Files.isDirectory(benutzer, LinkOption.NOFOLLOW_LINKS)) {
                fehler = new IOException("Konfiguriertes Scan-Verzeichnis fehlt oder ist ein Link");
                continue;
            }
            for (ScanProfil profil : ScanProfil.values()) {
                Path ordner = benutzer.resolve(profil.name().toLowerCase(Locale.ROOT));
                if (!Files.isDirectory(ordner, LinkOption.NOFOLLOW_LINKS)) {
                    fehler = new IOException("Scan-Profilverzeichnis fehlt oder ist ein Link");
                    continue;
                }
                try (var dateien = Files.newDirectoryStream(ordner)) {
                    for (Path datei : dateien) {
                        BasicFileAttributes attribute;
                        try {
                            attribute = Files.readAttributes(datei, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                        } catch (java.nio.file.NoSuchFileException e) {
                            continue;
                        }
                        if (!attribute.isRegularFile()) {
                            continue;
                        }
                        gesehen.add(datei);
                        if (stabilitaet.stabil(datei, attribute.size(), attribute.lastModifiedTime(),
                                attribute.fileKey(), jetzt)) {
                            empfang.annehmen(zuordnung.getValue(), profil, datei, attribute);
                        }
                    }
                }
            }
        }
        stabilitaet.behalten(gesehen);
        if (fehler != null) {
            throw fehler;
        }
    }

    public Set<String> nichtZugeordneteVerzeichnisse() throws IOException {
        if (!Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS)) {
            return Set.of();
        }
        Set<String> zugeordnet = verzeichnisse.keySet();
        Set<String> fehlend = new HashSet<>();
        try (var ordner = Files.newDirectoryStream(wurzel, "scan-*")) {
            for (Path verzeichnis : ordner) {
                if (Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)
                        && !zugeordnet.contains(verzeichnis.getFileName().toString())) {
                    fehlend.add(verzeichnis.getFileName().toString());
                }
            }
        }
        return Set.copyOf(fehlend);
    }

    private void wiederaufnehmen(Empfang empfang) throws IOException {
        Path privat = wurzel.resolve(".worker");
        if (!Files.exists(privat, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(privat, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Privater Scan-Eingang fehlt oder ist ein Link");
        }
        Set<MandantCode> mandanten = Set.copyOf(verzeichnisse.values());
        try (var ordner = Files.newDirectoryStream(privat)) {
            for (Path mandantOrdner : ordner) {
                if (!Files.isDirectory(mandantOrdner, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                MandantCode mandant = mandanten.stream()
                        .filter(code -> code.wert().equals(mandantOrdner.getFileName().toString()))
                        .findFirst().orElse(null);
                if (mandant == null) {
                    if (hatBeanspruchteDateien(mandantOrdner)) {
                        LOG.warn("Beanspruchte Scan-Dateien ohne Mandantenzuordnung bleiben im privaten Eingang.");
                    }
                    continue;
                }
                for (ScanProfil profil : ScanProfil.values()) {
                    Path profilOrdner = mandantOrdner.resolve(profil.name().toLowerCase(Locale.ROOT));
                    if (!Files.isDirectory(profilOrdner, LinkOption.NOFOLLOW_LINKS)) {
                        continue;
                    }
                    try (var dateien = Files.newDirectoryStream(profilOrdner, "*.pdf")) {
                        for (Path datei : dateien) {
                            beanspruchteDatei(datei, mandant, profil, empfang);
                        }
                    }
                    try (var verzeichnisse = Files.newDirectoryStream(profilOrdner)) {
                        for (Path verzeichnis : verzeichnisse) {
                            if (!uuidVerzeichnis(verzeichnis)
                                    || !Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
                                continue;
                            }
                            try (var dateien = Files.newDirectoryStream(verzeichnis, "*.pdf")) {
                                for (Path datei : dateien) {
                                    beanspruchteDatei(datei, mandant, profil, empfang);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void beanspruchteDatei(Path datei, MandantCode mandant, ScanProfil profil, Empfang empfang)
            throws IOException {
        BasicFileAttributes attribute;
        try {
            attribute = Files.readAttributes(datei, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (java.nio.file.NoSuchFileException e) {
            return;
        }
        if (attribute.isRegularFile()) {
            empfang.annehmen(mandant, profil, datei, attribute);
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

    private boolean hatBeanspruchteDateien(Path mandantOrdner) throws IOException {
        for (ScanProfil profil : ScanProfil.values()) {
            Path ordner = mandantOrdner.resolve(profil.name().toLowerCase(Locale.ROOT));
            if (!Files.isDirectory(ordner, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try (var dateien = Files.newDirectoryStream(ordner)) {
                for (Path datei : dateien) {
                    if (Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)
                            || (uuidVerzeichnis(datei) && beanspruchungsverzeichnisHatDateien(datei))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean beanspruchungsverzeichnisHatDateien(Path verzeichnis) throws IOException {
        if (!Files.isDirectory(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (var dateien = Files.newDirectoryStream(verzeichnis, "*.pdf")) {
            for (Path datei : dateien) {
                if (Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)) {
                    return true;
                }
            }
        }
        return false;
    }

    @FunctionalInterface
    public interface Empfang {
        void annehmen(MandantCode mandant, ScanProfil profil, Path datei, BasicFileAttributes beobachtet)
                throws IOException;
    }
}
