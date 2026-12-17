package ch.urinet.archiv.driveimport;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

/**
 * Unterbefehl {@code vorschlaege} (Spec 09, Requirement 17.8 bis 17.10; Aufgabe 29.14): lädt aus einem Ordner jedes
 * Original mit zugehöriger Vorschlagsdatei {@code <Dateiname>.vorschlag.json} hoch. Originale ohne Vorschlagsdatei und
 * verwaiste Vorschlagsdateien werden gezählt und übersprungen. Das Werkzeug löscht und verschiebt nichts und legt
 * keine temporären Dateien an. Ausgaben nennen nur laufende Nummer, Status und Fehlercode; die Zuordnung der Nummer
 * zur Datei steht in einer lokalen Protokolldatei mit Rechten 600.
 */
@Command(name = "vorschlaege", mixinStandardHelpOptions = true,
        description = "Lädt Originale mit lokal vorbereiteten Vorschlagsdateien hoch (nicht rekursiv).",
        exitCodeListHeading = "%nExit-Codes:%n",
        exitCodeList = {"0:alles übertragen, schon vorhanden oder übersprungen",
                "1:mindestens ein Vorschlag ungültig oder abgelehnt, oder Zähler weichen ab",
                "2:Aufruf, Token-Datei oder Protokolldatei ungültig", "3:Lauf abgebrochen",
                "4:Upload-Grenze erreicht", "5:Annahme des Vorschlags nicht bestätigt"})
final class VorschlaegeBefehl implements Callable<Integer> {

    static final String HINWEIS = "Lokal vorbereitet";
    private static final Set<PosixFilePermission> RECHTE_600 =
            Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

    @ParentCommand
    private DriveImport driveImport;

    @Parameters(index = "0", paramLabel = "ORDNER", description = "Ordner mit Originalen und Vorschlagsdateien")
    Path ordner;

    @Option(names = {"-n", "--trockenlauf"},
            description = "Prüfen und zählen, nichts hochladen; die Prüfsummen werden beim Archiv abgefragt")
    boolean trockenlauf;

    @Option(names = "--quelle", paramLabel = "CODE", defaultValue = "drive",
            description = "Quelle im Register (Standard: ${DEFAULT-VALUE})")
    String quelle;

    @Option(names = "--archiv", paramLabel = "URL", defaultValue = DriveImport.STANDARD_ARCHIV,
            description = "Adresse des Archivs (Standard: ${DEFAULT-VALUE}); http nur für localhost")
    String archiv;

    @Option(names = "--token-datei", paramLabel = "DATEI", description = "Datei mit dem API-Token (Rechte 600)")
    Path tokenDatei;

    @Option(names = "--protokoll", paramLabel = "DATEI",
            description = "Protokolldatei mit Nummer und Dateiname (Rechte 600, wird fortgeschrieben); "
                    + "Standard: ~/.config/urinet-archiv/vorschlaege.protokoll")
    Path protokoll;

    private record Eintrag(int nummer, String name, Path original, Path vorschlag, String status, String code) {
    }

    /** Vorbereitung eines Eintrags: entweder Endstatus mit Code, oder bereit zum Hochladen. */
    private record Vorbereitet(String status, String code, String sha256, byte[] vorschlag) {
        boolean bereit() {
            return status == null;
        }
    }

    /** Protokolldatei: je Zeile Nummer, Status, Fehlercode und der bereinigte Dateiname. */
    private static final class Protokoll implements AutoCloseable {
        private final BufferedWriter aus;
        private final Path pfad;

        private Protokoll(BufferedWriter aus, Path pfad) {
            this.aus = aus;
            this.pfad = pfad;
        }

