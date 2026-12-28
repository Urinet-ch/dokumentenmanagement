package ch.urinet.archiv.driveimport;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.Callable;

@Command(name = "eingang", mixinStandardHelpOptions = true,
        description = "Beobachtet den Mac-Eingangsordner und überträgt stabile Dateien.",
        subcommands = {EingangBefehl.Einrichten.class, EingangBefehl.Starten.class, EingangBefehl.Status.class})
final class EingangBefehl implements Runnable {

    @ParentCommand
    private DriveImport driveImport;

    @Override
    public void run() {
        driveImport.ausgabe().println("Bitte «einrichten», «starten» oder «status» angeben.");
    }

    private Path home() {
        return Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
    }

    private Path wurzel(Path angegeben) {
        return angegeben == null ? home().resolve(MacEingang.STANDARD_EINGANG)
                : angegeben.toAbsolutePath().normalize();
    }

    private Path konfiguration() {
        return home().resolve(".config").resolve("urinet-archiv").resolve(MacEingang.STANDARD_KONFIGURATION);
    }

    private Path launchAgent() {
        return home().resolve("Library").resolve("LaunchAgents")
                .resolve(MacEingang.LAUNCH_AGENT + ".plist");
    }

    private Path protokollOrdner() {
        return home().resolve("Library").resolve("Logs");
    }

    private Path tokenDatei(Path angegeben) {
        return TokenDatei.pfad(angegeben, driveImport.umgebung(), home().toString())
                .toAbsolutePath().normalize();
    }

    @Command(name = "einrichten", description = "Eingangsordner, Konfiguration und launchd-Agent einrichten.")
    static final class Einrichten implements Callable<Integer> {

        @ParentCommand
        private EingangBefehl eingang;

        @Option(names = "--ordner", paramLabel = "PFAD", description = "Eingangsordner (Standard: ~/UriNet-Archiv-Eingang)")
        private Path ordner;

        @Option(names = "--token-datei", paramLabel = "DATEI", description = "Datei mit dem API-Token (Rechte 600)")
        private Path tokenDatei;

        @Option(names = "--archiv", paramLabel = "URL", defaultValue = DriveImport.STANDARD_ARCHIV,
                description = "Adresse des Archivs")
        private String archiv;

        @Option(names = "--jar", paramLabel = "DATEI", description = "Pfad zum ausführbaren Drive-Import-JAR")
        private Path jar;

        @Override
        public Integer call() {
            DriveImport werkzeug = eingang.driveImport;
            URI ziel = DriveImport.archivAdresse(archiv, werkzeug.fehlerausgabe());
            if (ziel == null) {
                return DriveImport.UNGUELTIG;
            }
            try {
                Path java = Path.of(System.getProperty("java.home"), "bin", "java").toRealPath();
                Path jarPfad = (jar == null ? Path.of(System.getProperty("java.class.path")) : jar)
                        .toAbsolutePath().normalize().toRealPath();
                if (!Files.isRegularFile(jarPfad)) {
                    werkzeug.fehlerausgabe().println("--jar muss auf eine ausführbare JAR-Datei zeigen.");
                    return DriveImport.UNGUELTIG;
                }
                MacEingang.einrichten(eingang.wurzel(ordner), eingang.konfiguration(), eingang.launchAgent(),
                        eingang.protokollOrdner(), java, jarPfad, eingang.tokenDatei(tokenDatei), ziel.toString());
                werkzeug.ausgabe().println("Mac-Eingang eingerichtet. Der LaunchAgent startet beim nächsten Anmelden.");
                werkzeug.ausgabe().println("Konfiguration: " + eingang.konfiguration());
                return DriveImport.OK;
            } catch (IOException | IllegalArgumentException e) {
                werkzeug.fehlerausgabe().println("Mac-Eingang konnte nicht eingerichtet werden: " + e.getMessage());
                return DriveImport.UNGUELTIG;
            }
        }
    }

    @Command(name = "starten", description = "Eingangsordner dauerhaft beobachten (launchd-Aufruf).")
    static final class Starten implements Callable<Integer> {

        @ParentCommand
        private EingangBefehl eingang;

        @Option(names = "--ordner", paramLabel = "PFAD", description = "Eingangsordner (Standard: ~/UriNet-Archiv-Eingang)")
        private Path ordner;

        @Option(names = "--token-datei", paramLabel = "DATEI", description = "Datei mit dem API-Token (Rechte 600)")
        private Path tokenDatei;

        @Option(names = "--archiv", paramLabel = "URL", defaultValue = DriveImport.STANDARD_ARCHIV,
                description = "Adresse des Archivs")
        private String archiv;

        @Override
        public Integer call() {
            DriveImport werkzeug = eingang.driveImport;
            URI ziel = DriveImport.archivAdresse(archiv, werkzeug.fehlerausgabe());
            if (ziel == null) {
                return DriveImport.UNGUELTIG;
            }
            if (!werkzeug.maxWartezeitGueltig()) {
                return DriveImport.UNGUELTIG;
            }
            try {
                Path tokenPfad = eingang.tokenDatei(tokenDatei);
                String token = TokenDatei.lesen(tokenPfad);
                MacEingang.Einstellungen einstellungen = MacEingang.einstellungenLesen(eingang.konfiguration());
                ArchivClient client = new ArchivClient(ziel, token, werkzeug.warten(),
                        werkzeug.fehlerausgabe(), werkzeug.maxWartezeit());
                MacEingang dienst = new MacEingang(eingang.wurzel(ordner), einstellungen, client, Clock.systemDefaultZone(),
                        werkzeug.warten(), werkzeug.ausgabe(), werkzeug.fehlerausgabe());
                dienst.starten();
                return DriveImport.OK;
            } catch (MacEingang.TokenAbgelehntException e) {
                werkzeug.fehlerausgabe().println("Mac-Eingang angehalten: Das Archiv hat das API-Token abgelehnt "
                        + "(HTTP " + e.status() + "). Token und Scope «import» prüfen; Quelldateien bleiben liegen.");
                return DriveImport.TOKEN_ABGELEHNT;
            } catch (TokenDatei.Ungueltig | IOException | IllegalArgumentException e) {
                werkzeug.fehlerausgabe().println("Mac-Eingang konnte nicht gestartet werden: " + e.getMessage());
                return DriveImport.UNGUELTIG;
            }
        }
    }

    @Command(name = "status", description = "Installationsstatus des Mac-Eingangs anzeigen.")
    static final class Status implements Callable<Integer> {

        @ParentCommand
        private EingangBefehl eingang;

        @Option(names = "--ordner", paramLabel = "PFAD", description = "Eingangsordner (Standard: ~/UriNet-Archiv-Eingang)")
        private Path ordner;

        @Override
        public Integer call() {
            MacEingang.status(eingang.wurzel(ordner), eingang.konfiguration(), eingang.launchAgent(),
                    eingang.driveImport.ausgabe());
            return DriveImport.OK;
        }
    }
}
