package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Liest das Klassifizierungs-Token ausschliesslich aus dem Schlüsselbund oder einer geschützten Datei. */
final class KlassifizierungsToken {

    static final String DIENST = "urinet-archiv-klassifizieren";
    private static final int MAX_GROESSE = 4096;
    private static final Pattern FORMAT = Pattern.compile("ua_[a-z0-9]{12}_[A-Za-z0-9_-]{43}");
    private static final Pattern TESTKENNUNG = Pattern.compile("(?:dev|test)-[A-Za-z0-9_-]{1,64}");
    private static final Set<PosixFilePermission> DATEIRECHTE =
            EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
    private static final Duration SCHLUESSELBUND_FRIST = Duration.ofSeconds(5);

    static final class Ungueltig extends Exception {
        private static final long serialVersionUID = 1L;

        Ungueltig(String meldung) {
            super(meldung);
        }
    }

    @FunctionalInterface
    interface SchluesselbundLesen {
        Optional<String> lesen(String mandant) throws Ungueltig;
    }

    @FunctionalInterface
    interface ProzessStarter {
        Process starten(String mandant) throws IOException;
    }

    private KlassifizierungsToken() {
    }

    static Path standardPfad() {
        return Path.of(System.getProperty("user.home"), ".config", "urinet-archiv", "klassifizieren-token");
    }

    static String lesen(String mandant, Path datei) throws Ungueltig {
        return lesen(mandant, datei, KlassifizierungsToken::ausSchluesselbund, standardPfad());
    }

    static String lesen(String mandant, Path datei, SchluesselbundLesen schluesselbundLesen,
                        Path standardDatei) throws Ungueltig {
        if (datei != null) {
            return ausDatei(datei);
        }
        Optional<String> schluesselbund = schluesselbundLesen.lesen(mandant);
        if (schluesselbund.isPresent()) {
            return pruefen(schluesselbund.get(), "Schlüsselbund");
        }
        return ausDatei(standardDatei);
    }

    private static Optional<String> ausSchluesselbund(String mandant) throws Ungueltig {
        if (!System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("mac")) {
            return Optional.empty();
        }
        return ausSchluesselbund(mandant, tenant -> new ProcessBuilder("security", "find-generic-password", "-s",
                DIENST, "-a", tenant, "-w").redirectError(ProcessBuilder.Redirect.DISCARD).start());
    }

    static Optional<String> ausSchluesselbund(String mandant, ProzessStarter starter) throws Ungueltig {
        Process prozess;
        try {
            prozess = starter.starten(mandant);
        } catch (IOException e) {
            return Optional.empty();
        }
        try (InputStream ausgabe = prozess.getInputStream();
             OutputStream eingabe = prozess.getOutputStream();
             InputStream fehler = prozess.getErrorStream()) {
            eingabe.close();
            if (!prozess.waitFor(SCHLUESSELBUND_FRIST.toMillis(), TimeUnit.MILLISECONDS)
                    || prozess.exitValue() != 0) {
                return Optional.empty();
            }
            byte[] bytes = ausgabe.readNBytes(MAX_GROESSE + 1);
            if (bytes.length > MAX_GROESSE) {
                throw new Ungueltig("Schlüsselbund-Eintrag ist zu gross.");
            }
            return Optional.of(new String(bytes, StandardCharsets.UTF_8).strip());
        } catch (IOException e) {
            throw new Ungueltig("Schlüsselbund-Eintrag ist nicht lesbar.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Ungueltig("Lesen des Schlüsselbunds wurde unterbrochen.");
        } finally {
            if (prozess.isAlive()) {
                beenden(prozess);
            }
        }
    }

    private static void beenden(Process prozess) {
        prozess.destroyForcibly();
        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        boolean unterbrochen = false;
        try {
            while (prozess.isAlive()) {
                long rest = ende - System.nanoTime();
                if (rest <= 0) {
                    break;
                }
                try {
                    prozess.waitFor(rest, TimeUnit.NANOSECONDS);
                } catch (InterruptedException e) {
                    unterbrochen = true;
                }
            }
        } finally {
            if (unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
    }

    static String ausDatei(Path datei) throws Ungueltig {
        PosixFileAttributes attribute;
        try {
            attribute = Files.readAttributes(datei, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (UnsupportedOperationException e) {
            throw new Ungueltig("Dateirechte lassen sich auf diesem System nicht prüfen.");
        } catch (NoSuchFileException e) {
            throw new Ungueltig("Token-Datei fehlt.");
        } catch (IOException e) {
            throw new Ungueltig("Token-Datei ist nicht lesbar.");
        }
        if (!attribute.isRegularFile()) {
            throw new Ungueltig("Token-Datei ist keine gewöhnliche Datei.");
        }
        String benutzer = System.getProperty("user.name");
        if (benutzer != null && !benutzer.equals(attribute.owner().getName())) {
            throw new Ungueltig("Token-Datei gehört nicht dem angemeldeten Benutzer.");
        }
        if (!DATEIRECHTE.containsAll(attribute.permissions())) {
            throw new Ungueltig("Token-Datei hat zu weite Rechte; erlaubt sind nur 600 oder 400.");
        }
        try (InputStream in = Files.newInputStream(datei, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(MAX_GROESSE + 1);
            if (bytes.length > MAX_GROESSE) {
                throw new Ungueltig("Token-Datei ist zu gross.");
            }
            return pruefen(new String(bytes, StandardCharsets.UTF_8).strip(), "Token-Datei");
        } catch (IOException e) {
            throw new Ungueltig("Token-Datei ist nicht lesbar.");
        }
    }

    private static String pruefen(String token, String quelle) throws Ungueltig {
        if (!istProduktivesToken(token) && !TESTKENNUNG.matcher(token).matches()) {
            throw new Ungueltig(quelle + " enthält kein gültiges API-Token.");
        }
        return token;
    }

    static boolean istProduktivesToken(String token) {
        return token != null && FORMAT.matcher(token).matches();
    }
}
