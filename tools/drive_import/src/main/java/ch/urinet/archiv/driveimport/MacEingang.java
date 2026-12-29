package ch.urinet.archiv.driveimport;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

final class MacEingang {

    static final class TokenAbgelehntException extends IOException {
        private final int status;

        TokenAbgelehntException(int status) {
            this.status = status;
        }

        int status() {
            return status;
        }
    }

    private void kurzAufZugangWarten() {
        try {
            warten.warten(Duration.ofMinutes(1));
        } catch (InterruptedException unterbrechung) {
            Thread.currentThread().interrupt();
        }
    }

    static final String STANDARD_QUELLE = "mac-ordner";
    static final String LAUNCH_AGENT = "ch.urinet.archiv-eingang";
    static final String STANDARD_EINGANG = "UriNet-Archiv-Eingang";
    static final String STANDARD_KONFIGURATION = "eingang.properties";
    private static final String HOCHGELADEN = "hochgeladen";
    private static final String FEHLER = "fehler";
    private static final String ARBEITSORDNER = ".arbeitskopien";
    private static final String STATUSORDNER = ".mac-eingang-status";
    private static final String LAEUFT = "laeuft";
    private static final String PAUSIERT = "angehalten";
    private static final long STANDARD_STABILITAET = 30;
    private static final Duration TAKT = Duration.ofSeconds(5);
    private static final DateTimeFormatter ZUGANGSZEIT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
            .withZone(ZoneId.of("Europe/Zurich"));
    private static final Pattern QUELLENCODE = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    private static final DateTimeFormatter MONAT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final String STANDARD_PROPERTIES = "# Unterordner=Quellcode; nicht aufgeführte Ordner verwenden "
            + STANDARD_QUELLE + ".\n"
            + "# Beispiel: Rechnungen=rechnungen\n"
            + "stabilitaet-sekunden=30\n";

    record Einstellungen(Map<String, String> quellen, long stabilitaetSekunden) {
        Einstellungen {
            quellen = Map.copyOf(quellen);
        }
    }

    private record Datei(Path pfad, long groesse, FileTime geaendert) {
    }

    private record Beobachtung(long groesse, FileTime geaendert, Instant seit) {
    }

    private enum EndergebnisArt { UEBERNOMMEN, ABGELEHNT }

    private record EndgueltigesErgebnis(String sha256, EndergebnisArt art, String grund,
                                        int fehlgeschlageneVerschiebungen, Instant wiederaufnahme,
                                        long groesse, FileTime geaendert) {
        boolean gleicheMetadaten(Datei datei) {
            return groesse == datei.groesse() && geaendert.equals(datei.geaendert());
        }
    }

    private record Zugangszustand(int status, Instant naechsterVersuch) {
    }

    private static final class NotizSchreibenException extends IOException {
        NotizSchreibenException(IOException ursache) {
            super(ursache);
        }
    }

    @FunctionalInterface
    interface DateiKopierer {
        void kopieren(Path quelle, Path ziel) throws IOException;
    }

    @FunctionalInterface
    interface DateiVerschieber {
        void verschieben(Path quelle, Path ziel) throws IOException;
    }

    @FunctionalInterface
    interface NotizSchreiber {
        void schreiben(Path datei, String grund) throws IOException;
    }

    @FunctionalInterface
    interface DateiPruefsumme {
        String berechnen(Path datei) throws IOException;
    }

    @FunctionalInterface
    interface ClientErsteller {
        ArchivClient erstellen() throws IOException, TokenDatei.Ungueltig;
    }

