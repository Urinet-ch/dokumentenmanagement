package ch.urinet.archiv.driveimport;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import picocli.CommandLine.Model.CommandSpec;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.regex.Pattern;

/**
 * Einmaliger Import des Google-Drive-Altbestands (Spec 01, Requirement 12; Aufgabe 4.8). Liest einen lokalen Ordner
 * (Google Drive für Desktop) rekursiv, ohne symbolischen Links zu folgen, und lädt jede Datei mit ihrem Ordnerpfad als
 * {@code hinweis} über {@code POST /api/v1/dokumente} hoch. Das Archiv behandelt sie wie jeden Upload: Eingangskorb,
 * nie direkt archiviert (Req 12.8). Exit-Codes: 0 alles übertragen oder schon vorhanden, 1 mindestens eine Datei
 * abgelehnt, 2 Aufruf oder Token-Datei ungültig, 3 Lauf abgebrochen, 4 Upload-Kontingent ausserhalb der Warteobergrenze.
 */
@Command(name = "drive-import", version = "drive-import 1.0.0", sortOptions = false, synopsisHeading = "Aufruf: ",
        subcommands = {EingangBefehl.class, VorschlaegeBefehl.class},
        description = {"Lädt einen lokalen Ordner (Google Drive für Desktop) rekursiv ins UriNet Archiv.",
                "Jede Datei kommt mit ihrem Ordnerpfad als Hinweis in den Eingangskorb."},
        exitCodeListHeading = "%nExit-Codes:%n",
        exitCodeList = {"0:alles übertragen oder schon vorhanden", "1:mindestens eine Datei abgelehnt",
                "2:Aufruf oder Token-Datei ungültig", "3:Lauf abgebrochen (Token abgelehnt)",
                "4:Upload-Kontingent ausserhalb der Warteobergrenze"})
public final class DriveImport implements Callable<Integer> {

    interface ShutdownHooks {
        void hinzufuegen(Thread hook);

        void entfernen(Thread hook);
    }

    private static final ShutdownHooks JVM_SHUTDOWN_HOOKS = new ShutdownHooks() {
        @Override
        public void hinzufuegen(Thread hook) {
            Runtime.getRuntime().addShutdownHook(hook);
        }

        @Override
        public void entfernen(Thread hook) {
            Runtime.getRuntime().removeShutdownHook(hook);
        }
    };

    @FunctionalInterface
    public interface Warten {
        void warten(Duration dauer) throws InterruptedException;
    }

    public static final int OK = 0;
    public static final int ABGELEHNT = 1;
    public static final int UNGUELTIG = 2;
    public static final int ABGEBROCHEN = 3;
    public static final int KONTINGENT_ERREICHT = 4;
    public static final int VORSCHLAG_NICHT_BESTAETIGT = 5;
    static final String STANDARD_ARCHIV = "https://archiv.apps.urinet.ch";
    private static final Set<String> LOKAL = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final Pattern ART_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");
    private static final Pattern KLASSIFIKATIONSCODE = Pattern.compile("^[a-z][a-z0-9_]{0,39}$");
    static final Pattern QUELLENCODE = Pattern.compile("^[a-z0-9][a-z0-9-]{0,39}$");

    @Parameters(index = "0", arity = "0..1", paramLabel = "ORDNER",
            description = "Startordner, z. B. «~/Google Drive/UriNet»")
    Path ordner;

    @Option(names = {"-n", "--trockenlauf"},
            description = "Prüfsummen im Archiv abfragen und Zähler als Trockenlauf speichern; nichts übertragen")
    boolean trockenlauf;

    @Option(names = "--quelle", paramLabel = "CODE", defaultValue = "drive",
            description = "Quelle im Register (Standard: drive)")
    String quelle;

    @Option(names = "--altbestand",
            description = "VHF/GSK-Altbestand: Reihenordner als Dokumentart und Jahr/Ausgabe aus Pfad und Dateiname")
    boolean altbestand;

    @Option(names = "--archiv", paramLabel = "URL", defaultValue = STANDARD_ARCHIV,
            description = "Adresse des Archivs (Standard: ${DEFAULT-VALUE}); http nur für localhost")
    String archiv;

