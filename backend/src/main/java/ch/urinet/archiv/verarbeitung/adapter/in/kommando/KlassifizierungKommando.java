package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.KiAusfall;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.LokaleVorschlagAuswertung;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.LaunchMode;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.smallrye.config.SmallRyeConfig;

import java.lang.management.ManagementFactory;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.FileVisitResult;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Holt Dokumente im Pull-Verfahren ab, klassifiziert sie im lokalen Modell und schreibt den Rohvorschlag zurück. */
@ApplicationScoped
public class KlassifizierungKommando {

    public static final String AUFRUF = "Aufruf: archiv klassifizierung lokal <mandant> --archiv <url>"
            + " [--token-datei <datei>] [--einmal] [--trockenlauf]";
    private static final int NOCHMALS_VERSUCHEN = 4;
    static final Set<String> LOKALE_HOSTS = Set.of("localhost", "127.0.0.1");
    static final Duration STANDARD_INTERVALL = Duration.ofMinutes(2);
    private static final Duration BEREITSCHAFTS_FRIST = Duration.ofSeconds(5);
    private static final int MAX_MODELLAUFRUFE_JE_DOKUMENT = 3;
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    record Aufruf(MandantCode mandant, URI archiv, Path tokenDatei, boolean einmal, boolean trockenlauf) {
    }

    private final MetadatenExtraktion extraktion;
    private final LokaleVorschlagAuswertung vorschlagAuswertung;
    private final MandantKontext kontext;
    private final String modellUrl;
    private final Duration modellZeitgrenze;
    private final Duration renderZeitgrenze;
    private final int renderSeitenMax;
    private final boolean kiStub;
    private final Duration intervall;
    private final Path arbeit;
    private final ObjectMapper json;
    private final HttpClient modellHttp;
    private final ModellPortPruefung modellPortPruefung;

    public KlassifizierungKommando(MetadatenExtraktion extraktion,
                                  LokaleVorschlagAuswertung vorschlagAuswertung,
                                  MandantKontext kontext,
                                  @ConfigProperty(name = "archiv.ki.basis-url") String modellUrl,
                                  @ConfigProperty(name = "archiv.ki.timeout") Duration modellZeitgrenze,
                                  @ConfigProperty(name = "archiv.ki.render-zeitgrenze") Duration renderZeitgrenze,
                                  @ConfigProperty(name = "archiv.ki.render-seiten-max") int renderSeitenMax,
                                  @ConfigProperty(name = "archiv.ki.stub") boolean kiStub,
                                  @ConfigProperty(name = "archiv.klassifizierung.intervall",
                                          defaultValue = "PT2M") Duration intervall,
                                  @ConfigProperty(name = "archiv.klassifizierung.arbeitsverzeichnis",
                                          defaultValue = "${user.home}/.cache/urinet-archiv/arbeit") Path arbeit,
                                  ObjectMapper json, ModellPortPruefung modellPortPruefung) {
        this.extraktion = extraktion;
        this.vorschlagAuswertung = vorschlagAuswertung;
        this.kontext = kontext;
        this.modellUrl = modellUrl;
        this.modellZeitgrenze = modellZeitgrenze;
        this.renderZeitgrenze = renderZeitgrenze;
        if (renderSeitenMax < 1) {
            throw new IllegalArgumentException("Render-Seitenlimit muss positiv sein");
        }
        this.renderSeitenMax = renderSeitenMax;
        this.kiStub = kiStub;
        this.intervall = intervall;
        this.arbeit = arbeit;
        this.json = json;
        this.modellPortPruefung = modellPortPruefung;
        this.modellHttp = HttpClient.newBuilder().connectTimeout(BEREITSCHAFTS_FRIST)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** Prüft Kommandozeilenargumente, bevor Quarkus gestartet wird. */
    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() < 4 || !argumente.getFirst().equals("lokal")) {
            return Optional.empty();
        }
        MandantCode mandant;
        try {
            mandant = new MandantCode(argumente.get(1));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        URI archiv = null;
        Path tokenDatei = null;
        boolean einmal = false;
        boolean trockenlauf = false;
        for (int i = 2; i < argumente.size(); i++) {
            String argument = argumente.get(i);
            if (argument.equals("--archiv") && i + 1 < argumente.size() && archiv == null) {
                archiv = archivAdresse(argumente.get(++i));
                if (archiv == null) {
                    return Optional.empty();
                }
            } else if (argument.equals("--token-datei") && i + 1 < argumente.size() && tokenDatei == null) {
                try {
                    tokenDatei = Path.of(argumente.get(++i));
                } catch (RuntimeException e) {
                    return Optional.empty();
                }
            } else if (argument.equals("--einmal") && !einmal) {
                einmal = true;
            } else if (argument.equals("--trockenlauf") && !trockenlauf) {
                trockenlauf = true;
                einmal = true;
            } else {
                return Optional.empty();
            }
        }
        return archiv == null ? Optional.empty()
                : Optional.of(new Aufruf(mandant, archiv, tokenDatei, einmal, trockenlauf));
    }

