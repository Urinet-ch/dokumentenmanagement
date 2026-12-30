package ch.urinet.archiv.stapel;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sftp.JsonLog;
import ch.urinet.archiv.sftp.Konfiguration;
import ch.urinet.archiv.sftp.ScanServer;
import ch.urinet.archiv.stapel.application.ScanDateien;
import ch.urinet.archiv.stapel.application.ScanStabilitaet;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.inject.Inject;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.client.auth.keyboard.UserInteraction;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zum Scan-Eingang (Spec 09, Requirements 1.2 bis 1.5 und 1.7). Der Dienst {@code sftp} aus
 * {@code deploy/infomaniak/sftp} läuft in-process mit dem MINA-Client als Gegenstelle; Schlüssel und Dateien sind
 * synthetisch, liegen in einem Temp-Ordner und werden aufgeräumt.
 */
public class ScanEingangSchritte {

    private static final Duration WARTEN = Duration.ofSeconds(10);
    private static final byte[] INHALT = "%PDF-1.7\n% synthetischer Teststapel\n".getBytes(StandardCharsets.US_ASCII);

    private Path verzeichnis;
    private SshServer server;
    private SshClient client;
    private final Map<String, KeyPair> schluessel = new LinkedHashMap<>();
    private final List<String> log = Collections.synchronizedList(new ArrayList<>());
    private ClientSession session;
    private boolean angenommen;
    @Inject
    private ScanWorkerTestSupport worker;
    private final Map<String, Path> hochgeladeneDateien = new LinkedHashMap<>();
    private final Map<String, String> hashes = new LinkedHashMap<>();
    private boolean sshRsa;

    @Before("@infra-scan-eingang-ssh-rsa")
    public void sshRsaKonfigurieren() {
        sshRsa = true;
    }

