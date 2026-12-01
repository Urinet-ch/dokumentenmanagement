package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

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

/** Ermittelt stabile Dateien nur in ausdrücklich konfigurierten Verzeichnissen. */
public final class ScanDateien {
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

    @FunctionalInterface
    public interface Empfang {
        void annehmen(MandantCode mandant, ScanProfil profil, Path datei, BasicFileAttributes beobachtet)
                throws IOException;
    }
}