    static URI archivAdresse(String adresse) {
        try {
            URI uri = URI.create(adresse.strip());
            String schema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            boolean https = schema.equals("https");
            boolean lokalesHttp = schema.equals("http") && LOKALE_HOSTS.contains(host);
            if ((!https && !lokalesHttp) || host.isEmpty() || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null || !Set.of("", "/").contains(uri.getRawPath())) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException | NullPointerException e) {
            return null;
        }
    }

    static boolean modellAdresseLokal(String adresse) {
        try {
            URI uri = URI.create(adresse == null ? "" : adresse.strip());
            return "http".equalsIgnoreCase(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())
                    && uri.getUserInfo() == null && uri.getPort() > 0 && uri.getPort() <= 65535
                    && "/v1".equals(uri.getRawPath()) && uri.getQuery() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }

    static boolean fremdeJVMSteuerungAktiv(List<String> argumente) {
        return argumente.stream().anyMatch(a -> a.startsWith("-agentlib:")
                || a.startsWith("-agentpath:") || a.startsWith("-javaagent:")
                || a.startsWith("-Xrunjdwp:") || a.equals("-Xdebug")
                || a.startsWith("-XX:OnError=") || a.startsWith("-XX:OnOutOfMemoryError=")
                || a.equals("-XX:+StartAttachListener") || a.equals("-XX:+EnableDynamicAgentLoading")
                || a.startsWith("-Dcom.sun.management.") || a.startsWith("-Djava.system.class.loader=")
                || a.startsWith("-Xbootclasspath") || a.equals("--patch-module")
                || a.startsWith("--patch-module=") || a.equals("--upgrade-module-path")
                || a.startsWith("--upgrade-module-path="));
    }

    static List<String> laufendeJvmArgumente() {
        return ManagementFactory.getRuntimeMXBean().getInputArguments();
    }

    static boolean fremdeJVMSteuerungAktiv() {
        return fremdeJVMSteuerungAktiv(laufendeJvmArgumente());
    }

    static boolean profilErlaubt(List<String> profile) {
        return profilErlaubt(profile, LaunchMode.current());
    }

    static boolean profilErlaubt(List<String> profile, LaunchMode modus) {
        if (profile.contains("werkzeug")) {
            return profile.equals(List.of("werkzeug")) && modus == LaunchMode.NORMAL;
        }
        if (profile.equals(List.of("test"))) {
            return modus == LaunchMode.TEST;
        }
        return profile.contains("lokal") && !profile.contains("prod") && modus != LaunchMode.NORMAL;
    }

    static boolean startErlaubt(Aufruf aufruf, String token, List<String> profile, LaunchMode modus) {
        if (!startUmgebungErlaubt(aufruf, profile, modus)) {
            return false;
        }
        boolean testlauf = modus == LaunchMode.DEVELOPMENT || modus == LaunchMode.TEST;
        if (testlauf) {
            return !KlassifizierungsToken.istProduktivesToken(token);
        }
        return modus == LaunchMode.NORMAL && KlassifizierungsToken.istProduktivesToken(token);
    }

    static boolean startUmgebungErlaubt(Aufruf aufruf, List<String> profile, LaunchMode modus) {
        if (!profilErlaubt(profile, modus)) {
            return false;
        }
        boolean testlauf = modus == LaunchMode.DEVELOPMENT || modus == LaunchMode.TEST;
        if (testlauf) {
            return LOKALE_HOSTS.contains(aufruf.archiv().getHost().toLowerCase(Locale.ROOT));
        }
        return modus == LaunchMode.NORMAL && profile.equals(List.of("werkzeug"));
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        List<String> profile = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class).getProfiles();
        return ausfuehren(aufruf.get(), profile, aus, fehler);
    }

    int ausfuehren(Aufruf aufruf, List<String> profile, PrintStream aus, PrintStream fehler) {
        return ausfuehren(aufruf, profile, laufendeJvmArgumente(), aus, fehler);
    }