    private final Path wurzel;
    private final Einstellungen einstellungen;
    private ArchivClient client;
    private final ClientErsteller clientErsteller;
    private final Clock uhr;
    private final DriveImport.Warten warten;
    private final DateiKopierer kopierer;
    private final DateiVerschieber verschieber;
    private final NotizSchreiber notizSchreiber;
    private final DateiPruefsumme dateiPruefsumme;
    private final PrintWriter aus;
    private final PrintWriter fehler;
    private final Map<Path, Beobachtung> beobachtet = new HashMap<>();
    private final Map<Path, Instant> kontingentWiederaufnahme = new HashMap<>();
    private final Map<Path, Instant> pruefsummenWiederaufnahme = new HashMap<>();
    private final Map<Path, EndgueltigesErgebnis> endgueltigeErgebnisse = new HashMap<>();
    private Duration zugangWartezeit = Duration.ofMinutes(1);
    private String letzteWiederholung;

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler) {
        this(wurzel, einstellungen, client, uhr, warten, aus, fehler,
                (quelle, ziel) -> Files.copy(quelle, ziel, StandardCopyOption.REPLACE_EXISTING,
                        LinkOption.NOFOLLOW_LINKS), Files::move, MacEingang::notizSchreiben, () -> client);
    }

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler, DateiKopierer kopierer) {
        this(wurzel, einstellungen, client, uhr, warten, aus, fehler, kopierer, Files::move, () -> client);
    }

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler, ClientErsteller clientErsteller) {
        this(wurzel, einstellungen, client, uhr, warten, aus, fehler,
                (quelle, ziel) -> Files.copy(quelle, ziel, StandardCopyOption.REPLACE_EXISTING,
                        LinkOption.NOFOLLOW_LINKS), Files::move, MacEingang::notizSchreiben, clientErsteller);
    }

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler, DateiKopierer kopierer,
               DateiVerschieber verschieber, ClientErsteller clientErsteller) {
        this(wurzel, einstellungen, client, uhr, warten, aus, fehler, kopierer, verschieber,
                MacEingang::notizSchreiben, clientErsteller);
    }

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler, DateiKopierer kopierer,
               DateiVerschieber verschieber, NotizSchreiber notizSchreiber, ClientErsteller clientErsteller) {
        this(wurzel, einstellungen, client, uhr, warten, aus, fehler, kopierer, verschieber, notizSchreiber,
                ArchivClient::sha256, clientErsteller);
    }

    MacEingang(Path wurzel, Einstellungen einstellungen, ArchivClient client, Clock uhr,
               DriveImport.Warten warten, PrintWriter aus, PrintWriter fehler, DateiKopierer kopierer,
               DateiVerschieber verschieber, NotizSchreiber notizSchreiber, DateiPruefsumme dateiPruefsumme,
               ClientErsteller clientErsteller) {
        this.wurzel = wurzel.toAbsolutePath().normalize();
        this.einstellungen = einstellungen;
        this.client = client;
        this.clientErsteller = clientErsteller;
        this.uhr = uhr;
        this.warten = warten;
        this.kopierer = kopierer;
        this.verschieber = verschieber;
        this.notizSchreiber = notizSchreiber;
        this.dateiPruefsumme = dateiPruefsumme;
        this.aus = aus;
        this.fehler = fehler;
    }

    static Einstellungen einstellungenLesen(Path datei) throws IOException {
        Properties properties = new Properties();
        if (Files.exists(datei, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(datei, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Die Eingangs-Konfiguration ist keine gewöhnliche Datei.");
            }
            try (var leser = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
                properties.load(leser);
            } catch (IllegalArgumentException e) {
                throw new IOException("Die Eingangs-Konfiguration enthält ungültige Escape-Zeichen.", e);
            }
        }
        long stabilitaet;
        try {
            stabilitaet = Long.parseLong(properties.getProperty("stabilitaet-sekunden",
                    Long.toString(STANDARD_STABILITAET)).strip());
        } catch (NumberFormatException e) {
            throw new IOException("«stabilitaet-sekunden» muss eine positive ganze Zahl sein.", e);
        }
        if (stabilitaet < 1) {
            throw new IOException("«stabilitaet-sekunden» muss mindestens 1 sein.");
        }
        Map<String, String> quellen = new HashMap<>();
        for (String ordner : properties.stringPropertyNames()) {
            if (ordner.equals("stabilitaet-sekunden")) {
                continue;
            }
            String quelle = properties.getProperty(ordner).strip();
            if (ordner.isBlank() || ordner.startsWith(".") || ordner.contains("/") || ordner.contains("\\")
                    || ordner.equals(HOCHGELADEN) || ordner.equals(FEHLER)
                    || !QUELLENCODE.matcher(quelle).matches()) {
                throw new IOException("Die Zuordnung in der Eingangs-Konfiguration ist ungültig.");
            }
            quellen.put(ordner, quelle);
        }
        return new Einstellungen(quellen, stabilitaet);
    }

    static void einrichten(Path wurzel, Path konfiguration, Path launchAgent, Path protokollOrdner,
                           Path java, Path jar, Path tokenDatei, String archiv) throws IOException {
        Files.createDirectories(wurzel.resolve(HOCHGELADEN));
        Files.createDirectories(wurzel.resolve(FEHLER));
        Path statusordner = wurzel.resolve(STATUSORDNER);
        Files.createDirectories(statusordner);
        Path laufstatus = statusordner.resolve(LAEUFT);
        if (!Files.exists(laufstatus, LinkOption.NOFOLLOW_LINKS)) {
            Files.createFile(laufstatus);
        } else if (!Files.isRegularFile(laufstatus, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Der Laufstatus ist keine gewöhnliche Datei.");
        }
        Files.createDirectories(konfiguration.toAbsolutePath().normalize().getParent());
        if (!Files.exists(konfiguration, LinkOption.NOFOLLOW_LINKS)) {
            Files.writeString(konfiguration, STANDARD_PROPERTIES, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } else if (!Files.isRegularFile(konfiguration, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Die Eingangs-Konfiguration ist keine gewöhnliche Datei.");
        }
        Files.createDirectories(launchAgent.toAbsolutePath().normalize().getParent());
        Files.createDirectories(protokollOrdner);
        if (Files.exists(launchAgent, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(launchAgent, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Die launchd-Datei ist keine gewöhnliche Datei.");
        }
        Files.writeString(launchAgent, plist(java, jar, wurzel, tokenDatei, archiv, protokollOrdner),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    static void status(Path wurzel, Path konfiguration, Path launchAgent, PrintWriter aus) {
        boolean installiert = Files.isRegularFile(launchAgent, LinkOption.NOFOLLOW_LINKS);
        boolean eingangVorhanden = Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS);
        boolean konfigurationVorhanden = Files.isRegularFile(konfiguration, LinkOption.NOFOLLOW_LINKS);
        Zugangszustand zugangsfehler = zugangsfehlerLesen(wurzel, aus);
        boolean laeuft = dienstLaeuft(wurzel, aus);
        aus.println("Mac-Eingang: " + (laeuft ? "läuft"
                : installiert && eingangVorhanden ? "eingerichtet" : "nicht eingerichtet"));
        if (zugangsfehler != null) {
            aus.println("Mac-Eingang: angehalten (HTTP " + zugangsfehler.status() + ")");
            Instant naechsterVersuch = zugangsfehler.naechsterVersuch();
            if (!laeuft && naechsterVersuch != null && !naechsterVersuch.isAfter(Instant.now())) {
                naechsterVersuch = null;
            }
            aus.println("Nächster Zugangsversuch: " + (naechsterVersuch == null
                    ? "beim nächsten Prüfversuch"
                    : ZUGANGSZEIT.format(naechsterVersuch) + " Uhr (Europe/Zurich)") + ".");
            aus.println("Dienst neu laden prüft den Zugang sofort.");
            aus.println("Grund: Das Archiv hat den Zugang abgelehnt. Vor jedem nächsten Prüfversuch liest der Dienst "
                    + "die Token-Datei neu; fehlt sie, ist leer oder ungültig, wartet er weiter. Nach dem Ersetzen ist "
                    + "kein Neustart nötig. Token und Scope «import» prüfen.");
        }
        aus.println("Eingangsordner: " + (eingangVorhanden ? "vorhanden" : "fehlt"));
        aus.println("Zuordnung: " + (konfigurationVorhanden ? "vorhanden" : "fehlt"));
        aus.println("LaunchAgent: " + (installiert ? "vorhanden" : "fehlt"));
        Path statusordner = wurzel.resolve(STATUSORDNER);
        if (Files.exists(statusordner, LinkOption.NOFOLLOW_LINKS)) {
            try {
                if (!Files.isDirectory(statusordner, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Kein gewöhnlicher Ordner");
                }
                try (var eintraege = Files.list(statusordner)) {
                    long anzahl = eintraege.map(path -> path.getFileName().toString())
                            .filter(name -> name.matches("[0-9a-f]{64}")).count();
                    aus.println("Vorübergehend fehlgeschlagen: " + anzahl
                            + " Datei(en); sie bleiben liegen und werden erneut versucht.");
                }
            } catch (IOException e) {
                aus.println("Übertragungsstatus nicht lesbar.");
            }
        } else {
            aus.println("Vorübergehend fehlgeschlagen: 0 Datei(en).");
        }
    }

    void starten() throws IOException {
        if (!Files.isDirectory(wurzel, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Der Eingangsordner fehlt. Bitte zuerst «eingang einrichten» ausführen.");
        }
        Path laufstatus = wurzel.resolve(STATUSORDNER).resolve(LAEUFT);
        Files.createDirectories(laufstatus.getParent());
        try (FileChannel kanal = FileChannel.open(laufstatus, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            FileLock sperre;
            try {
                sperre = kanal.tryLock();
            } catch (OverlappingFileLockException e) {
                throw new IOException("Der Mac-Eingang läuft bereits.", e);
            }
            if (sperre == null) {
                throw new IOException("Der Mac-Eingang läuft bereits.");
            }
            try (sperre) {
                aus.println("Mac-Eingang gestartet.");
                arbeitskopienBereinigen();
                boolean zugangNeuLaden = zugangsfehlerLesen(wurzel, aus) != null;
                while (!Thread.currentThread().isInterrupted()) {
                    if (zugangNeuLaden) {
                        boolean tokenGeaendert;
                        try {
                            ArchivClient bisherigerClient = client;
                            client = clientErsteller.erstellen();
                            tokenGeaendert = !bisherigerClient.gleichesToken(client);
                            if (tokenGeaendert) {
                                zugangWartezeit = Duration.ofMinutes(1);
                            }
                            client.zugangPruefen();
                        } catch (ArchivClient.ArchivFehler e) {
                            Zugangszustand bisher = zugangsfehlerLesen(wurzel, aus);
                            if (e.httpStatus() == 401 || e.httpStatus() == 403) {
                                zugangsfehlerSchreiben(e.httpStatus(), uhr.instant().plus(zugangWartezeit));
                                fehler.println("Mac-Eingang: Zugang weiterhin abgelehnt (HTTP " + e.httpStatus()
                                        + "); Token-Datei und Scope «import» prüfen. Nächster Prüfversuch in "
                                        + zugangWartezeit.toMinutes() + " Minute(n).");
                                zugangWartezeit = aufZugangWarten(zugangWartezeit);
                            } else if (bisher != null) {
                                zugangsfehlerSchreiben(bisher.status(),
                                        uhr.instant().plus(Duration.ofMinutes(1)));
                                fehler.println("Mac-Eingang: Zugang konnte nicht geprüft werden; der angehaltene "
                                        + "Zustand bleibt bestehen. Nächster Prüfversuch in 1 Minute.");
                                kurzAufZugangWarten();
                            } else {
                                fehler.println("Mac-Eingang: Zugang konnte nicht geprüft werden; nächster "
                                        + "Prüfversuch in " + zugangWartezeit.toMinutes() + " Minute(n).");
                                zugangWartezeit = aufZugangWarten(zugangWartezeit);
                            }
                            continue;
                        } catch (IOException | TokenDatei.Ungueltig e) {
                            Zugangszustand bisher = zugangsfehlerLesen(wurzel, aus);
                            if (bisher != null) {
                                zugangsfehlerSchreiben(bisher.status(), uhr.instant().plus(zugangWartezeit));
                            }
                            fehler.println("Mac-Eingang: Token-Datei fehlt, ist leer oder ungültig; der Dienst wartet "
                                    + zugangWartezeit.toMinutes() + " Minute(n) bis zum nächsten Prüfversuch.");
                            zugangWartezeit = aufZugangWarten(zugangWartezeit);
                            continue;
                        }
                        if (tokenGeaendert) {
                            try {
                                zugangsfehlerEntfernen();
                            } catch (IOException e) {
                                Zugangszustand bisher = zugangsfehlerLesen(wurzel, aus);
                                if (bisher != null) {
                                    zugangsfehlerSchreiben(bisher.status(), uhr.instant().plus(zugangWartezeit));
                                }
                                fehler.println("Mac-Eingang: Zugang bestätigt, aber der angehaltene Zustand konnte "
                                        + "nicht entfernt werden. Nächster Prüfversuch in "
                                        + zugangWartezeit.toMinutes() + " Minute(n).");
                                zugangWartezeit = aufZugangWarten(zugangWartezeit);
                                continue;
                            }
                        }
                        zugangNeuLaden = false;
                    }
                    try {
                        scannen(uhr.instant());
                        angehaltenBeiLeeremEingangEntfernen();
                        warten.warten(TAKT);
                    } catch (TokenAbgelehntException e) {
                        zugangsfehlerSchreiben(e.status(), uhr.instant().plus(zugangWartezeit));
                        fehler.println("Mac-Eingang: Zugang abgelehnt (HTTP " + e.status()
                                + "); Token-Datei und Scope «import» prüfen; vor dem nächsten Prüfversuch wird die "
                                + "Datei neu gelesen. Nächster Prüfversuch in "
                                + zugangWartezeit.toMinutes() + " Minute(n).");
                        zugangNeuLaden = true;
                        zugangWartezeit = aufZugangWarten(zugangWartezeit);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
    }

    /**
     * Hierher gelangt der Dienst nur mit bestätigtem Zugang. Wartet keine Datei mehr, kommt kein Upload, der den
     * angehaltenen Zustand aufhebt. Der Abstand nach HTTP 403 beim Upload bleibt bestehen.
     */
    private void angehaltenBeiLeeremEingangEntfernen() throws IOException {
        if (zugangsfehlerLesen(wurzel, aus) == null || !dateien().isEmpty()) {
            return;
        }
        try {
            zugangsfehlerEntfernen();
            letzteWiederholung = null;
        } catch (IOException e) {
            if (!"ZUSTAND".equals(letzteWiederholung)) {
                fehler.println("Mac-Eingang: Zugang bestätigt, aber der angehaltene Zustand konnte nicht entfernt "
                        + "werden; der Dienst versucht es weiter.");
                letzteWiederholung = "ZUSTAND";
            }
        }
    }

    private Duration aufZugangWarten(Duration wartezeit) {
        try {
            warten.warten(wartezeit);
        } catch (InterruptedException unterbrechung) {
            Thread.currentThread().interrupt();
        }
        Duration naechste = wartezeit.multipliedBy(2);
        return naechste.compareTo(Duration.ofHours(1)) > 0 ? Duration.ofHours(1) : naechste;
    }

    void scannen(Instant jetzt) throws IOException, InterruptedException {
        List<Datei> dateien = dateien();
        Set<Path> aktuell = new HashSet<>();
        dateien.forEach(datei -> aktuell.add(datei.pfad()));
        beobachtet.keySet().retainAll(aktuell);
        kontingentWiederaufnahme.keySet().retainAll(aktuell);
        pruefsummenWiederaufnahme.keySet().retainAll(aktuell);
        endgueltigeErgebnisse.keySet().retainAll(aktuell);
        statusBereinigen(aktuell);
        for (Datei datei : dateien) {
            Beobachtung alte = beobachtet.get(datei.pfad());
            if (alte == null || alte.groesse() != datei.groesse() || !alte.geaendert().equals(datei.geaendert())
                    || jetzt.isBefore(alte.seit())) {
                beobachtet.put(datei.pfad(), new Beobachtung(datei.groesse(), datei.geaendert(), jetzt));
                pruefsummenWiederaufnahme.remove(datei.pfad());
                continue;
            }
            Instant wiederaufnahme = kontingentWiederaufnahme.get(datei.pfad());
            if (wiederaufnahme != null) {
                if (jetzt.isBefore(wiederaufnahme)) {
                    continue;
                }
                kontingentWiederaufnahme.remove(datei.pfad());
            }
            if (Duration.between(alte.seit(), jetzt)
                    .compareTo(Duration.ofSeconds(einstellungen.stabilitaetSekunden())) < 0) {
                continue;
            }
            Instant pruefsummenWiederaufnahmeAb = pruefsummenWiederaufnahme.get(datei.pfad());
            if (pruefsummenWiederaufnahmeAb != null) {
                if (jetzt.isBefore(pruefsummenWiederaufnahmeAb)) {
                    continue;
                }
                pruefsummenWiederaufnahme.remove(datei.pfad());
            }
            try {
                uebernehmen(datei, jetzt);
            } catch (TokenAbgelehntException e) {
                zugangsfehlerSchreiben(e.status(), uhr.instant().plus(zugangWartezeit));
                throw e;
            } catch (IOException e) {
                try {
                    voruebergehendFehlgeschlagen(datei, "DATEIFEHLER",
                            "Mac-Eingang: Eine Datei konnte nicht verarbeitet werden; sie bleibt liegen und "
                                    + "wird später erneut geprüft.");
                } catch (IOException statusFehler) {
                    fehler.println("Mac-Eingang: Eine Datei konnte nicht verarbeitet werden; sie bleibt liegen.");
                }
            }
        }
    }

    private List<Datei> dateien() throws IOException {
        List<Datei> dateien = new ArrayList<>();
        Files.walkFileTree(wurzel, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path ordner, BasicFileAttributes attribute) {
                if (!ordner.equals(wurzel) && ausgeschlossen(ordner)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) {
                if (attribute.isRegularFile() && !ausgeschlossen(datei) && !teilweise(datei)) {
                    dateien.add(new Datei(datei, attribute.size(), attribute.lastModifiedTime()));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path datei, IOException ursache) {
                fehler.println("Mac-Eingang: Eine Datei oder ein Ordner ist nicht lesbar; er bleibt unverändert.");
                return FileVisitResult.CONTINUE;
            }
        });
        dateien.sort(Comparator.comparing(datei -> datei.pfad().toString()));
        return dateien;
    }

    private boolean ausgeschlossen(Path pfad) {
        Path relativ = wurzel.relativize(pfad);
        for (Path teil : relativ) {
            String name = teil.toString();
            if (name.startsWith(".") || name.equals(HOCHGELADEN) || name.equals(FEHLER)) {
                return true;
            }
        }
        return false;
    }

    private static boolean teilweise(Path datei) {
        String name = datei.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.endsWith(".download") || name.endsWith(".crdownload") || name.endsWith(".part");
    }

    private void uebernehmen(Datei datei, Instant jetzt) throws IOException, InterruptedException {
        EndgueltigesErgebnis endgueltig = endgueltigeErgebnisse.get(datei.pfad());
        if (endgueltig != null) {
            // Eine sichtbar geänderte Datei wartet nicht auf den nächsten Verschiebeversuch
            if (jetzt.isBefore(endgueltig.wiederaufnahme()) && endgueltig.gleicheMetadaten(datei)) {
                return;
            }
            String sha256;
            try {
                sha256 = dateiPruefsumme.berechnen(datei.pfad());
            } catch (IOException | ArchivClient.ArchivFehler e) {
                pruefsummenWiederaufnahme.put(datei.pfad(), jetzt.plusSeconds(60));
                voruebergehendFehlgeschlagen(datei, "DATEIFEHLER",
                        "Mac-Eingang: Eine Datei konnte nicht geprüft werden; sie bleibt liegen und wird später "
                                + "erneut geprüft.");
                return;
            }
            if (endgueltig.sha256().equals(sha256)) {
                endgueltigesErgebnisVerschieben(datei, endgueltig.sha256(), endgueltig.art(),
                        endgueltig.grund(), jetzt);
                return;
            }
            endgueltigeErgebnisse.remove(datei.pfad());
        }
        Path arbeitsordner = wurzel.resolve(ARBEITSORDNER);
        try {
            Files.createDirectory(arbeitsordner);
        } catch (FileAlreadyExistsException e) {
            if (!Files.isDirectory(arbeitsordner, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Der Arbeitsordner für Eingangskopien ist ungültig.", e);
            }
        }
        Path kopie = Files.createTempFile(arbeitsordner, "mac-eingang-", ".upload");
        try {
            try {
                kopierer.kopieren(datei.pfad(), kopie);
            } catch (NoSuchFileException e) {
                geaendert(datei.pfad());
                return;
            }
            if (!gleicheFassung(datei, kopie)) {
                geaendert(datei.pfad());
                return;
            }
            uebernehmenKopie(datei, kopie, jetzt, dateiPruefsumme.berechnen(kopie));
        } finally {
            Files.deleteIfExists(kopie);
        }
    }

    private void uebernehmenKopie(Datei datei, Path kopie, Instant jetzt, String sha256)
            throws IOException, InterruptedException {
        Path relativ = wurzel.relativize(datei.pfad());
        String ordner = relativ.getNameCount() > 1 ? relativ.getName(0).toString() : "";
        String quelle = einstellungen.quellen().getOrDefault(ordner, STANDARD_QUELLE);
        String hinweis = ordner.isEmpty() ? "Mac-Eingang" : "Mac-Eingang; Ordner: " + OrdnerHinweis.sauber(ordner);
        String dateiname = OrdnerHinweis.sauber(datei.pfad().getFileName().toString());
        ArchivClient.Ergebnis ergebnis = client.sendenMitQuelleOhneKontingentwarten(kopie, dateiname, hinweis, quelle);
        if (ergebnis.status() == ArchivClient.Status.ABBRUCH
                && ("HTTP_401".equals(ergebnis.fehlercode()) || "HTTP_403".equals(ergebnis.fehlercode()))) {
            throw new TokenAbgelehntException("HTTP_401".equals(ergebnis.fehlercode()) ? 401 : 403);
        }
        if (ergebnis.status() == ArchivClient.Status.UEBERTRAGEN
                || ergebnis.status() == ArchivClient.Status.SCHON_VORHANDEN) {
            zugangsfehlerEntfernen();
            zugangWartezeit = Duration.ofMinutes(1);
        }
        if (!gleicheFassung(datei, kopie)) {
            geaendert(datei.pfad());
            return;
        }
        switch (ergebnis.status()) {
            case UEBERTRAGEN, SCHON_VORHANDEN -> endgueltigesErgebnisVerschieben(datei, sha256,
                    EndergebnisArt.UEBERNOMMEN, ergebnis.grund(), jetzt);
            case ABGELEHNT -> endgueltigesErgebnisVerschieben(datei, sha256,
                    EndergebnisArt.ABGELEHNT, ergebnis.grund(), jetzt);
            case ABBRUCH -> {
                if ("HTTP_429".equals(ergebnis.fehlercode())) {
                    Duration retry = ergebnis.retryAfter();
                    if (retry == null) {
                        retry = client.maxWartezeit();
                    }
                    Instant wiederaufnahme;
                    try {
                        wiederaufnahme = jetzt.plus(retry);
                    } catch (DateTimeException | ArithmeticException e) {
                        wiederaufnahme = Instant.MAX;
                    }
                    kontingentWiederaufnahme.put(datei.pfad(), wiederaufnahme);
                    voruebergehendFehlgeschlagen(datei, ergebnis.grund(),
                            "Mac-Eingang: Upload-Kontingent noch nicht freigegeben; Dateien bleiben liegen und werden "
                                    + "nach der Wartezeit erneut geprüft.");
                } else {
                    kontingentWiederaufnahme.remove(datei.pfad());
                    endgueltigesErgebnisVerschieben(datei, sha256, EndergebnisArt.ABGELEHNT,
                            ergebnis.grund(), jetzt);
                }
            }
            case WIEDERHOLEN -> voruebergehendFehlgeschlagen(datei, ergebnis.grund(),
                    "Mac-Eingang: Archiv nicht erreichbar oder Antwort nicht bestätigt; "
                            + "Dateien bleiben liegen und werden erneut versucht.");
        }
    }

    private void endgueltigesErgebnisVerschieben(Datei datei, String sha256, EndergebnisArt art,
                                                String grund, Instant jetzt) throws IOException {
        EndgueltigesErgebnis bisher = endgueltigeErgebnisse.get(datei.pfad());
        int fehlgeschlagen = bisher != null && bisher.sha256().equals(sha256)
                ? bisher.fehlgeschlageneVerschiebungen() : 0;
        try {
            if (art == EndergebnisArt.UEBERNOMMEN) {
                verschieben(datei.pfad(), wurzel.resolve(HOCHGELADEN).resolve(YearMonth.now(uhr).format(MONAT)),
                        verschieber);
            } else {
                nachFehlerVerschieben(datei.pfad(), grund, verschieber, notizSchreiber);
            }
        } catch (NotizSchreibenException e) {
            endgueltigeErgebnisse.remove(datei.pfad());
            kontingentWiederaufnahme.remove(datei.pfad());
            beobachtet.remove(datei.pfad());
            String dateiname = datei.pfad().getFileName().toString();
            String protokollGrund = grund.replace(dateiname, "[Datei]")
                    .replace(OrdnerHinweis.sauber(dateiname), "[Datei]");
            fehler.println("Mac-Eingang: Die Notiz zur abgelehnten Datei konnte nicht geschrieben werden. "
                    + "Ablehnungsgrund: " + protokollGrund);
            try {
                statusEntfernen(datei.pfad());
            } catch (IOException statusFehler) {
                fehler.println("Mac-Eingang: Der Status der verschobenen Datei konnte nicht bereinigt werden.");
            }
            letzteWiederholung = null;
            return;
        } catch (IOException e) {
            int versuche = fehlgeschlagen + 1;
            long sekunden = Math.min(3600, 5L << Math.min(versuche, 10));
            Instant wiederaufnahme;
            try {
                wiederaufnahme = jetzt.plusSeconds(sekunden);
            } catch (DateTimeException | ArithmeticException fehlerBeimPlanen) {
                wiederaufnahme = Instant.MAX;
            }
            endgueltigeErgebnisse.put(datei.pfad(),
                    new EndgueltigesErgebnis(sha256, art, grund, versuche, wiederaufnahme,
                            datei.groesse(), datei.geaendert()));
            voruebergehendFehlgeschlagen(datei, "VERSCHIEBEN", "Mac-Eingang: Das Archiv-Ergebnis ist endgültig, "
                    + "aber die Datei konnte nicht verschoben werden; sie bleibt liegen und wird mit wachsendem "
                    + "Abstand erneut verschoben.");
            return;
        }
        endgueltigeErgebnisse.remove(datei.pfad());
        statusEntfernen(datei.pfad());
        kontingentWiederaufnahme.remove(datei.pfad());
        aus.println(art == EndergebnisArt.ABGELEHNT
                ? "Mac-Eingang: Datei abgelehnt und nach «fehler» verschoben."
                : "Mac-Eingang: Datei übernommen oder bereits vorhanden.");
        letzteWiederholung = null;
        beobachtet.remove(datei.pfad());
    }

    private void voruebergehendFehlgeschlagen(Datei datei, String grund, String meldung) throws IOException {
        Path status = statusordner();
        Files.writeString(status.resolve(statusName(datei.pfad())), "", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        if (!grund.equals(letzteWiederholung)) {
            fehler.println(meldung);
            letzteWiederholung = grund;
        }
    }

    private Path statusordner() throws IOException {
        Path ordner = wurzel.resolve(STATUSORDNER);
        try {
            Files.createDirectory(ordner);
        } catch (FileAlreadyExistsException e) {
            if (!Files.isDirectory(ordner, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Der Statusordner ist ungültig.", e);
            }
        }
        return ordner;
    }

    private void zugangsfehlerSchreiben(int status, Instant naechsterVersuch) {
        try {
            Files.writeString(statusordner().resolve(PAUSIERT),
                    status + System.lineSeparator() + naechsterVersuch + System.lineSeparator(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            fehler.println("Mac-Eingang: Der angehaltene Zustand konnte nicht gespeichert werden.");
        }
    }

    private void zugangsfehlerEntfernen() throws IOException {
        Path zustand = wurzel.resolve(STATUSORDNER).resolve(PAUSIERT);
        if (Files.exists(zustand, LinkOption.NOFOLLOW_LINKS)) {
            Files.delete(zustand);
        }
    }

    private static Zugangszustand zugangsfehlerLesen(Path wurzel, PrintWriter aus) {
        Path zustand = wurzel.resolve(STATUSORDNER).resolve(PAUSIERT);
        if (!Files.isRegularFile(zustand, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            String[] zeilen = Files.readString(zustand, StandardCharsets.UTF_8).strip().split("\\R", 2);
            int status = switch (zeilen[0]) {
                case "401" -> 401;
                case "403" -> 403;
                default -> -1;
            };
            if (status == -1) {
                return null;
            }
            Instant naechsterVersuch = null;
            if (zeilen.length == 2) {
                try {
                    naechsterVersuch = Instant.parse(zeilen[1].strip());
                } catch (DateTimeException e) {
                    aus.println("Nächster Zugangsversuch nicht lesbar.");
                }
            }
            return new Zugangszustand(status, naechsterVersuch);
        } catch (IOException e) {
            aus.println("Angehaltene Meldung nicht lesbar.");
            return null;
        }
    }

    private void arbeitskopienBereinigen() throws IOException {
        Path ordner = wurzel.resolve(ARBEITSORDNER);
        if (!Files.exists(ordner, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(ordner, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Der Arbeitsordner für Eingangskopien ist ungültig.");
        }
        try (var eintraege = Files.list(ordner)) {
            for (Path eintrag : eintraege.toList()) {
                String name = eintrag.getFileName().toString();
                if (name.startsWith("mac-eingang-") && name.endsWith(".upload")
                        && Files.isRegularFile(eintrag, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.delete(eintrag);
                    } catch (IOException e) {
                        fehler.println("Mac-Eingang: Eine Arbeitskopie konnte nicht bereinigt werden; "
                                + "der Dienst läuft weiter.");
                    }
                }
            }
        }
    }

    private static boolean dienstLaeuft(Path wurzel, PrintWriter aus) {
        Path status = wurzel.resolve(STATUSORDNER).resolve(LAEUFT);
        if (!Files.isRegularFile(status, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try (FileChannel kanal = FileChannel.open(status, StandardOpenOption.READ, StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
            try (FileLock sperre = kanal.tryLock()) {
                return sperre == null;
            } catch (OverlappingFileLockException e) {
                return true;
            }
        } catch (IOException e) {
            aus.println("Laufstatus nicht lesbar.");
            return false;
        }
    }

    private void statusEntfernen(Path datei) throws IOException {
        Path ordner = wurzel.resolve(STATUSORDNER);
        if (Files.exists(ordner, LinkOption.NOFOLLOW_LINKS)) {
            Files.deleteIfExists(statusordner().resolve(statusName(datei)));
        }
    }

    private void statusBereinigen(Set<Path> aktuell) throws IOException {
        Path ordner = wurzel.resolve(STATUSORDNER);
        if (!Files.exists(ordner, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        Set<String> namen = new HashSet<>();
        aktuell.forEach(datei -> namen.add(statusName(datei)));
        try (var eintraege = Files.list(statusordner())) {
            for (Path eintrag : eintraege.toList()) {
                String name = eintrag.getFileName().toString();
                if (name.matches("[0-9a-f]{64}") && !namen.contains(name)) {
                    Files.delete(eintrag);
                }
            }
        }
    }

    private static String statusName(Path datei) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(datei.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 wird von der Laufzeit nicht unterstützt", e);
        }
    }

    private static boolean gleicheFassung(Datei datei, Path kopie) throws IOException {
        if (!Files.isRegularFile(datei.pfad(), LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(kopie, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        BasicFileAttributes aktuell;
        try {
            aktuell = Files.readAttributes(datei.pfad(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException e) {
            return false;
        }
        if (aktuell.size() != datei.groesse() || !aktuell.lastModifiedTime().equals(datei.geaendert())) {
            return false;
        }
        try {
            return Files.mismatch(datei.pfad(), kopie) == -1;
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    private void geaendert(Path datei) {
        beobachtet.remove(datei);
        fehler.println("Mac-Eingang: Datei änderte sich während der Übertragung; sie bleibt liegen und wird neu geprüft.");
    }

    private static void verschieben(Path datei, Path ordner, DateiVerschieber verschieber) throws IOException {
        Files.createDirectories(ordner);
        String name = datei.getFileName().toString();
        long suffix = 0;
        while (true) {
            Path ziel = ordner.resolve(nameMitSuffix(name, suffix));
            try {
                verschieber.verschieben(datei, ziel);
                return;
            } catch (FileAlreadyExistsException e) {
                suffix++;
            }
        }
    }

    private static void nachFehlerVerschieben(Path datei, String grund, DateiVerschieber verschieber,
                                              NotizSchreiber notizSchreiber)
            throws IOException {
        Path ordner = datei.getParent().resolve(FEHLER);
        Files.createDirectories(ordner);
        String name = datei.getFileName().toString();
        long suffix = 0;
        while (true) {
            String zielName = nameMitSuffix(name, suffix);
            Path ziel = ordner.resolve(zielName);
            Path notiz = ordner.resolve(zielName + ".grund.txt");
            if (Files.exists(ziel, LinkOption.NOFOLLOW_LINKS) || Files.exists(notiz, LinkOption.NOFOLLOW_LINKS)) {
                suffix++;
                continue;
            }
            try {
                verschieber.verschieben(datei, ziel);
            } catch (FileAlreadyExistsException e) {
                suffix++;
                continue;
            }
            try {
                notizSchreiber.schreiben(notiz, grund);
            } catch (IOException e) {
                throw new NotizSchreibenException(e);
            }
            return;
        }
    }

    private static void notizSchreiben(Path datei, String grund) throws IOException {
        Files.writeString(datei, grund + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private static String nameMitSuffix(String name, long suffix) {
        if (suffix == 0) {
            return name;
        }
        int punkt = name.lastIndexOf('.');
        if (punkt <= 0) {
            return name + " (" + suffix + ")";
        }
        return name.substring(0, punkt) + " (" + suffix + ")" + name.substring(punkt);
    }

    private static String plist(Path java, Path jar, Path wurzel, Path tokenDatei, String archiv,
                                Path protokollOrdner) {
        List<String> argumente = List.of(java.toString(), "-jar", jar.toString(), "eingang", "starten",
                "--ordner", wurzel.toString(), "--token-datei", tokenDatei.toString(), "--archiv", archiv);
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
                <plist version="1.0">
                <dict>
                  <key>Label</key>
                  <string>ch.urinet.archiv-eingang</string>
                  <key>ProgramArguments</key>
                  <array>
                """);
        argumente.forEach(argument -> xml.append("    <string>").append(xml(argument)).append("</string>\n"));
        xml.append("""
                  </array>
                  <key>RunAtLoad</key>
                  <true/>
                  <key>KeepAlive</key>
                  <dict>
                    <key>SuccessfulExit</key>
                    <false/>
                  </dict>
                  <key>ThrottleInterval</key>
                  <integer>30</integer>
                  <key>StandardOutPath</key>
                """);
        xml.append("  <string>").append(xml(protokollOrdner.resolve("urinet-archiv-eingang.log").toString()))
                .append("</string>\n");
        xml.append("""
                  <key>StandardErrorPath</key>
                """);
        xml.append("  <string>").append(xml(protokollOrdner.resolve("urinet-archiv-eingang-fehler.log").toString()))
                .append("""
                </string>
                </dict>
                </plist>
                """);
        return xml.toString();
    }

    private static String xml(String wert) {
        return wert.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
