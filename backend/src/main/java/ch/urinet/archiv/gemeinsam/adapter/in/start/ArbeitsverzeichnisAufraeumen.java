package ch.urinet.archiv.gemeinsam.adapter.in.start;

import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Arbeitsverzeichnis beim Start (design.md «Betrieb auf der VPS», «Arbeitsverzeichnis und Plattenplatz»): legt
 * {@code archiv.arbeit.verzeichnis} an und bricht den Start ab, wenn es nicht anlegbar oder nicht beschreibbar ist.
 * Danach löscht es Reste abgebrochener Läufe (Uploads, OCR, Zwischenkopien der Ablage und Steuermappen), die älter als
 * {@code archiv.arbeit.rest-alter} sind. Mappenreste werden auch in einer separaten Zwischenablage bereinigt. Jüngere
 * Einträge bleiben, weil ein anderer Prozess sie noch nutzen kann. Das Log nennt nur Anzahlen, nie Namen.
 */
@ApplicationScoped
public class ArbeitsverzeichnisAufraeumen {

    private static final Logger LOG = Logger.getLogger(ArbeitsverzeichnisAufraeumen.class);

    @Inject
    @ConfigProperty(name = "quarkus.http.body.uploads-directory")
    Path uploadVerzeichnis;

    @Inject
    @ConfigProperty(name = "archiv.arbeit.rest-alter")
    Duration restAlter;

    /** Ergebnis eines Laufs: gelöschte Einträge und solche, die nicht löschbar waren. */
    record Ergebnis(int geloescht, int fehler) {
    }

    void beimStart(@Observes StartupEvent ereignis,
                   @ConfigProperty(name = "archiv.arbeit.verzeichnis") Path verzeichnis,
                   @ConfigProperty(name = "archiv.ablage.zwischenablage") Path zwischenablage,
                   @ConfigProperty(name = "archiv.arbeit.rest-alter") Duration restAlter) {
        if (restAlter.isNegative() || restAlter.isZero()) {
            throw new IllegalStateException("archiv.arbeit.rest-alter muss positiv sein");
        }
        bereitstellen(verzeichnis);
        Instant grenze = Clock.systemUTC().instant().minus(restAlter);
        Ergebnis mappen = mappenAufraeumen(zwischenablage, grenze);
        Ergebnis ergebnis = aufraeumen(verzeichnis, grenze);
        if (ergebnis.geloescht() + mappen.geloescht() > 0 || ergebnis.fehler() + mappen.fehler() > 0) {
            LOG.infof("Arbeitsverzeichnis aufgeräumt: %d Reste gelöscht, %d nicht löschbar",
                    ergebnis.geloescht() + mappen.geloescht(), ergebnis.fehler() + mappen.fehler());
        }
    }

    /** Entfernt regelmässig liegen gebliebene Multipart-Dateien abgebrochener Uploads. */
    @Scheduled(every = "15m", identity = "abgebrochene-uploads-aufraeumen")
    void uploadResteAufraeumen() {
        Instant grenze = Clock.systemUTC().instant().minus(restAlter);
        Ergebnis ergebnis = uploadResteAufraeumen(uploadVerzeichnis, grenze);
        if (ergebnis.geloescht() > 0 || ergebnis.fehler() > 0) {
            LOG.infof("Upload-Reste aufgeräumt: %d Dateien gelöscht, %d nicht löschbar",
                    ergebnis.geloescht(), ergebnis.fehler());
        }
    }

    /** Legt das Verzeichnis an und prüft, dass es beschreibbar ist; sonst bricht der Start ab. */
    static void bereitstellen(Path verzeichnis) {
        try {
            Files.createDirectories(verzeichnis);
            Files.delete(Files.createTempFile(verzeichnis, ".probe-", ".tmp"));
        } catch (IOException | UnsupportedOperationException e) {
            throw new IllegalStateException("archiv.arbeit.verzeichnis ist nicht anlegbar oder nicht beschreibbar ("
                    + e.getClass().getSimpleName() + "). Volume und Rechte prüfen (uid 10001).", e);
        }
    }