    int ausfuehren(Aufruf aufruf, List<String> profile, List<String> jvmArgumente,
                   PrintStream aus, PrintStream fehler) {
        if (fremdeJVMSteuerungAktiv(jvmArgumente)) {
            fehler.println("Lokale Klassifizierung ist mit externen JVM-Steueroptionen gesperrt.");
            return 1;
        }
        if (!profilErlaubt(profile)) {
            fehler.println("Dieses Kommando braucht Profil «lokal» im Dev-Modus oder «werkzeug» im gepackten JAR.");
            return 1;
        }
        LaunchMode modus = LaunchMode.current();
        if (!startUmgebungErlaubt(aufruf, profile, modus)) {
            fehler.println("Im Dev-/Test-Modus ist nur eine lokale Archivadresse erlaubt; für Echtbetrieb das gepackte JAR verwenden.");
            return 1;
        }
        if (!modellAdresseLokal(modellUrl)) {
            fehler.println("Die Modelladresse muss die Form «http://127.0.0.1:<port>/v1» haben.");
            return 1;
        }
        if (kiStub) {
            fehler.println("Die lokale Klassifizierung ist mit aktivem KI-Stub nicht verfügbar.");
            return 1;
        }
        if (intervall.isZero() || intervall.isNegative()) {
            fehler.println("Das Abfrageintervall muss grösser als null sein.");
            return 1;
        }
        String token;
        try {
            token = KlassifizierungsToken.lesen(aufruf.mandant().wert(), aufruf.tokenDatei());
        } catch (KlassifizierungsToken.Ungueltig e) {
            fehler.println(e.getMessage());
            return 1;
        }
        if (!startErlaubt(aufruf, token, profile, modus)) {
            fehler.println("Im Dev-/Test-Modus sind nur eine lokale Archivadresse und eine Testkennung erlaubt; für Echtbetrieb das gepackte JAR verwenden.");
            return 1;
        }
        try {
            bereinigeVerwaisteArbeitsverzeichnisse();
        } catch (IOException e) {
            fehler.println("Temporäre Arbeitsdaten konnten nicht sicher angelegt oder entfernt werden.");
            return 1;
        }
        KlassifizierungClient client = new KlassifizierungClient(aufruf.archiv(), token, json);
        while (true) {
            int ergebnis;
            try {
                ergebnis = zyklus(aufruf, client, aus, fehler);
            } catch (KlassifizierungClient.ArchivFehler e) {
                fehler.println(e.status() == 401 || e.status() == 403
                        ? "Archivzugriff abgelehnt (HTTP " + e.status() + "); bitte Token prüfen."
                        : "Archiv nicht erreichbar oder Antwort ungültig (" + e.code() + ").");
                if (aufruf.einmal() || e.status() == 401 || e.status() == 403) {
                    return 1;
                }
                ergebnis = 0;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            } catch (IOException e) {
                fehler.println("Temporäre Arbeitsdaten konnten nicht sicher angelegt oder entfernt werden.");
                ergebnis = 1;
            }
            if (ergebnis != 0 && ergebnis != NOCHMALS_VERSUCHEN || aufruf.einmal()) {
                return ergebnis == NOCHMALS_VERSUCHEN ? 1 : ergebnis;
            }
            try {
                Thread.sleep(intervall.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            }
        }
    }

    private int zyklus(Aufruf aufruf, KlassifizierungClient client, PrintStream aus, PrintStream fehler)
            throws KlassifizierungClient.ArchivFehler, InterruptedException, IOException {
        if (!modellPortPruefung.gehoertDemBenutzer(modellUrl)) {
            fehler.println("Modellport gehört nicht zum eigenen Benutzerkonto; es wurde nichts abgeholt.");
            return NOCHMALS_VERSUCHEN;
        }
        if (!aufruf.trockenlauf() && !modellBereit()) {
            fehler.println("Lokales Modell nicht bereit; es wurde nichts abgeholt.");
            return NOCHMALS_VERSUCHEN;
        }
        List<KlassifizierungClient.Eingabe> eingaben = client.abholen(aufruf.mandant().wert());
        if (aufruf.trockenlauf()) {
            boolean freigegeben = sperrenFreigeben(client, eingaben, fehler);
            aus.printf("Trockenlauf: %d bereit; Sperren %s.%n", eingaben.size(),
                    freigegeben ? "freigegeben" : "teilweise nicht freigegeben");
            return freigegeben ? 0 : 1;
        }
        Set<UUID> erledigt = new HashSet<>();
        boolean abbruch = false;
        int fehleranzahl = 0;
        boolean modellNichtBereit = false;
        int angenommenAnzahl = 0;
        try {
            for (int i = 0; i < eingaben.size(); i++) {
                KlassifizierungClient.Eingabe eingabe = eingaben.get(i);
                boolean angenommen = false;
                boolean sperreFreigegeben = false;
                boolean ohneErgebnis = false;
                Path verzeichnis = null;
                try {
                    if (!modellPortPruefung.gehoertDemBenutzer(modellUrl)) {
                        fehler.println("Modellport gehört nicht zum eigenen Benutzerkonto; "
                                + "die aktuelle Abfrage wird abgebrochen und alle Sperren freigegeben.");
                        modellNichtBereit = true;
                        break;
                    }
                    if (!fristReicht(eingabe)) {
                        fehler.println("Die Sperrfrist reicht für das nächste Dokument nicht; es wird übersprungen.");
                        break;
                    }
                    if (!versionenAktuell(eingabe)) {
                        client.freigeben(eingabe.sperre());
                        sperreFreigegeben = true;
                        erledigt.add(eingabe.sperre());
                        fehler.println("Prompt- oder Schemaversion weicht ab; Werkzeug aktualisieren.");
                        abbruch = true;
                        break;
                    }
                    Optional<MetadatenExtraktion.Seitenbild> bild = Optional.empty();
                    if (eingabe.bildweg() && eingabe.seiten() != null && eingabe.seiten() > 0) {
                        verzeichnis = arbeitsverzeichnis();
                        List<Path> seiten = seitenLaden(client, eingabe, verzeichnis);
                        bild = extraktion.bild(eingabe.dokumentId(), seiten);
                    }
                    MetadatenExtraktion.Eingabe modellEingabe = new MetadatenExtraktion.Eingabe(
                            eingabe.dokumentId(), aufruf.mandant(), eingabe.volltext(), qrDaten(eingabe.qrDaten()),
                            bild, LocalDate.now(ZUERICH), Optional.empty());
                    MetadatenExtraktion.LokaleAntwort antwort = kontext.mit(aufruf.mandant(),
                            () -> extraktion.rohvorschlag(modellEingabe));
                    if (fristAbgelaufen(eingabe)) {
                        fehler.println("Die Sperrfrist ist abgelaufen; das Dokument wird übersprungen.");
                        sperreFreigegeben = true;
                        erledigt.add(eingabe.sperre());
                        continue;
                    }
                    if (antwort.status() == MetadatenExtraktion.LokaleAntwort.Status.OHNE_ERGEBNIS) {
                        fehler.println("Lokale Klassifizierung ohne Ergebnis; Dokument wird übersprungen.");
                        ohneErgebnis = true;
                        continue;
                    }
                    if (antwort.status() != MetadatenExtraktion.LokaleAntwort.Status.GUELTIG) {
                        fehler.println("Lokale Klassifizierung kann nicht fortgesetzt werden; Sperren werden freigegeben.");
                        fehleranzahl++;
                        abbruch = true;
                        break;
                    }
                    if (!Vorschlagsdatei.modellnameZulaessig(antwort.modell())) {
                        fehler.println("Lokales Modell meldet einen unzulässigen Modellnamen; "
                                + "der Vorschlag wird nicht zurückgeschrieben.");
                        fehleranzahl++;
                        abbruch = true;
                        break;
                    }
                    byte[] vorschlag = vorschlagAuswertung.vorschlagsdatei(eingabe.sha256(), antwort.modell(),
                            antwort.roh());
                    KlassifizierungClient.Antwort rueckmeldung = client.vorschlag(eingabe.sperre(), vorschlag,
                            ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, eingabe.konfigurationVersion());
                    if (rueckmeldung.status() == 202) {
                        angenommen = true;
                        angenommenAnzahl++;
                        aus.printf("Nr. %d: Vorschlag zurückgeschrieben.%n", i + 1);
                    } else {
                        fehler.println("Archiv hat den Vorschlag abgelehnt (" + rueckmeldung.code() + ").");
                        if ("SPERRE_UNGUELTIG".equals(rueckmeldung.code())) {
                            sperreFreigegeben = true;
                            erledigt.add(eingabe.sperre());
                            continue;
                        }
                        if ("VERSION_ABWEICHEND".equals(rueckmeldung.code())) {
                            fehleranzahl++;
                            abbruch = true;
                            break;
                        }
                        if (!"DOKUMENT_GEAENDERT".equals(rueckmeldung.code())) {
                            fehleranzahl++;
                            abbruch = true;
                            break;
                        }
                    }
                } catch (KiAusfall e) {
                    fehler.println("Lokales Modell ohne Antwort; diese Sperre wird freigegeben.");
                    modellNichtBereit = true;
                } catch (KlassifizierungClient.ArchivFehler e) {
                    if (e.status() == 409 && "SPERRE_UNGUELTIG".equals(e.code())) {
                        fehler.println("Die Sperrfrist ist abgelaufen; das Dokument wird übersprungen.");
                        sperreFreigegeben = true;
                        erledigt.add(eingabe.sperre());
                    } else {
                        throw e;
                    }
                } finally {
                    if (verzeichnis != null) {
                        verzeichnisLoeschen(verzeichnis);
                    }
                    if (!angenommen && !sperreFreigegeben) {
                        try {
                            client.freigeben(eingabe.sperre(), ohneErgebnis);
                        } catch (KlassifizierungClient.ArchivFehler e) {
                            if (e.status() != 409 || !"SPERRE_UNGUELTIG".equals(e.code())) {
                                throw e;
                            }
                            fehler.println("Die Sperrfrist ist abgelaufen; das Dokument wird übersprungen.");
                        }
                        erledigt.add(eingabe.sperre());
                    } else if (angenommen) {
                        erledigt.add(eingabe.sperre());
                    }
                }
            }
        } finally {
            for (KlassifizierungClient.Eingabe eingabe : eingaben) {
                if (!erledigt.contains(eingabe.sperre())) {
                    try {
                        client.freigeben(eingabe.sperre());
                        erledigt.add(eingabe.sperre());
                    } catch (KlassifizierungClient.ArchivFehler e) {
                        fehler.println("Eine Sperre konnte nicht freigegeben werden (" + e.code() + ").");
                        fehleranzahl++;
                    }
                }
            }
        }
        if (abbruch) {
            return 1;
        }
        if (fehleranzahl > 0) {
            return 1;
        }
        if (modellNichtBereit) {
            return NOCHMALS_VERSUCHEN;
        }
        aus.printf("Abfrage abgeschlossen: %d Dokumente, %d Vorschläge zurückgeschrieben.%n",
                eingaben.size(), angenommenAnzahl);
        return 0;
    }

    private boolean versionenAktuell(KlassifizierungClient.Eingabe eingabe) {
        return ErfassungPrompt.VERSION.equals(eingabe.promptVersion())
                && Vorschlagsdatei.FORMAT.equals(eingabe.schemaVersion());
    }

    private boolean fristReicht(KlassifizierungClient.Eingabe eingabe) {
        if (eingabe.laeuftAb() == null) {
            return false;
        }
        Duration benoetigt = modellZeitgrenze.multipliedBy(MAX_MODELLAUFRUFE_JE_DOKUMENT)
                .plus(renderZeitgrenze).plus(BEREITSCHAFTS_FRIST);
        return Duration.between(Instant.now(), eingabe.laeuftAb()).compareTo(benoetigt) >= 0;
    }

    private static boolean fristAbgelaufen(KlassifizierungClient.Eingabe eingabe) {
        return eingabe.laeuftAb() == null || !Instant.now().isBefore(eingabe.laeuftAb());
    }

    private boolean modellBereit() throws InterruptedException {
        try {
            String basis = modellUrl.strip().replaceFirst("/+$", "");
            HttpRequest request = HttpRequest.newBuilder(URI.create(basis + "/models"))
                    .timeout(BEREITSCHAFTS_FRIST).GET().build();
            return modellHttp.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (IOException | IllegalArgumentException e) {
            return false;
        }
    }

    private Optional<QrDaten> qrDaten(JsonNode daten) {
        if (daten == null || !daten.path("qr").path("gueltig").asBoolean(false)) {
            return Optional.empty();
        }
        JsonNode code = daten.path("qrCode");
        if (!code.isObject()) {
            return Optional.empty();
        }
        BigDecimal betrag = null;
        JsonNode betragNode = code.get("betrag");
        if (betragNode != null && !betragNode.isNull()) {
            try {
                betrag = betragNode.isNumber() ? betragNode.decimalValue() : new BigDecimal(betragNode.asText());
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.of(new QrDaten(text(code, "konto"), betrag, text(code, "waehrung"),
                text(code, "referenztyp"), text(code, "referenz"), text(code, "zahlungsempfaenger"),
                false, null, Math.max(1, daten.path("qr").path("anzahl").asInt(1))));
    }

    private static String text(JsonNode daten, String feld) {
        JsonNode wert = daten.get(feld);
        return wert == null || wert.isNull() ? null : wert.asText();
    }

    private Path arbeitsverzeichnis() throws IOException {
        Path ziel = arbeit.toAbsolutePath().normalize();
        if (Files.exists(ziel, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(ziel)) {
            throw new IOException("symbolischer Link");
        }
        Files.createDirectories(ziel);
        Files.setPosixFilePermissions(ziel, PosixFilePermissions.fromString("rwx------"));
        Path temporaer = Files.createTempDirectory(ziel, "klassifizierung-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        if (!Files.getPosixFilePermissions(temporaer, LinkOption.NOFOLLOW_LINKS)
                .equals(PosixFilePermissions.fromString("rwx------"))) {
            verzeichnisLoeschen(temporaer);
            throw new IOException("Arbeitsverzeichnis hat zu weite Rechte");
        }
        return temporaer;
    }

    private void bereinigeVerwaisteArbeitsverzeichnisse() throws IOException {
        Path ziel = arbeit.toAbsolutePath().normalize();
        if (!Files.exists(ziel, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (Files.isSymbolicLink(ziel) || !Files.isDirectory(ziel, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Arbeitsverzeichnis ist kein gewöhnliches Verzeichnis");
        }
        Files.setPosixFilePermissions(ziel, PosixFilePermissions.fromString("rwx------"));
        try (var eintraege = Files.list(ziel)) {
            for (Path eintrag : eintraege.toList()) {
                if (eintrag.getFileName().toString().startsWith("klassifizierung-")
                        && Files.isDirectory(eintrag, LinkOption.NOFOLLOW_LINKS)) {
                    verzeichnisbaumLoeschen(eintrag);
                }
            }
        }
    }

    private List<Path> seitenLaden(KlassifizierungClient client, KlassifizierungClient.Eingabe eingabe,
                                   Path verzeichnis) throws KlassifizierungClient.ArchivFehler, InterruptedException,
            IOException {
        List<Path> seiten = new ArrayList<>();
        int anzahl = Math.min(eingabe.seiten(), renderSeitenMax);
        for (int nr = 1; nr <= anzahl; nr++) {
            byte[] inhalt = client.seite(eingabe.sperre(), nr);
            Path seite = verzeichnis.resolve("seite-" + nr + ".png");
            Files.createFile(seite, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
            Files.write(seite, inhalt, StandardOpenOption.WRITE);
            seiten.add(seite);
        }
        if (eingabe.letzteSeiteAnhaengen()) {
            byte[] inhalt = client.letzteSeite(eingabe.sperre());
            Path seite = verzeichnis.resolve("seite-letzte.png");
            Files.createFile(seite, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rw-------")));
            Files.write(seite, inhalt, StandardOpenOption.WRITE);
            seiten.add(seite);
        }
        return List.copyOf(seiten);
    }

    private boolean sperrenFreigeben(KlassifizierungClient client, List<KlassifizierungClient.Eingabe> eingaben,
                                      PrintStream fehler) throws InterruptedException {
        boolean erfolgreich = true;
        for (KlassifizierungClient.Eingabe eingabe : eingaben) {
            try {
                client.freigeben(eingabe.sperre());
            } catch (KlassifizierungClient.ArchivFehler e) {
                fehler.println("Eine Sperre konnte nicht freigegeben werden (" + e.code() + ").");
                erfolgreich = false;
            }
        }
        return erfolgreich;
    }

    private static void verzeichnisLoeschen(Path verzeichnis) throws IOException {
        if (Files.exists(verzeichnis, LinkOption.NOFOLLOW_LINKS)) {
            try (var eintraege = Files.list(verzeichnis)) {
                for (Path eintrag : eintraege.toList()) {
                    Files.deleteIfExists(eintrag);
                }
            }
            Files.deleteIfExists(verzeichnis);
        }
    }

    private static void verzeichnisbaumLoeschen(Path verzeichnis) throws IOException {
        Files.walkFileTree(verzeichnis, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path datei, BasicFileAttributes attribute) throws IOException {
                Files.delete(datei);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path ordner, IOException fehler) throws IOException {
                if (fehler != null) {
                    throw fehler;
                }
                Files.delete(ordner);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