        static Protokoll oeffnen(Path angegeben) throws IOException {
            Path datei = angegeben.toAbsolutePath().normalize();
            Files.createDirectories(datei.getParent());
            try {
                Files.createFile(datei, PosixFilePermissions.asFileAttribute(RECHTE_600));
            } catch (FileAlreadyExistsException e) {
                // vorhandene Datei wird unten geprüft und fortgeschrieben
            }
            PosixFileAttributes attribute = Files.readAttributes(datei, PosixFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            String benutzer = System.getProperty("user.name");
            if (!attribute.isRegularFile() || benutzer != null && !benutzer.equals(attribute.owner().getName())) {
                throw new IOException("keine gewöhnliche Datei des angemeldeten Benutzers");
            }
            if (attribute.size() > 0) {
                try (var leser = Files.newBufferedReader(datei, StandardCharsets.UTF_8)) {
                    if (!leser.readLine().startsWith("# Lauf ")) {
                        throw new IOException("keine Protokolldatei");
                    }
                }
            }
            if (!attribute.permissions().equals(RECHTE_600)) {
                Files.setPosixFilePermissions(datei, RECHTE_600);
            }
            return new Protokoll(Files.newBufferedWriter(datei, StandardCharsets.UTF_8, StandardOpenOption.APPEND,
                    LinkOption.NOFOLLOW_LINKS), datei);
        }

        void kopf(boolean trockenlauf) throws IOException {
            aus.write("# Lauf " + Instant.now() + (trockenlauf ? " Trockenlauf" : " Import") + "\n");
            aus.flush();
        }

        void zeile(Eintrag eintrag, String status, String code) throws IOException {
            aus.write(nummer(eintrag) + "\t" + status + "\t" + (code == null ? "-" : code) + "\t"
                    + OrdnerHinweis.sauber(eintrag.name()) + "\n");
            aus.flush();
        }

        @Override
        public void close() throws IOException {
            aus.close();
        }
    }

    private static String nummer(Eintrag eintrag) {
        return String.format("%04d", eintrag.nummer());
    }

    @Override
    public Integer call() throws InterruptedException {
        DriveImport werkzeug = driveImport;
        var fehler = werkzeug.fehlerausgabe();
        var aus = werkzeug.ausgabe();
        if (werkzeug.hatHauptoptionen()) {
            fehler.println("Optionen und Ordner bitte nach «vorschlaege» angeben.");
            return DriveImport.UNGUELTIG;
        }
        URI ziel = DriveImport.archivAdresse(archiv, fehler);
        if (ziel == null) {
            return DriveImport.UNGUELTIG;
        }
        if (quelle == null || !DriveImport.QUELLENCODE.matcher(quelle).matches()) {
            fehler.println("Quellcode ungültig. Bitte einen Code aus dem Quellenregister angeben.");
            return DriveImport.UNGUELTIG;
        }
        Path wurzel;
        try {
            wurzel = ordner.toRealPath();
        } catch (IOException e) {
            fehler.println("Der Ordner wurde nicht gefunden oder ist nicht lesbar.");
            return DriveImport.UNGUELTIG;
        }
        if (!Files.isDirectory(wurzel)) {
            fehler.println("Der angegebene Pfad ist kein Ordner.");
            return DriveImport.UNGUELTIG;
        }
        String home = System.getProperty("user.home");
        ArchivClient client;
        try {
            client = new ArchivClient(ziel, TokenDatei.lesen(TokenDatei.pfad(tokenDatei, werkzeug.umgebung(), home)),
                    werkzeug.warten());
        } catch (TokenDatei.Ungueltig e) {
            fehler.println(e.getMessage());
            return DriveImport.UNGUELTIG;
        }
        Path protokollPfad = protokoll != null ? protokoll
                : Path.of(home, ".config", "urinet-archiv", "vorschlaege.protokoll");
        List<Eintrag> eintraege;
        try {
            eintraege = einlesen(wurzel, protokollPfad.toAbsolutePath().normalize());
        } catch (IOException | java.io.UncheckedIOException | SecurityException e) {
            fehler.println("Der Ordner konnte nicht gelesen werden. Bitte die Leserechte prüfen.");
            return DriveImport.UNGUELTIG;
        }
        try (Protokoll log = Protokoll.oeffnen(protokollPfad)) {
            return lauf(werkzeug, client, eintraege, log, ziel);
        } catch (IOException | UnsupportedOperationException e) {
            fehler.println("Die Protokolldatei konnte nicht angelegt oder geschrieben werden (Rechte 600 nötig).");
            return DriveImport.UNGUELTIG;
        }
    }

