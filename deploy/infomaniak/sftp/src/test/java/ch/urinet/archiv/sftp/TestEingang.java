package ch.urinet.archiv.sftp;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.server.SshServer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Startet den Scan-Eingang in-process an einem freien Port, mit Schlüsseln, die nur für den Test erzeugt werden
 * (nie im Repo). Mehrere Benutzer machen die Trennung der Wurzeln prüfbar.
 */
final class TestEingang implements AutoCloseable {

    static final Duration WARTEN = Duration.ofSeconds(10);

    final Path wurzel;
    final KeyPair scanner;
    final KeyPair andere;
    final List<String> log = Collections.synchronizedList(new ArrayList<>());
    final SshServer server;
    final SshClient client;

    TestEingang(Path verzeichnis, List<String> aeltereVerfahren) throws IOException, GeneralSecurityException {
        this(verzeichnis, aeltereVerfahren, false);
    }

    TestEingang(Path verzeichnis, List<String> aeltereVerfahren, boolean mehrereSchluessel)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, new Konfiguration(2222, verzeichnis.resolve("eingang"), verzeichnis.resolve("hostkey"),
                verzeichnis.resolve("schluessel"), aeltereVerfahren),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false,
                SftpDateisystemAccessor.KanalOeffner.dateisystem(), _ -> { }, Clock.systemUTC(), mehrereSchluessel);
    }

    TestEingang(Path verzeichnis, List<String> aeltereVerfahren,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, new Konfiguration(2222, verzeichnis.resolve("eingang"), verzeichnis.resolve("hostkey"),
                verzeichnis.resolve("schluessel"), aeltereVerfahren),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false,
                SftpDateisystemAccessor.KanalOeffner.dateisystem(), nachVeroeffentlichung);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa) throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa,
                SftpDateisystemAccessor.KanalOeffner.dateisystem());
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa, kanalOeffner, _ -> { });
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa, kanalOeffner,
                nachVeroeffentlichung, Clock.systemUTC());
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, Clock uhr) throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa,
                SftpDateisystemAccessor.KanalOeffner.dateisystem(), _ -> { }, uhr, System::nanoTime);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, Clock uhr, LongSupplier monotoneZeit) throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa,
                SftpDateisystemAccessor.KanalOeffner.dateisystem(), _ -> { }, uhr, monotoneZeit);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa, kanalOeffner, nachVeroeffentlichung,
                uhr, System::nanoTime);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr,
            LongSupplier monotoneZeit)
            throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa, kanalOeffner,
                nachVeroeffentlichung, uhr, monotoneZeit, false);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr,
            boolean mehrereSchluessel) throws IOException, GeneralSecurityException {
        this(verzeichnis, konfiguration, scannerSchluessel, rsaHost, nurSshRsa, kanalOeffner, nachVeroeffentlichung,
                uhr, System::nanoTime, mehrereSchluessel);
    }

    TestEingang(Path verzeichnis, Konfiguration konfiguration, KeyPair scannerSchluessel, boolean rsaHost,
            boolean nurSshRsa, SftpDateisystemAccessor.KanalOeffner kanalOeffner,
            SftpDateisystemAccessor.NachVeroeffentlichung nachVeroeffentlichung, Clock uhr,
            LongSupplier monotoneZeit, boolean mehrereSchluessel) throws IOException, GeneralSecurityException {
        wurzel = verzeichnis.resolve("eingang");
        scanner = scannerSchluessel;
        andere = KeyUtils.generateKeyPair(KeyPairProvider.ECDSA_SHA2_NISTP256, 256);
        Path host = verzeichnis.resolve("hostkey");
        try (OutputStream out = Files.newOutputStream(host)) {
            OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(
                    KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), "test", null, out);
            if (rsaHost) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(
                        KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048), "test", null, out);
            }
        }
        Path schluessel = verzeichnis.resolve("schluessel");
        String ersatzschluessel = mehrereSchluessel
                ? "scan-test " + PublicKeyEntry.toString(andere.getPublic()) + " ersatzgeraet\n"
                : "";
        Files.writeString(schluessel, "# Testschlüssel\n"
                + "scan-urinet " + PublicKeyEntry.toString(scanner.getPublic()) + " geraet\n"
                + "scan-test " + PublicKeyEntry.toString(scanner.getPublic()) + " geraet\n"
                + ersatzschluessel
                + "scan-andere " + PublicKeyEntry.toString(andere.getPublic()) + "\n", StandardCharsets.UTF_8);
        Konfiguration effektiveKonfiguration = new Konfiguration(konfiguration.port(), wurzel, host, schluessel,
                konfiguration.aeltereVerfahren(), konfiguration.maxFehlanmeldungen(),
                konfiguration.fehlanmeldeFenster(), konfiguration.fehlanmeldeSperre(),
                konfiguration.sitzungsLeerlauf(), konfiguration.sitzungsMaxDauer(), konfiguration.maxSitzungen(),
                konfiguration.maxDateigroesseBytes(), konfiguration.maxDateienProSitzung(),
                konfiguration.maxGesamtgroesseProSitzungBytes(), konfiguration.maxSitzungenProStunde());
        server = ScanServer.bauen(effektiveKonfiguration, new JsonLog(log::add), kanalOeffner,
                nachVeroeffentlichung, uhr, monotoneZeit).server();
        server.setPort(0);
        server.start();
        client = SshClient.setUpDefaultClient();
        client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
        if (nurSshRsa) {
            client.setSignatureFactories(List.of(BuiltinSignatures.rsa));
        }
        client.start();
    }

    ClientSession verbinden(String benutzer) throws IOException {
        return client.connect(benutzer, "127.0.0.1", server.getPort()).verify(WARTEN).getSession();
    }

    ClientSession anmelden(String benutzer, KeyPair schluessel) throws IOException {
        ClientSession session = verbinden(benutzer);
        try {
            session.addPublicKeyIdentity(schluessel);
            session.auth().verify(WARTEN);
            return session;
        } catch (IOException | RuntimeException fehler) {
            session.close(true);
            throw fehler;
        }
    }

    /** Wartet, bis eine Log-Zeile den Text enthält (der Server schreibt nach der Antwort an den Client). */
    String logZeile(String enthaelt) throws InterruptedException {
        long ende = System.nanoTime() + WARTEN.toNanos();
        while (System.nanoTime() < ende) {
            for (String zeile : logSnapshot()) {
                if (zeile.contains(enthaelt)) {
                    return zeile;
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Keine Log-Zeile mit " + enthaelt + " in " + logSnapshot());
    }

    List<String> logSnapshot() {
        synchronized (log) {
            return List.copyOf(log);
        }
    }

    @Override
    public void close() throws IOException {
        client.stop();
        server.stop(true);
    }
}