    @Option(names = "--token-datei", paramLabel = "DATEI",
            description = "Datei mit dem API-Token (Scope «import», Rechte 600); sonst $" + TokenDatei.UMGEBUNG
                    + ", sonst ~/.config/urinet-archiv/token")
    Path tokenDatei;

    @Option(names = "--art", paramLabel = "CODE",
            description = "Dokumentart für die unbestätigte Vorbelegung; nicht mit --altbestand")
    String art;

    @Option(names = "--klassifikation", paramLabel = "CODE=WERT",
            description = "Klassifikationswert nach Code; wiederholbar, zusammen mit --art")
    List<String> klassifikationsangaben = new ArrayList<>();

    @Option(names = "--max-wartezeit", paramLabel = "DAUER", defaultValue = "PT1H",
            description = "Maximale Wartezeit je Upload-Kontingentantwort (Standard: PT1H)")
    Duration maxWartezeit = ArchivClient.STANDARD_MAX_WARTEN;

    @Option(names = {"-h", "--hilfe", "--help"}, usageHelp = true, description = "Diese Hilfe anzeigen")
    boolean hilfe;

    @Option(names = {"-V", "--version"}, versionHelp = true, description = "Version anzeigen")
    boolean version;

    private final Map<String, String> umgebung;
    private final Warten warten;
    private final ShutdownHooks shutdownHooks;
    private PrintWriter aus;
    private PrintWriter fehler;
    @Spec
    private CommandSpec spec;

    DriveImport(Map<String, String> umgebung, Warten warten) {
        this(umgebung, warten, JVM_SHUTDOWN_HOOKS);
    }

    DriveImport(Map<String, String> umgebung, Warten warten, ShutdownHooks shutdownHooks) {
        this.umgebung = umgebung;
        this.warten = warten;
        this.shutdownHooks = shutdownHooks;
    }

    public static void main(String[] args) {
        PrintWriter aus = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        PrintWriter fehler = new PrintWriter(System.err, true, StandardCharsets.UTF_8);
        System.exit(ausfuehren(aus, fehler, System.getenv(), args));
    }

    /** Führt das Werkzeug aus, ohne die JVM zu beenden (für Tests); liefert den Exit-Code. */
    public static int ausfuehren(PrintWriter aus, PrintWriter fehler, Map<String, String> umgebung, String... args) {
        return ausfuehren(aus, fehler, umgebung, d -> Thread.sleep(d.toMillis()), args);
    }

    public static int ausfuehren(PrintWriter aus, PrintWriter fehler, Map<String, String> umgebung,
                                 Warten warten, String... args) {
        return ausfuehren(aus, fehler, umgebung, warten, JVM_SHUTDOWN_HOOKS, args);
    }

    static int ausfuehren(PrintWriter aus, PrintWriter fehler, Map<String, String> umgebung,
                          Warten warten, ShutdownHooks shutdownHooks, String... args) {
        DriveImport werkzeug = new DriveImport(umgebung, warten, shutdownHooks);
        werkzeug.aus = aus;
        werkzeug.fehler = fehler;
        CommandLine befehl = new CommandLine(werkzeug);
        befehl.setOut(aus);
        befehl.setErr(fehler);
        CommandLine.IParameterExceptionHandler bisherigerHandler = befehl.getParameterExceptionHandler();
        befehl.setParameterExceptionHandler((e, args1) -> {
            if ("vorschlaege".equals(e.getCommandLine().getCommandName())) {
                fehler.println("Aufruf für vorschlaege ungültig. Bitte die Hilfe zu vorschlaege beachten.");
                return UNGUELTIG;
            }
            return bisherigerHandler.handleParseException(e, args1);
        });
        befehl.setExecutionExceptionHandler((e, cmd, parse) -> {
            fehler.println("Unerwarteter Fehler (" + e.getClass().getSimpleName() + "), Lauf abgebrochen.");
            return ABGEBROCHEN;
        });
        int code = befehl.execute(args);
        aus.flush();
        fehler.flush();
        return code;
    }

    Map<String, String> umgebung() {
        return umgebung;
    }