    private Integer lauf(DriveImport werkzeug, ArchivClient client, List<Eintrag> eintraege, Protokoll log, URI ziel)
            throws IOException, InterruptedException {
        var aus = werkzeug.ausgabe();
        var fehler = werkzeug.fehlerausgabe();
        log.kopf(trockenlauf);
        Bericht bericht = new Bericht(trockenlauf, false, eintraege.size());
        Map<String, Integer> zaehler = new TreeMap<>();

        Map<Integer, Vorbereitet> vorab = new LinkedHashMap<>();
        Set<String> vorhanden = new HashSet<>();
        List<String> pruefsummen = new ArrayList<>();
        for (Eintrag eintrag : eintraege) {
            Vorbereitet v = vorbereiten(eintrag);
            vorab.put(eintrag.nummer(), new Vorbereitet(v.status(), v.code(), v.sha256(), null));
            if (v.bereit()) {
                pruefsummen.add(v.sha256());
            }
        }
        try {
            for (int i = 0; i < pruefsummen.size(); i += 1000) {
                vorhanden.addAll(client.pruefsummenAbfragen(
                        List.copyOf(pruefsummen.subList(i, Math.min(i + 1000, pruefsummen.size())))));
            }
        } catch (ArchivClient.ArchivFehler e) {
            fehler.println(e.getMessage());
            return DriveImport.ABGELEHNT;
        }
        String quelllauf;
        try {
            quelllauf = client.quelllaufStarten(quelle, trockenlauf);
        } catch (ArchivClient.ArchivFehler e) {
            if (e.httpStatus() == 404) {
                fehler.println("Quelle «" + quelle + "» beim Start des Quelllaufs nicht gefunden (HTTP 404). "
                        + "Bitte die Quelle im Quellenregister anlegen oder eine vorhandene Quelle mit --quelle angeben.");
            } else {
                fehler.println(e.getMessage());
            }
            return DriveImport.ABGELEHNT;
        }
        aus.println((trockenlauf ? "Trockenlauf" : "Upload nach " + ziel) + ": " + eintraege.size()
                + " Einträge (Quelle: " + quelle + ")");

        String abbruch = null;
        int exitCode = DriveImport.ABGEBROCHEN;
        Set<String> lokal = new HashSet<>();
        LaufAbschluss abschluss = new LaufAbschluss(client, quelllauf, bericht, trockenlauf, werkzeug);
        Thread shutdown = new Thread(abschluss::beiBeenden, "vorschlaege-abschluss");
        Runtime.getRuntime().addShutdownHook(shutdown);
        boolean unterbrochen = false;
        boolean fertig = false;
        try {
            for (Eintrag eintrag : eintraege) {
                synchronized (abschluss) {
                    if (abschluss.beenden) {
                        break;
                    }
                    String status;
                    String code = null;
                    if (abbruch != null) {
                        status = "ABGEBROCHEN";
                        code = abbruch;
                        bericht.uebersprungen(nummer(eintrag), status);
                    } else {
                        Vorbereitet v = trockenlauf ? vorab.get(eintrag.nummer()) : vorbereiten(eintrag);
                        if (!v.bereit()) {
                            status = v.status();
                            code = v.code();
                            bericht.uebersprungen(nummer(eintrag), status);
                        } else if (vorhanden.contains(v.sha256()) || lokal.contains(v.sha256())) {
                            status = "SCHON_VORHANDEN";
                            if (trockenlauf) {
                                bericht.schonVorhanden();
                            } else {
                                bericht.uebersprungen(nummer(eintrag), status);
                            }
                        } else if (trockenlauf) {
                            lokal.add(v.sha256());
                            status = "WUERDE_UEBERTRAGEN";
                            bericht.uebertragen();
                        } else {
                            ArchivClient.Ergebnis ergebnis = client.sendenMitVorschlag(eintrag.original(),
                                    OrdnerHinweis.sauber(eintrag.name()), HINWEIS, quelllauf, v.vorschlag());
                            code = ergebnis.fehlercode();
                            switch (ergebnis.status()) {
                                case UEBERTRAGEN -> {
                                    status = "UEBERTRAGEN";
                                    bericht.uebertragen();
                                    lokal.add(v.sha256());
                                    if ("VORSCHLAG_NICHT_BESTAETIGT".equals(code)) {
                                        abbruch = code;
                                        exitCode = DriveImport.VORSCHLAG_NICHT_BESTAETIGT;
                                    }
                                }
                                case SCHON_VORHANDEN -> {
                                    status = "SCHON_VORHANDEN";
                                    bericht.schonVorhanden();
                                    lokal.add(v.sha256());
                                }
                                case ABGELEHNT -> {
                                    if ("DATEI_NICHT_LESBAR".equals(code) || "DATEINAME_UNGUELTIG".equals(code)) {
                                        status = "ORIGINAL_NICHT_LESBAR";
                                        bericht.uebersprungen(nummer(eintrag), code);
                                    } else {
                                        status = "ABGELEHNT";
                                        bericht.abgelehnt(nummer(eintrag), String.valueOf(code));
                                    }
                                }
                                default -> {
                                    status = "ABGEBROCHEN";
                                    abbruch = code == null ? "ABBRUCH" : code;
                                    bericht.uebersprungen(nummer(eintrag), abbruch);
                                    if ("HTTP_429".equals(code)) {
                                        exitCode = DriveImport.KONTINGENT_ERREICHT;
                                        fehler.println(ergebnis.retryAfter() == null
                                                ? "Upload-Grenze erreicht. Das Archiv hat keine Wartezeit angegeben."
                                                : "Upload-Grenze erreicht. Bitte mindestens "
                                                        + ergebnis.retryAfter().toSeconds() + " Sekunden warten.");
                                    }
                                }
                            }
                        }
                    }
                    zaehler.merge(status, 1, Integer::sum);
                    log.zeile(eintrag, status, code);
                    aus.println(nummer(eintrag) + " " + status + (code == null ? "" : " " + code));
                }
            }
            fertig = true;
        } catch (InterruptedException e) {
            unterbrochen = true;
            abbruch = "UNTERBROCHEN";
            exitCode = DriveImport.ABGEBROCHEN;
        } catch (IOException e) {
            abbruch = "PROTOKOLLFEHLER";
            exitCode = DriveImport.ABGEBROCHEN;
            fehler.println("Die Protokolldatei konnte nicht geschrieben werden.");
        } finally {
            boolean interrupt = Thread.interrupted();
            synchronized (abschluss) {
                abschluss.abschliessen(!fertig || abbruch != null || unterbrochen || abschluss.beenden);
            }
            try {
                Runtime.getRuntime().removeShutdownHook(shutdown);
            } catch (IllegalStateException e) {
                // Die JVM wird bereits beendet.
            }
            if (interrupt || unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
        zusammenfassung(aus, bericht, zaehler, log.pfad);
        if ("VORSCHLAG_NICHT_BESTAETIGT".equals(abbruch)) {
            fehler.println("Annahme des Vorschlags nicht bestätigt. Erst nach Deploy von 29.12 verwenden; "
                    + "das angelegte Dokument im Archiv prüfen.");
        }
        ArchivClient.QuelllaufZaehler server = abschluss.server;
        if (server == null) {
            if (abschluss.bereitsAbgeschlossen) {
                fehler.println("Der Quelllauf ist bereits abgeschlossen; ein Zählerabgleich ist nicht möglich.");
                return abbruch == null ? DriveImport.ABGELEHNT : exitCode;
            }
            return DriveImport.ABGEBROCHEN;
        }
        aus.println("Serverzähler: gefunden " + server.gefunden() + ", neu " + server.neu()
                + ", Dublette nach Prüfsumme " + server.dublettePruefsumme() + ", übersprungen "
                + server.uebersprungen() + ", Fehler " + server.fehler());
        boolean serverStimmt = server.gefunden() == bericht.gefunden() && server.neu() == bericht.anzahlUebertragen()
                && server.dublettePruefsumme() == bericht.anzahlSchonVorhanden()
                && server.uebersprungen() == bericht.uebersprungen() && server.fehler() == bericht.abgelehnt();
        if (abbruch != null) {
            fehler.println("Lauf abgebrochen (" + abbruch + "); der Ordner kann erneut verarbeitet werden.");
            if (!serverStimmt) {
                fehler.println("Die Zähler des Archivs weichen von den lokalen Zählern ab.");
            }
            return exitCode;
        }

        if (!serverStimmt) {
            fehler.println("Die Zähler des Archivs weichen von den lokalen Zählern ab.");
        }
        boolean ungueltig = zaehler.containsKey("VORSCHLAG_UNGUELTIG") || zaehler.containsKey("ORIGINAL_NICHT_LESBAR");
        return bericht.abgelehnt() > 0 || ungueltig || !serverStimmt ? DriveImport.ABGELEHNT : DriveImport.OK;
    }

    private static final class LaufAbschluss {
        private final ArchivClient client;
        private final String id;
        private final Bericht bericht;
        private final boolean trocken;
        private final DriveImport werkzeug;
        private final Thread laufThread;
        private final Object steuerung = new Object();
        private volatile boolean beenden;
        private boolean abschlussLaeuft;
        private boolean abgeschlossen;
        private boolean bereitsAbgeschlossen;
        private ArchivClient.QuelllaufZaehler server;

        LaufAbschluss(ArchivClient client, String id, Bericht bericht, boolean trocken, DriveImport werkzeug) {
            this.client = client;
            this.id = id;
            this.bericht = bericht;
            this.trocken = trocken;
            this.werkzeug = werkzeug;
            this.laufThread = Thread.currentThread();
        }

        void beiBeenden() {
            synchronized (steuerung) {
                beenden = true;
                if (!abschlussLaeuft) {
                    laufThread.interrupt();
                }
            }
            synchronized (this) {
                abschliessen(true);
            }
        }

        void abschliessen(boolean abgebrochen) {
            if (abgeschlossen) {
                return;
            }
            abgeschlossen = true;
            boolean unterbrochen;
            synchronized (steuerung) {
                abschlussLaeuft = true;
                unterbrochen = Thread.interrupted();
            }
            while (bericht.anzahlUebertragen() + bericht.anzahlSchonVorhanden()
                    + bericht.uebersprungen() + bericht.abgelehnt() < bericht.gefunden()) {
                bericht.uebersprungen("-", "ABGEBROCHEN");
            }
            werkzeug.ausgabe().println("Quelllauf: " + id);
            werkzeug.ausgabe().flush();
            try {
                server = client.quelllaufAbschliessenMitWiederholung(id, bericht, trocken, abgebrochen);
            } catch (ArchivClient.LaufBereitsAbgeschlossen e) {
                bereitsAbgeschlossen = true;
            } catch (ArchivClient.ArchivFehler e) {
                werkzeug.fehlerausgabe().println("Quelllauf " + id + " konnte nicht abgeschlossen werden. "
                        + "Bitte den Lauf im Archiv abschliessen, bevor erneut gestartet wird.");
                werkzeug.fehlerausgabe().flush();
            } finally {
                if (unterbrochen) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static void zusammenfassung(java.io.PrintWriter aus, Bericht bericht, Map<String, Integer> zaehler,
                                        Path protokoll) {
        aus.println();
        aus.println("Gefunden: " + bericht.gefunden());
        zaehler.forEach((status, anzahl) -> aus.println("  " + status + ": " + anzahl));
        aus.println("Kontrolle: " + bericht.gefunden() + " = " + bericht.anzahlUebertragen() + " + "
                + bericht.anzahlSchonVorhanden() + " + " + bericht.uebersprungen() + " + " + bericht.abgelehnt()
                + (bericht.gehtAuf() ? " (geht auf)" : " (GEHT NICHT AUF)"));
        aus.println("Protokoll: " + protokoll);
        aus.flush();
    }

    /** Prüft einen Eintrag; Originale ohne gültigen Vorschlag werden nie zum Hochladen vorgesehen. */
    private Vorbereitet vorbereiten(Eintrag eintrag) {
        if (eintrag.status() != null) {
            return new Vorbereitet(eintrag.status(), eintrag.code(), null, null);
        }
        String sha256;
        try {
            sha256 = ArchivClient.sha256(eintrag.original());
        } catch (ArchivClient.ArchivFehler e) {
            return new Vorbereitet("ORIGINAL_NICHT_LESBAR", null, null, null);
        }
        VorschlagDatei.Pruefung pruefung = VorschlagDatei.pruefen(eintrag.vorschlag(), sha256);
        if (!pruefung.gueltig()) {
            return new Vorbereitet("VORSCHLAG_UNGUELTIG", pruefung.fehlercode(), null, null);
        }
        return new Vorbereitet(null, null, sha256, pruefung.inhalt());
    }

    /** Liest den Ordner (nicht rekursiv) und ordnet Originale, Vorschlagsdateien und Waisen nach Dateiname. */
    private static List<Eintrag> einlesen(Path wurzel, Path protokoll) throws IOException {
        Map<String, Path> originale = new TreeMap<>();
        Map<String, Path> vorschlaege = new TreeMap<>();
        Map<String, String> sonderfaelle = new TreeMap<>();
        try (Stream<Path> dateien = Files.list(wurzel)) {
            for (Path pfad : (Iterable<Path>) dateien::iterator) {
                String name = pfad.getFileName().toString();
                if (Files.isDirectory(pfad, LinkOption.NOFOLLOW_LINKS) || pfad.equals(protokoll)
                        || sameFile(pfad, protokoll)) {
                    continue;
                }
                if (!Files.isRegularFile(pfad, LinkOption.NOFOLLOW_LINKS)) {
                    sonderfaelle.put(name, "NICHT_REGULAER");
                } else if (VorschlagDatei.istVorschlag(name)) {
                    vorschlaege.put(VorschlagDatei.originalName(name), pfad);
                } else {
                    originale.put(name, pfad);
                }
            }
        }
        Set<String> alle = new HashSet<>(originale.keySet());
        alle.addAll(vorschlaege.keySet());
        alle.addAll(sonderfaelle.keySet());
        List<String> namen = new ArrayList<>(alle);
        java.util.Collections.sort(namen);
        List<Eintrag> ergebnis = new ArrayList<>();
        int nummer = 1;
        for (String name : namen) {
            Path original = originale.get(name);
            Path vorschlag = vorschlaege.get(name);
            String status = null;
            String code = null;
            if (sonderfaelle.containsKey(name)) {
                status = "UEBERSPRUNGEN";
                code = sonderfaelle.get(name);
            } else if (original == null) {
                status = "VERWAIST";
            } else if (vorschlag == null) {
                status = "OHNE_VORSCHLAG";
            } else if (Einordnung.von(name).weg() != Einordnung.Weg.SENDEN) {
                status = "UEBERSPRUNGEN";
                code = "NICHT_UEBERNOMMEN";
            }
            ergebnis.add(new Eintrag(nummer++, original == null && vorschlag != null && status.equals("VERWAIST")
                    ? name + VorschlagDatei.ENDUNG : name, original, vorschlag, status, code));
        }
        return ergebnis;
    }

    private static boolean sameFile(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return false;
        }
    }
}