    @Angenommen("der Scan-Eingang läuft mit den Benutzern «{word}» und «{word}»")
    public void eingangLaeuft(String erster, String zweiter) throws IOException, GeneralSecurityException {
        verzeichnis = Files.createTempDirectory("scan-eingang");
        StringBuilder zeilen = new StringBuilder();
        for (String benutzer : List.of(erster, zweiter)) {
            KeyPair paar = sshRsa
                    ? KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048)
                    : KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);
            schluessel.put(benutzer, paar);
            zeilen.append(benutzer).append(' ').append(PublicKeyEntry.toString(paar.getPublic())).append('\n');
        }
        Path datei = Files.writeString(verzeichnis.resolve("schluessel"), zeilen, StandardCharsets.UTF_8);
        Path host = verzeichnis.resolve("hostkey");
        try (OutputStream out = Files.newOutputStream(host)) {
            OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(
                    KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), "test", null, out);
            if (sshRsa) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(
                        KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048), "test", null, out);
            }
        }
        Konfiguration konfiguration = new Konfiguration(2222, verzeichnis.resolve("eingang"), host, datei,
                sshRsa ? List.of("ssh-rsa") : List.of());
        server = ScanServer.bauen(konfiguration, new JsonLog(log::add)).server();
        server.setPort(0);
        server.start();
        client = SshClient.setUpDefaultClient();
        client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
        if (sshRsa) {
            client.setSignatureFactories(List.of(BuiltinSignatures.rsa));
        }
        client.start();
    }

    @After
    public void aufraeumen() {
        assertAll("Scan-Eingang zurücksetzen",
                () -> worker.aufraeumen(verzeichnis == null ? null : verzeichnis.resolve("eingang")),
                () -> { if (client != null) client.stop(); },
                () -> { if (server != null) server.stop(true); },
                () -> {
                    if (verzeichnis != null) {
                        try (Stream<Path> pfade = Files.walk(verzeichnis)) {
                            assertAll("Scan-Dateien entfernen", pfade.sorted(Comparator.reverseOrder())
                                    .<Executable>map(pfad -> () -> Files.delete(pfad)));
                        }
                    }
                },
                () -> { hochgeladeneDateien.clear(); hashes.clear(); });
    }

    @Wenn("sich «{word}» mit seinem Schlüssel anmeldet")
    public void mitSchluessel(String benutzer) throws IOException {
        anmelden(benutzer, s -> s.addPublicKeyIdentity(schluessel.get(benutzer)));
    }

    @Wenn("sich «{word}» mit dem Schlüssel von «{word}» anmeldet")
    public void mitFremdemSchluessel(String benutzer, String anderer) throws IOException {
        anmelden(benutzer, s -> s.addPublicKeyIdentity(schluessel.get(anderer)));
    }

    @Wenn("sich «{word}» mit einem Passwort anmeldet")
    public void mitPasswort(String benutzer) throws IOException {
        anmelden(benutzer, s -> s.addPasswordIdentity("geheim"));
    }

    @Wenn("sich «{word}» mit Keyboard-Interactive anmeldet")
    public void mitKeyboardInteractive(String benutzer) throws IOException {
        anmelden(benutzer, s -> {
            s.setUserAuthFactories(List.of(new UserAuthKeyboardInteractiveFactory()));
            s.setUserInteraction(new UserInteraction() {
                @Override
                public String[] interactive(ClientSession c, String name, String instruction, String lang,
                        String[] prompt, boolean[] echo) {
                    String[] antworten = new String[prompt.length];
                    Arrays.fill(antworten, "geheim");
                    return antworten;
                }

                @Override
                public String getUpdatedPassword(ClientSession c, String prompt, String lang) {
                    return null;
                }
            });
        });
    }

    @Dann("ist die Anmeldung angenommen")
    public void anmeldungAngenommen() {
        assertThat(angenommen).isTrue();
    }

    @Dann("ist die Anmeldung abgelehnt")
    public void anmeldungAbgelehnt() {
        assertThat(angenommen).isFalse();
    }

    @Dann("das Log des Scan-Eingangs nennt für «{word}» eine angenommene und eine abgelehnte Anmeldung")
    public void logAnmeldungen(String benutzer) throws InterruptedException {
        assertThat(logZeile("\"ergebnis\":\"angenommen\"")).contains("\"benutzer\":\"" + benutzer + "\"",
                "\"adresse\":\"127.0.0.1\"");
        assertThat(logZeile("\"ergebnis\":\"abgelehnt\"")).contains("\"ereignis\":\"anmeldung\"");
    }

    @Dann("lehnt der Scan-Eingang eine Shell ab")
    public void shellAbgelehnt() throws IOException {
        CoreModuleProperties.REQUEST_SHELL_REPLY.set(session, true);
        try (ChannelShell shell = session.createShellChannel()) {
            assertAbgelehnt(shell);
        }
    }

    @Dann("lehnt der Scan-Eingang den Befehl «{}» ab")
    public void befehlAbgelehnt(String befehl) throws IOException {
        CoreModuleProperties.REQUEST_EXEC_REPLY.set(session, true);
        try (ChannelExec exec = session.createExecChannel(befehl)) {
            assertAbgelehnt(exec);
        }
    }

    @Dann("lehnt der Scan-Eingang eine Weiterleitung von Ports ab")
    public void weiterleitungAbgelehnt() throws IOException {
        SshdSocketAddress ziel = new SshdSocketAddress("127.0.0.1", server.getPort());
        try (var direkt = session.createDirectTcpipChannel(new SshdSocketAddress("127.0.0.1", 0), ziel)) {
            assertThatThrownBy(() -> direkt.open().verify(WARTEN)).isInstanceOf(IOException.class);
        }
        assertThatThrownBy(() -> session.startRemotePortForwarding(new SshdSocketAddress("127.0.0.1", 0), ziel))
                .isInstanceOf(IOException.class);
    }

    @Dann("zeigt die Wurzel von «{word}» nur die Ordner «{}»")
    public void wurzelZeigt(String benutzer, String ordner) throws IOException {
        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            List<String> namen = StreamSupport.stream(sftp.readDir("/").spliterator(), false)
                    .map(SftpClient.DirEntry::getFilename).filter(n -> !n.equals(".") && !n.equals("..")).sorted()
                    .toList();
            assertThat(namen).containsExactly(ordner.split(",\\s*"));
            assertThatThrownBy(() -> sftp.canonicalPath("/../..")).isInstanceOf(IOException.class);
        }
        assertThat(session.getUsername()).isEqualTo(benutzer);
    }

    @Wenn("«{word}» die Datei «{}» hochlädt")
    public void hochladen(String benutzer, String pfad) throws IOException {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        hochladen(pfad, INHALT);
        Path lokal = verzeichnis.resolve("scan-inhalt.pdf");
        Files.write(lokal, INHALT);
        String name = Path.of(pfad).getFileName().toString();
        Path ziel = verzeichnis.resolve("eingang").resolve(benutzer)
                .resolve(Path.of(pfad).getParent().getFileName().toString()).resolve(name);
        hochgeladeneDateien.put(name, ziel);
        hashes.put(name, worker.sha256(lokal));
    }

    @Wenn("die Datei «{}» liegt direkt im Scan-Eingang im Profil «{word}»")
    public void temporaereDateiDirektAblegen(String name, String profil) throws IOException {
        Path ziel = verzeichnis.resolve("eingang/scan-urinet").resolve(profil).resolve(name);
        Files.write(ziel, INHALT);
        hochgeladeneDateien.put(name, ziel);
    }

    @Wenn("«{word}» die Datei «{}» hochzuladen versucht")
    public void hochladenVersuchen(String benutzer, String pfad) {
        try {
            hochladen(benutzer, pfad);
        } catch (IOException erwartet) {
            // Der Pfad liegt in der eigenen Wurzel und existiert dort nicht
        }
    }

    @Dann("liegt die Datei «{}» im Ordner «{word}» von «{word}»")
    public void dateiLiegt(String name, String ordner, String benutzer) {
        assertThat(verzeichnis.resolve("eingang").resolve(benutzer).resolve(ordner).resolve(name))
                .hasBinaryContent(INHALT);
    }

    @Dann("das Log des Scan-Eingangs nennt die Datei «{}» im Unterordner «{word}» mit ihrer Grösse")
    public void logDatei(String name, String ordner) throws InterruptedException {
        assertThat(logZeile("\"ereignis\":\"datei\"")).contains("\"dateiname\":\"" + name + "\"",
                "\"unterordner\":\"" + ordner + "\"", "\"groesse\":" + INHALT.length)
                .doesNotContain("synthetisch", verzeichnis.toString());
    }

    @Dann("kann «{word}» keine Dateien lesen, löschen, umbenennen oder ergänzen")
    public void dateienNichtLesenOderVeraendern(String benutzer) throws IOException {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        Files.writeString(verzeichnis.resolve("eingang/scan-vhf-gsk/stapel/fremd.pdf"), "synthetisch");
        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            List<org.assertj.core.api.ThrowableAssert.ThrowingCallable> aktionen = List.of(
                    () -> lesen(sftp, "/stapel/eigen.pdf"),
                    () -> lesen(sftp, "/../scan-vhf-gsk/stapel/fremd.pdf"),
                    () -> sftp.remove("/stapel/eigen.pdf"),
                    () -> sftp.rename("/stapel/eigen.pdf", "/stapel/neu.pdf"),
                    () -> sftp.mkdir("/stapel/neu"),
                    () -> sftp.link("/stapel/link.pdf", "/stapel/eigen.pdf", true),
                    () -> sftp.write("/stapel/eigen.pdf"));
            for (var aktion : aktionen) {
                assertThatThrownBy(aktion).isInstanceOf(IOException.class);
            }
        }
    }

    @Dann("das Log des Scan-Eingangs nennt eine RSA-Signatur")
    public void logRsaSignatur() throws InterruptedException {
        assertThat(logZeile("\"ergebnis\":\"angenommen\"")).contains("\"schluesseltyp\":\"ssh-rsa\"");
    }

    @Dann("liegt im Eingang von «{word}» keine Datei")
    public void keineDatei(String benutzer) throws IOException {
        try (Stream<Path> pfade = Files.walk(verzeichnis.resolve("eingang").resolve(benutzer))) {
            assertThat(pfade.filter(Files::isRegularFile)).isEmpty();
        }
    }

    @Angenommen("der Scan-Worker ist bereit")
    public void scanWorkerBereit() throws Exception {
        worker.vorbereiten();
        if (session == null) {
            anmelden("scan-urinet", s -> s.addPublicKeyIdentity(schluessel.get("scan-urinet")));
        }
    }

    @Wenn("«{word}» lädt den Scan «{word}» im Profil «{word}» hoch")
    public void scanHochladen(String benutzer, String name, String profil) throws Exception {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        byte[] daten = worker.pdf();
        Files.write(verzeichnis.resolve(name + ".pdf"), daten);
        hashes.put(name, worker.sha256(verzeichnis.resolve(name + ".pdf")));
        hochgeladeneDateien.put(name, verzeichnis.resolve("eingang").resolve(benutzer)
                .resolve(profil).resolve(name + ".pdf"));
        hochladen("/" + profil + "/" + name + ".pdf", daten);
    }

    @Wenn("«{word}» lädt einen mehrseitigen Scan «{word}» im Profil «{word}» hoch")
    public void mehrseitigenScanHochladen(String benutzer, String name, String profil) throws Exception {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        byte[] daten = worker.rundlaufPdf();
        Path lokal = Files.write(verzeichnis.resolve(name + ".pdf"), daten);
        hashes.put(name, worker.sha256(lokal));
        hochgeladeneDateien.put(name, verzeichnis.resolve("eingang").resolve(benutzer)
                .resolve(profil).resolve(name + ".pdf"));
        hochladen("/" + profil + "/" + name + ".pdf", daten);
    }

    @Wenn("die Analyse und die eingereihte Trennung für «{word}» ausgeführt werden")
    public void stapelVerarbeiten(String name) throws Exception {
        worker.analysierenUndTrennen(new MandantCode("urinet"), hashes.get(name));
    }

    @Dann("entstehen für «{word}» im Profil «{word}» genau {int} Dokumente mit Scan-Herkunft")
    public void dokumentePruefen(String name, String profil, int anzahl) throws Exception {
        worker.dokumentePruefen(new MandantCode("urinet"), hashes.get(name),
                profil.toUpperCase(java.util.Locale.ROOT), anzahl);
    }

    @Wenn("«{word}» lädt denselben Scan «{word}» erneut als «{word}» im Profil «{word}» hoch")
    public void scanErneutHochladen(String benutzer, String ursprung, String name, String profil) throws Exception {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        Path lokal = verzeichnis.resolve(ursprung + ".pdf");
        byte[] daten = Files.readAllBytes(lokal);
        hashes.put(name, hashes.get(ursprung));
        hochgeladeneDateien.put(name, verzeichnis.resolve("eingang").resolve(benutzer)
                .resolve(profil).resolve(name + ".pdf"));
        hochladen("/" + profil + "/" + name + ".pdf", daten);
    }

    @Wenn("«{word}» lädt eine ungültige PDF «{word}» im Profil «{word}» hoch")
    public void ungueltigHochladen(String benutzer, String name, String profil) throws Exception {
        assertThat(session.getUsername()).isEqualTo(benutzer);
        byte[] daten = "%PDF-ungültiger synthetischer Test".getBytes(StandardCharsets.UTF_8);
        Files.write(verzeichnis.resolve(name + ".pdf"), daten);
        hashes.put(name, worker.sha256(verzeichnis.resolve(name + ".pdf")));
        hochgeladeneDateien.put(name, verzeichnis.resolve("eingang").resolve(benutzer)
                .resolve(profil).resolve(name + ".pdf"));
        hochladen("/" + profil + "/" + name + ".pdf", daten);
    }

    @Wenn("der Worker den Scan-Eingang beobachtet")
    public void workerBeobachtet() throws IOException {
        worker.beobachten(verzeichnis.resolve("eingang"));
    }

    @Wenn("der Worker nach 30 Sekunden erneut abruft")
    public void workerNachRuhezeit() throws IOException {
        worker.nachRuhezeit();
    }

    @Wenn("sich der Scan «{word}» vor Ablauf der Ruhezeit verändert")
    public void scanWirdInstabil(String name) throws IOException {
        Path datei = hochgeladeneDateien.get(name);
        Files.setLastModifiedTime(datei, FileTime.from(Instant.now().plusSeconds(2)));
    }

    @Wenn("der Worker weitere 30 Sekunden später abruft")
    public void workerNachWeitererRuhezeit() throws IOException {
        worker.nachWeitererRuhezeit();
    }

    @Dann("ist der Scan «{word}» noch im Eingang und nicht übernommen")
    public void scanNochImEingang(String name) throws Exception {
        String schluessel = ohnePdf(name);
        Path datei = hochgeladeneDateien.getOrDefault(name, hochgeladeneDateien.get(schluessel));
        assertThat(datei).isNotNull();
        assertThat(Files.exists(datei)).isTrue();
        if (hashes.containsKey(schluessel)) {
            assertThat(worker.stapelAnzahl(new MandantCode("urinet"), hashes.get(schluessel))).isZero();
        }
    }

    @Dann("ist der Scan «{word}» aus dem Eingang entfernt")
    public void scanEntfernt(String name) {
        String schluessel = ohnePdf(name);
        Path datei = hochgeladeneDateien.getOrDefault(name, hochgeladeneDateien.get(schluessel));
        assertThat(datei).isNotNull();
        assertThat(Files.exists(datei)).isFalse();
    }

    @Dann("bleibt die temporäre Datei «{word}» im Eingang")
    public void temporaereDateiBleibt(String name) {
        assertThat(Files.exists(hochgeladeneDateien.get(name))).isTrue();
    }

    @Dann("ist für den Scan «{word}» der Empfang mit Prüfsumme protokolliert")
    public void empfangProtokolliert(String name) throws Exception {
        assertThat(worker.protokollAnzahl(new MandantCode("urinet"), "STAPEL_EMPFANGEN", hashes.get(name)))
                .isEqualTo(1);
    }

    @Dann("ist der Scan «{word}» im Mandanten «{word}» als Profil «{word}» gespeichert")
    public void scanGespeichert(String name, String mandant, String profil) throws Exception {
        MandantCode code = new MandantCode(mandant);
        assertThat(worker.stapelAnzahl(code, hashes.get(name))).isEqualTo(1);
        assertThat(worker.profil(code, hashes.get(name))).isEqualTo(profil.toUpperCase(java.util.Locale.ROOT));
    }

    @Dann("ist für den Scan «{word}» ein Analyseauftrag im Mandanten «{word}» eingereiht")
    public void analyseAuftrag(String name, String mandant) throws Exception {
        assertThat(worker.analyseAuftraege(new MandantCode(mandant), hashes.get(name))).isEqualTo(1);
    }

    @Dann("ist für den Scan «{word}» im Mandanten «{word}» noch kein Einzeldokument angelegt")
    public void keineDokumenteAusStapel(String name, String mandant) throws Exception {
        assertThat(worker.dokumenteAusStapel(new MandantCode(mandant), hashes.get(name))).isZero();
    }

    @Dann("ist der Scan «{word}» als Dublette protokolliert")
    public void scanDublette(String name) throws Exception {
        assertThat(worker.dublettenProtokoll(new MandantCode("urinet"), hashes.get(name))).isEqualTo(1);
    }

    @Dann("liegt der ungültige Scan «{word}» im Fehlerordner und der Alarm ist vorgemerkt")
    public void fehlerAlarm(String name) throws Exception {
        Path ordner = hochgeladeneDateien.get(name).getParent().getParent().resolve("fehler");
        try (Stream<Path> dateien = Files.list(ordner)) {
            assertThat(dateien.filter(p -> p.toString().endsWith(".pdf"))).hasSize(1);
        }

        UUID id = worker.stapelId(new MandantCode("urinet"), hashes.get(name));
        assertThat(worker.alarmVorhanden(new MandantCode("urinet"), id, "PDF")).isTrue();
    }

    @Dann("ist der Scan «{word}» im Mandanten «{word}» abgelegt")
    public void scanImMandanten(String name, String mandant) throws Exception {
        assertThat(worker.stapelAnzahl(new MandantCode(mandant), hashes.get(name))).isEqualTo(1);
    }

    private void hochladen(String pfad, byte[] daten) throws IOException {
        String benutzer = session.getUsername();
        anmelden(benutzer, s -> s.addPublicKeyIdentity(schluessel.get(benutzer)));
        assertThat(angenommen).isTrue();
        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             OutputStream out = sftp.write(pfad)) {
            out.write(daten);
        }
    }

    private static String ohnePdf(String name) {
        return name.endsWith(".pdf") ? name.substring(0, name.length() - 4) : name;
    }

    @Dann("wird nur der unveränderte Scan nach der Ruhezeit für den Mandanten «{word}» angeboten")
    public void scanNachRuhezeit(String mandant) throws IOException {
        var dateien = new ScanDateien(verzeichnis.resolve("eingang"),
                ScanVerzeichnisse.lesen("scan-urinet=urinet,scan-vhf-gsk=vhf-gsk"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*[.]tmp")));
        List<String> angeboten = new ArrayList<>();
        Instant jetzt = Instant.now();
        ScanDateien.Empfang empfang = (m, profil, datei, attr) ->
                angeboten.add(m.wert() + ":" + profil + ":" + datei.getFileName());
        dateien.abrufen(jetzt, empfang);
        dateien.abrufen(jetzt.plusSeconds(29), empfang);
        assertThat(angeboten).isEmpty();
        dateien.abrufen(jetzt.plusSeconds(30), empfang);
        assertThat(angeboten).containsExactly(mandant + ":STAPEL:scan-0001.pdf");
    }

    private interface Anmeldung {
        void vorbereiten(ClientSession session) throws IOException;
    }

    private void anmelden(String benutzer, Anmeldung art) throws IOException {
        if (session != null) {
            session.close(true);
        }
        session = client.connect(benutzer, "127.0.0.1", server.getPort()).verify(WARTEN).getSession();
        art.vorbereiten(session);
        try {
            session.auth().verify(WARTEN);
            angenommen = true;
        } catch (IOException abgelehnt) {
            angenommen = false;
        }
    }

    private String logZeile(String enthaelt) throws InterruptedException {
        long ende = System.nanoTime() + WARTEN.toNanos();
        while (System.nanoTime() < ende) {
            synchronized (log) {
                for (String zeile : log) {
                    if (zeile.contains(enthaelt)) {
                        return zeile;
                    }
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Keine Log-Zeile mit " + enthaelt);
    }

    private static void lesen(SftpClient sftp, String pfad) throws IOException {
        try (InputStream input = sftp.read(pfad)) {
            input.read();
        }
    }

    /** Öffnen scheitert oder der Kanal schliesst, ohne etwas auszuführen. */
    private static void assertAbgelehnt(ClientChannel kanal) {
        boolean offen;
        try {
            kanal.open().verify(WARTEN);
            offen = true;
        } catch (IOException | RuntimeException abgelehnt) {
            offen = false;
        }
        if (offen) {
            assertThat(kanal.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), WARTEN))
                    .contains(ClientChannelEvent.CLOSED);
        }
        assertThat(kanal.getExitStatus()).isNull();
    }
}