    Warten warten() {
        return warten;
    }

    PrintWriter ausgabe() {
        return aus;
    }

    PrintWriter fehlerausgabe() {
        return fehler;
    }

    boolean hatHauptoptionen() {
        return ordner != null || spec.commandLine().getParseResult().matchedOptions().stream()
                .anyMatch(option -> !option.usageHelp() && !option.versionHelp()
                        && !option.longestName().equals("--max-wartezeit"));
    }

    Duration maxWartezeit() {
        return maxWartezeit;
    }

    boolean maxWartezeitGueltig() {
        if (maxWartezeit != null && !maxWartezeit.isNegative() && !maxWartezeit.isZero()) {
            return true;
        }
        fehler.println("--max-wartezeit muss grösser als 0 sein.");
        return false;
    }

    @Override
    public Integer call() throws InterruptedException {
        if (ordner == null) {
            fehler.println("Startordner fehlt.");
            return UNGUELTIG;
        }
        if (!maxWartezeitGueltig()) {
            return UNGUELTIG;
        }
        URI ziel = archivAdresse();
        if (ziel == null) {
            return UNGUELTIG;
        }
        Map<String, List<String>> klassifikationen = klassifikationen();
        if (klassifikationen == null) {
            return UNGUELTIG;
        }
        Path wurzel;
        try {
            wurzel = ordner.toRealPath();
        } catch (IOException e) {
            fehler.println("Ordner " + ordner + " nicht gefunden oder nicht lesbar.");
            return UNGUELTIG;
        }
        if (!Files.isDirectory(wurzel)) {
            fehler.println(ordner + " ist kein Ordner.");
            return UNGUELTIG;
        }
        if (quelle == null || !QUELLENCODE.matcher(quelle).matches()) {
            fehler.println("Quellcode ungültig. Bitte einen Code aus dem Quellenregister angeben.");
            return UNGUELTIG;
        }
        ArchivClient client;
        try {
            Path datei = TokenDatei.pfad(tokenDatei, umgebung, System.getProperty("user.home"));
            client = new ArchivClient(ziel, TokenDatei.lesen(datei), warten, fehler, maxWartezeit);
        } catch (TokenDatei.Ungueltig e) {
            fehler.println(e.getMessage());
            return UNGUELTIG;
        }
        List<Fund> funde = durchsuchen(wurzel);
        Bericht bericht = new Bericht(trockenlauf, altbestand, funde.size());
        Map<Path, AltbestandPfad.Erkennung> altbestandErkennungen = new LinkedHashMap<>();
        if (altbestand) {
            for (Fund fund : funde) {
                if (fund.problem() != null
                        || Einordnung.von(fund.pfad().getFileName().toString()).weg() != Einordnung.Weg.SENDEN) {
                    continue;
                }
                AltbestandPfad.Erkennung erkennung = AltbestandPfad.erkennen(wurzel, fund.pfad());
                altbestandErkennungen.put(fund.pfad(), erkennung);
                if (erkennung.pfad() != null) {
                    bericht.altbestand(erkennung.pfad());
                }
            }
        }
        Map<Path, String> dateiPruefsummen = new LinkedHashMap<>();
        Map<Path, String> prueffehler = new LinkedHashMap<>();
        Set<String> vorhanden = new HashSet<>();
        for (Fund fund : funde) {
            if (!kannGesendetWerden(fund, altbestandErkennungen)) {
                continue;
            }
            try {
                dateiPruefsummen.put(fund.pfad(), ArchivClient.sha256(fund.pfad()));
            } catch (ArchivClient.ArchivFehler e) {
                prueffehler.put(fund.pfad(), ArchivClient.NICHT_LESBAR);
            }
        }
        List<String> batch = new ArrayList<>(1000);
        for (String sha256 : dateiPruefsummen.values()) {
            batch.add(sha256);
            if (batch.size() == 1000) {
                try {
                    vorhanden.addAll(client.pruefsummenAbfragen(List.copyOf(batch)));
                } catch (ArchivClient.ArchivFehler e) {
                    fehler.println(e.getMessage());
                    return zugangAbgelehnt(e) ? ABGEBROCHEN : ABGELEHNT;
                }
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            try {
                vorhanden.addAll(client.pruefsummenAbfragen(List.copyOf(batch)));
            } catch (ArchivClient.ArchivFehler e) {
                fehler.println(e.getMessage());
                return zugangAbgelehnt(e) ? ABGEBROCHEN : ABGELEHNT;
            }
        }
        String quelllauf;
        try {
            quelllauf = client.quelllaufStarten(quelle, trockenlauf);
        } catch (ArchivClient.ArchivFehler e) {
            fehler.println(e.getMessage());
            fehler.println("Quelllauf konnte nicht gestartet werden; keine Dateien wurden verarbeitet.");
            return zugangAbgelehnt(e) ? ABGEBROCHEN : ABGELEHNT;
        }
        aus.println((trockenlauf ? "Trockenlauf" : "Import nach " + ziel) + ": " + funde.size() + " Dateien in "
                + anzeige(wurzel, wurzel) + " (Quelle: " + quelle + ")");
        aus.println("Quelllauf: " + quelllauf);
        aus.flush();
        String abbruch = null;
        int abbruchCode = ABGEBROCHEN;
        Set<String> lokalePruefsummen = new HashSet<>();
        LaufAbschluss laufAbschluss = new LaufAbschluss(client, quelllauf, bericht, trockenlauf, this);
        Thread shutdown = new Thread(laufAbschluss::beiBeenden, "drive-import-abschluss");
        shutdownHooks.hinzufuegen(shutdown);
        boolean unterbrochen = false;
        try {
            for (Fund fund : funde) {
                synchronized (laufAbschluss) {
                    if (laufAbschluss.beenden) {
                        break;
                    }
                    String pfad = anzeige(wurzel, fund.pfad());
                    if (abbruch != null) {
                        bericht.uebersprungen(pfad, "Lauf abgebrochen: " + abbruch);
                        aus.println("übersprungen:     " + pfad + " – Lauf abgebrochen");
                        continue;
                    }
                    if (fund.problem() != null) {
                        if (fund.lesefehler()) {
                            bericht.abgelehnt(pfad, fund.problem());
                            aus.println("abgelehnt:        " + pfad + " – " + fund.problem());
                        } else {
                            bericht.uebersprungen(pfad, fund.problem());
                            aus.println("übersprungen:     " + pfad + " – " + fund.problem());
                        }
                        continue;
                    }
                    Einordnung einordnung = Einordnung.von(fund.pfad().getFileName().toString());
                    switch (einordnung.weg()) {
                        case GOOGLE -> {
                            bericht.googleFormat(pfad);
                            aus.println("übersprungen:     " + pfad + " – " + einordnung.grund());
                        }
                        case NICHT_UEBERNOMMEN -> {
                            bericht.uebersprungen(pfad, einordnung.grund());
                            aus.println("übersprungen:     " + pfad + " – " + einordnung.grund());
                        }
                        case SENDEN -> {
                            AltbestandPfad altbestandPfad = null;
                            if (altbestand) {
                                AltbestandPfad.Erkennung erkennung = altbestandErkennungen.get(fund.pfad());
                                if (erkennung == null) {
                                    throw new IllegalStateException("Altbestandsdatei wurde nicht vorgeprüft");
                                }
                                if (erkennung.pfad() == null) {
                                    bericht.uebersprungen(pfad, erkennung.grund());
                                    aus.println("übersprungen:     " + pfad + " – " + erkennung.grund());
                                    continue;
                                }
                                altbestandPfad = erkennung.pfad();
                            }
                            String hinweis = OrdnerHinweis.von(wurzel, fund.pfad(), altbestandPfad);
                            String artFuerDatei = altbestandPfad == null ? art : altbestandPfad.art();
                            if (trockenlauf) {
                                String pruefGrund = prueffehler.get(fund.pfad());
                                if (pruefGrund != null) {
                                    bericht.abgelehnt(pfad, pruefGrund);
                                    aus.println("abgelehnt:        " + pfad + " – " + pruefGrund);
                                } else {
                                    String sha256 = dateiPruefsummen.get(fund.pfad());
                                    if (vorhanden.contains(sha256) || !lokalePruefsummen.add(sha256)) {
                                        bericht.schonVorhanden();
                                        aus.println("schon vorhanden:  " + pfad);
                                    } else {
                                        bericht.uebertragen();
                                        aus.println("würde übertragen: " + pfad + "  [" + hinweis + "]");
                                    }
                                }
                            } else {
                                String pruefGrund = prueffehler.get(fund.pfad());
                                if (pruefGrund != null) {
                                    bericht.abgelehnt(pfad, pruefGrund);
                                    aus.println("abgelehnt:        " + pfad + " – " + pruefGrund);
                                    continue;
                                }
                                String sha256;
                                try {
                                    sha256 = ArchivClient.sha256(fund.pfad());
                                } catch (ArchivClient.ArchivFehler e) {
                                    bericht.abgelehnt(pfad, ArchivClient.NICHT_LESBAR);
                                    aus.println("abgelehnt:        " + pfad + " – " + ArchivClient.NICHT_LESBAR);
                                    continue;
                                }
                                if (!sha256.equals(dateiPruefsummen.get(fund.pfad()))) {
                                    try {
                                        if (client.pruefsummenAbfragen(List.of(sha256)).contains(sha256)) {
                                            vorhanden.add(sha256);
                                        }
                                    } catch (ArchivClient.ArchivFehler e) {
                                        bericht.abgelehnt(pfad, e.getMessage());
                                        aus.println("abgelehnt:        " + pfad + " – " + e.getMessage());
                                        if (zugangAbgelehnt(e)) {
                                            abbruch = e.getMessage();
                                            abbruchCode = ABGEBROCHEN;
                                        }
                                        continue;
                                    }
                                }
                                if (vorhanden.contains(sha256) || lokalePruefsummen.contains(sha256)) {
                                    bericht.vorabSchonVorhanden();
                                    aus.println("schon vorhanden:  " + pfad);
                                    continue;
                                }
                                String name = OrdnerHinweis.sauber(fund.pfad().getFileName().toString());
                                ArchivClient.Ergebnis ergebnis = client.senden(fund.pfad(), name, hinweis, artFuerDatei,
                                        klassifikationen, quelllauf);
                                switch (ergebnis.status()) {
                                    case UEBERTRAGEN -> {
                                        bericht.uebertragen();
                                        lokalePruefsummen.add(sha256);
                                        aus.println("übertragen:       " + pfad);
                                    }
                                    case SCHON_VORHANDEN -> {
                                        bericht.schonVorhanden();
                                        lokalePruefsummen.add(sha256);
                                        aus.println("schon vorhanden:  " + pfad);
                                    }
                                    case ABGELEHNT, WIEDERHOLEN -> {
                                        bericht.abgelehnt(pfad, ergebnis.grund());
                                        aus.println("abgelehnt:        " + pfad + " – " + ergebnis.grund());
                                    }
                                    case ABBRUCH -> {
                                        abbruch = ergebnis.grund();
                                        if ("HTTP_429".equals(ergebnis.fehlercode())) {
                                            bericht.uebersprungen(pfad, "Upload-Kontingent erreicht");
                                            aus.println("übersprungen:     " + pfad + " – Upload-Kontingent erreicht");
                                            fehler.println(ergebnis.grund());
                                            abbruchCode = KONTINGENT_ERREICHT;
                                        } else {
                                            bericht.abgelehnt(pfad, ergebnis.grund());
                                            aus.println("abgelehnt:        " + pfad + " – " + ergebnis.grund());
                                            fehler.println("Lauf abgebrochen: " + ergebnis.grund());
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (InterruptedException e) {
            unterbrochen = true;
            abbruch = "UNTERBROCHEN";
            fehler.println("Lauf wegen Unterbrechung abgebrochen; Quelldateien bleiben unverändert.");
        } finally {
            boolean interrupt = Thread.interrupted();
            synchronized (laufAbschluss) {
                laufAbschluss.abschliessen(abbruch != null || unterbrochen || laufAbschluss.beenden);
            }
            try {
                shutdownHooks.entfernen(shutdown);
            } catch (IllegalStateException e) {
                // Die JVM wird bereits beendet.
            }
            if (interrupt || unterbrochen) {
                Thread.currentThread().interrupt();
            }
        }
        ArchivClient.QuelllaufZaehler quelllaufZaehler = laufAbschluss.server;
        if (quelllaufZaehler == null) {
            if (laufAbschluss.bereitsAbgeschlossen) {
                fehler.println("Der Quelllauf ist bereits abgeschlossen; ein Zählerabgleich ist nicht möglich.");
            }
            bericht.ausgeben(aus);
            return abbruch == null ? ABGELEHNT : abbruchCode;
        }
        bericht.ausgeben(aus);
        bericht.ausgebenQuelllauf(aus, quelllauf, quelllaufZaehler);
        if (abbruch != null) {
            return abbruchCode;
        }
        return bericht.abgelehnt() > 0 ? ABGELEHNT : OK;
    }

    private static boolean zugangAbgelehnt(ArchivClient.ArchivFehler fehler) {
        return fehler.httpStatus() == 401 || fehler.httpStatus() == 403;
    }

    private static final class LaufAbschluss {
        private final ArchivClient client;
        private final String id;
        private final Bericht bericht;
        private final boolean trockenlauf;
        private final DriveImport werkzeug;
        private final Thread laufThread = Thread.currentThread();
        private final Object steuerung = new Object();
        private volatile boolean beenden;
        private volatile boolean abschlussLaeuft;
        private boolean abgeschlossen;
        private boolean bereitsAbgeschlossen;
        private ArchivClient.QuelllaufZaehler server;

        LaufAbschluss(ArchivClient client, String id, Bericht bericht, boolean trockenlauf, DriveImport werkzeug) {
            this.client = client;
            this.id = id;
            this.bericht = bericht;
            this.trockenlauf = trockenlauf;
            this.werkzeug = werkzeug;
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
            synchronized (steuerung) {
                if (abgeschlossen) {
                    return;
                }
                abgeschlossen = true;
                abschlussLaeuft = true;
            }
            boolean unterbrochen = Thread.interrupted();
            while (bericht.anzahlUebertragen() + bericht.anzahlSchonVorhanden()
                    + bericht.uebersprungen() + bericht.abgelehnt() < bericht.gefunden()) {
                bericht.uebersprungen("-", "ABGEBROCHEN");
            }
            try {
                server = client.quelllaufAbschliessenMitWiederholung(id, bericht, trockenlauf, abgebrochen);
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

    private static boolean kannGesendetWerden(Fund fund,
                                               Map<Path, AltbestandPfad.Erkennung> altbestandErkennungen) {
        if (fund.problem() != null
                || Einordnung.von(fund.pfad().getFileName().toString()).weg() != Einordnung.Weg.SENDEN) {
            return false;
        }
        AltbestandPfad.Erkennung erkennung = altbestandErkennungen.get(fund.pfad());
        return erkennung == null || erkennung.pfad() != null;
    }

    private Map<String, List<String>> klassifikationen() {
        if (!altbestand && art == null && klassifikationsangaben.isEmpty()) {
            return Map.of();
        }
        if (altbestand && art != null || !altbestand && (art == null || !ART_CODE.matcher(art).matches())
                || klassifikationsangaben.isEmpty() && (!altbestand || !trockenlauf)) {
            fehler.println(altbestand
                    ? "--altbestand: --art weglassen und mindestens einen CODE=WERT angeben; im Trockenlauf ist die "
                            + "Klassifikation optional."
                    : "--art und --klassifikation: bitte eine gültige Art und mindestens einen CODE=WERT angeben.");
            return null;
        }
        Map<String, List<String>> werte = new LinkedHashMap<>();
        for (String angabe : klassifikationsangaben) {
            int trenner = angabe.indexOf('=');
            if (trenner < 1 || trenner == angabe.length() - 1) {
                fehler.println("--klassifikation: Format CODE=WERT ist ungültig.");
                return null;
            }
            String code = angabe.substring(0, trenner);
            String wert = angabe.substring(trenner + 1);
            if (!KLASSIFIKATIONSCODE.matcher(code).matches()
                    || !KLASSIFIKATIONSCODE.matcher(wert).matches()) {
                fehler.println("--klassifikation: Code oder Wert ist ungültig.");
                return null;
            }
            List<String> liste = werte.computeIfAbsent(code, ignored -> new ArrayList<>());
            if (liste.contains(wert) || liste.size() >= 500) {
                fehler.println("--klassifikation: Wert doppelt oder zu viele Werte.");
                return null;
            }
            liste.add(wert);
        }
        if (werte.size() > 50) {
            fehler.println("--klassifikation: zu viele Klassifikationen.");
            return null;
        }
        return werte.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                Map.Entry::getKey, eintrag -> List.copyOf(eintrag.getValue())));
    }

    /** Gefundene Datei; {@code problem} gesetzt, wenn sie nicht gesendet werden kann. */
    private record Fund(Path pfad, String problem, boolean lesefehler) {
    }

    private List<Fund> durchsuchen(Path wurzel) {
        List<Fund> funde = new ArrayList<>();
        try {
            Files.walkFileTree(wurzel, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) {
                    if (versteckt(wurzel, datei, false)) {
                        funde.add(new Fund(datei, Einordnung.GRUND_VERSTECKTER_ORDNER, false));
                    } else if (attribute.isSymbolicLink()) {
                        funde.add(new Fund(datei, "symbolischer Link, nicht verfolgt", false));
                    } else if (!attribute.isRegularFile()) {
                        funde.add(new Fund(datei, "keine gewöhnliche Datei", false));
                    } else {
                        funde.add(new Fund(datei, null, false));
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path datei, IOException e) {
                    if (versteckt(wurzel, datei, true)) {
                        funde.add(new Fund(datei, Einordnung.GRUND_SYSTEM, false));
                    } else {
                        funde.add(new Fund(datei, "nicht lesbar, Inhalt nicht geprüft", true));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            funde.add(new Fund(wurzel, "Ordner nicht lesbar", true));
        }
        funde.sort(Comparator.comparing(f -> f.pfad().toString()));
        return funde;
    }

    /**
     * Liegt der Pfad unterhalb eines versteckten Ordners (Name beginnt mit «.», z. B. die Zwischenablagen
     * {@code .tmp.drivedownload} und {@code .tmp.driveupload} von Google Drive für Desktop)? Der Startordner selbst
     * zählt nicht; mit {@code mitName} zählt auch der letzte Teil des Pfads. Jede Datei darin wird einzeln als
     * «übersprungen» gezählt, damit die Bilanz je Datei aufgeht.
     */
    static boolean versteckt(Path wurzel, Path pfad, boolean mitName) {
        if (!pfad.startsWith(wurzel) || pfad.equals(wurzel)) {
            return false;
        }
        Path relativ = wurzel.relativize(pfad);
        int teile = mitName ? relativ.getNameCount() : relativ.getNameCount() - 1;
        for (int i = 0; i < teile; i++) {
            if (relativ.getName(i).toString().startsWith(".")) {
                return true;
            }
        }
        return false;
    }

    private static String anzeige(Path wurzel, Path pfad) {
        Path basis = wurzel.getParent() == null ? wurzel : wurzel.getParent();
        String text = basis.relativize(pfad).toString().replace('\\', '/');
        return OrdnerHinweis.sauber(text.isEmpty() ? pfad.toString() : text);
    }

    private URI archivAdresse() {
        return archivAdresse(archiv, fehler);
    }

    static URI archivAdresse(String adresse, PrintWriter fehler) {
        URI uri;
        try {
            uri = URI.create(adresse.strip());
        } catch (IllegalArgumentException e) {
            fehler.println("--archiv: «" + adresse + "» ist keine gültige Adresse.");
            return null;
        }
        String schema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isEmpty() || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || !(schema.equals("https") || schema.equals("http") && LOKAL.contains(host))) {
            fehler.println("--archiv: nur https://<host> erlaubt, http nur für localhost.");
            return null;
        }
        return uri;
    }
}