    /**
     * Löscht unter {@code wurzel} jede Datei, die vor {@code grenze} zuletzt geändert wurde, und jedes danach leere
     * Unterverzeichnis ab der zweiten Ebene mit Änderung vor {@code grenze}. Die Wurzel und ihre direkten
     * Unterverzeichnisse ({@code upload}, {@code ocr}, {@code ablage}) bleiben. Symbolische Links werden nicht verfolgt,
     * sondern selbst als Eintrag behandelt.
     */
    static Ergebnis aufraeumen(Path wurzel, Instant grenze) {
        return aufraeumen(wurzel, grenze, 2);
    }

    private static Ergebnis aufraeumen(Path wurzel, Instant grenze, int mindesttiefe) {
        int[] zaehler = new int[2];
        // Änderungszeit vor dem Besuch: Das Löschen der Einträge setzt sie auf jetzt
        Deque<Boolean> alt = new ArrayDeque<>();
        try {
            Files.walkFileTree(wurzel, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path ordner, BasicFileAttributes attribute) {
                    alt.push(attribute.lastModifiedTime().toInstant().isBefore(grenze));
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) {
                    if (attribute.lastModifiedTime().toInstant().isBefore(grenze)) {
                        loeschen(datei, zaehler);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path datei, IOException fehler) {
                    zaehleFehler(fehler, zaehler);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path ordner, IOException fehler) {
                    boolean warAlt = alt.pop();
                    if (fehler != null) {
                        zaehleFehler(fehler, zaehler);
                    } else if (warAlt && !ordner.equals(wurzel)
                            && wurzel.relativize(ordner).getNameCount() >= mindesttiefe
                            && leer(ordner, zaehler)) {
                        loeschen(ordner, zaehler);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            zaehleFehler(e, zaehler);
        }
        return new Ergebnis(zaehler[0], zaehler[1]);
    }

    static Ergebnis mappenAufraeumen(Path zwischenablage, Instant grenze) {
        if (Files.notExists(zwischenablage)) {
            return new Ergebnis(0, 0);
        }
        int[] zaehler = new int[2];
        try (var ordner = Files.newDirectoryStream(zwischenablage, "steuer-mappe-*")) {
            for (Path mappe : ordner) {
                BasicFileAttributes attribute;
                try {
                    attribute = Files.readAttributes(mappe, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                } catch (IOException e) {
                    zaehleFehler(e, zaehler);
                    continue;
                }
                if (!attribute.isDirectory()) {
                    continue;
                }
                boolean alt = attribute.lastModifiedTime().toInstant().isBefore(grenze);
                Ergebnis ergebnis = aufraeumen(mappe, grenze, 1);
                zaehler[0] += ergebnis.geloescht();
                zaehler[1] += ergebnis.fehler();
                if (alt && leer(mappe, zaehler)) {
                    loeschen(mappe, zaehler);
                }
            }
        } catch (IOException e) {
            zaehleFehler(e, zaehler);
        }
        return new Ergebnis(zaehler[0], zaehler[1]);
    }

    /** Entfernt nur alte Dateien im Multipart-Staging und lässt Verzeichnisse sowie jüngere Uploads unangetastet. */
    static Ergebnis uploadResteAufraeumen(Path uploadVerzeichnis, Instant grenze) {
        if (Files.notExists(uploadVerzeichnis)) {
            return new Ergebnis(0, 0);
        }
        int[] zaehler = new int[2];
        try {
            Files.walkFileTree(uploadVerzeichnis, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) {
                    if (attribute.lastModifiedTime().toInstant().isBefore(grenze)) {
                        loeschen(datei, zaehler);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path datei, IOException fehler) {
                    zaehleFehler(fehler, zaehler);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            zaehleFehler(e, zaehler);
        }
        return new Ergebnis(zaehler[0], zaehler[1]);
    }

    private static boolean leer(Path ordner, int[] zaehler) {
        try (var eintraege = Files.list(ordner)) {
            return eintraege.findAny().isEmpty();
        } catch (IOException e) {
            zaehleFehler(e, zaehler);
            return false;
        }
    }

    private static void loeschen(Path eintrag, int[] zaehler) {
        try {
            if (Files.deleteIfExists(eintrag)) {
                zaehler[0]++;
            }
        } catch (IOException e) {
            zaehleFehler(e, zaehler);
        }
    }

    static void zaehleFehler(IOException fehler, int[] zaehler) {
        if (!(fehler instanceof NoSuchFileException)) {
            zaehler[1]++;
        }
    }
}
