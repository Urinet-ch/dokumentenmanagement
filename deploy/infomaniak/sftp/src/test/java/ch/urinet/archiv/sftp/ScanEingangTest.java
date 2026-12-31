package ch.urinet.archiv.sftp;

import org.apache.sshd.client.auth.keyboard.UserAuthKeyboardInteractiveFactory;
import org.apache.sshd.client.auth.keyboard.UserInteraction;
import org.apache.sshd.client.channel.ChannelExec;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.SshException;
import org.apache.sshd.common.kex.BuiltinDHFactories;
import org.apache.sshd.common.kex.KexProposalOption;
import org.apache.sshd.client.ClientBuilder;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.core.CoreModuleProperties;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Scan-Eingang mit dem MINA-Client in-process: Authentifizierung, Protokoll, Dateirechte und Dateiveröffentlichung.
 */
class ScanEingangTest {

    @TempDir
    Path tmp;

    private TestEingang eingang;

    @AfterEach
    void stoppen() throws IOException {
        if (eingang != null) {
            eingang.close();
        }
    }

    private TestEingang starten(List<String> aeltere) throws Exception {
        eingang = new TestEingang(tmp, aeltere);
        return eingang;
    }

    @Test
    void uploadInStapelGelingtUndWirdProtokolliert() throws Exception {
        TestEingang e = starten(List.of());
        byte[] inhalt = "%PDF-1.7\n% synthetischer Teststapel\n".getBytes();
        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            OutputStream out = sftp.write("/stapel/scan-0001.pdf");
            out.write(inhalt);
            assertThat(e.wurzel.resolve("scan-test/stapel/scan-0001.pdf")).doesNotExist();
            assertThat(sftp.readDir("/stapel")).noneMatch(entry -> entry.getFilename().contains(".part"));
            out.close();
            assertThat(e.wurzel.resolve("scan-test/stapel/scan-0001.pdf")).hasBinaryContent(inhalt);
            assertThat(sftp.readDir("/stapel")).anyMatch(entry -> entry.getFilename().equals("scan-0001.pdf"));
            assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        }
        String datei = e.logZeile("\"ereignis\":\"datei\"");
        assertThat(datei).contains("\"benutzer\":\"scan-test\"", "\"unterordner\":\"stapel\"",
                "\"dateiname\":\"scan-0001.pdf\"", "\"groesse\":" + inhalt.length).doesNotContain("synthetisch");
        assertThat(e.logZeile("\"ergebnis\":\"angenommen\"")).contains("\"benutzer\":\"scan-test\"",
                "\"adresse\":\"127.0.0.1\"", "\"schluesseltyp\":\"ssh-ed25519\"");
        assertThat(String.join("\n", e.logSnapshot())).doesNotContain(tmp.toString());
    }

    @Test
    @Timeout(15)
    void grossesSchreibpaketPasstInsUebertragungsfenster() throws Exception {
        TestEingang e = starten(List.of());
        byte[] daten = new byte[256 * 1024];
        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             SftpClient.CloseableHandle handle = sftp.open("/stapel/gross.pdf",
                     EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create))) {
            sftp.write(handle, 0, daten, 0, daten.length);
        }
        assertThat(Files.size(e.wurzel.resolve("scan-test/stapel/gross.pdf"))).isEqualTo(daten.length);
    }

    @Test
    void workerKannDateiSofortNachVeroeffentlichungUebernehmen() throws Exception {
        Konfiguration k = konfiguration(List.of(), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false, SftpDateisystemAccessor.KanalOeffner.dateisystem(), Files::delete);
        eingang = e;
        Path ziel = e.wurzel.resolve("scan-test/stapel/sofort-uebernommen.pdf");

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            try (OutputStream out = sftp.write("/stapel/sofort-uebernommen.pdf")) {
                out.write("%PDF-1.7".getBytes());
            }
        }

        assertThat(ziel).doesNotExist();
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"ereignis\":\"datei\"")).contains("\"groesse\":8", "\"ergebnis\":\"ok\"");
        assertThat(e.logSnapshot().stream()
                .noneMatch(zeile -> zeile.contains("\"ergebnis\":\"unvollstaendig\""))).isTrue();
    }

    @Test
    void dateienKoennenNichtGelesenGeloeschtUmbenanntOderErweitertWerden() throws Exception {
        TestEingang e = starten(List.of());
        Path eigeneDatei = e.wurzel.resolve("scan-test/stapel/fertig.pdf");
        Path fremdeDatei = e.wurzel.resolve("scan-andere/stapel/fremd.pdf");
        Files.writeString(eigeneDatei, "synthetische Datei");
        Files.writeString(fremdeDatei, "synthetische Fremddatei");

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            List<Runnable> verboteneAktionen = List.of(
                    () -> assertThatThrownBy(() -> sftp.remove("/stapel/fertig.pdf")).isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> sftp.mkdir("/stapel/neu")).isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> sftp.rename("/stapel/fertig.pdf", "/stapel/neu.pdf"))
                            .isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> sftp.link("/stapel/link.pdf", "/stapel/fertig.pdf", true))
                            .isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> sftp.link("/stapel/link.pdf", "/stapel/fertig.pdf", false))
                            .isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> sftp.write("/../scan-andere/stapel/ausserhalb.pdf"))
                            .isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> lese(sftp, "/stapel/fertig.pdf")).isInstanceOf(IOException.class),
                    () -> assertThatThrownBy(() -> lese(sftp, "/../scan-andere/stapel/fremd.pdf"))
                            .isInstanceOf(IOException.class));
            for (Runnable aktion : verboteneAktionen) {
                aktion.run();
            }
        }
        assertThat(eigeneDatei).hasContent("synthetische Datei");
        assertThat(fremdeDatei).hasContent("synthetische Fremddatei");
        assertThat(e.wurzel.resolve("scan-andere/stapel/ausserhalb.pdf")).doesNotExist();
        assertThat(e.wurzel.resolve("scan-test/stapel/neu.pdf")).doesNotExist();
    }

    @Test
    void unterordnerJeBenutzerBeimStartAngelegt() throws Exception {
        TestEingang e = starten(List.of());
        for (String benutzer : List.of("scan-test", "scan-andere")) {
            for (String ordner : List.of("stapel", "einzeln", "glas")) {
                assertThat(e.wurzel.resolve(benutzer).resolve(ordner)).isDirectory();
            }
        }
        assertThat(e.wurzel.resolve("scan-test/fehler")).doesNotExist();
    }

    @Test
    void wurzelJeBenutzerOhneWegNachAussen() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            assertThatThrownBy(() -> sftp.canonicalPath("/../..")).isInstanceOf(IOException.class);
            assertThatThrownBy(() -> sftp.write("/../scan-andere/stapel/fremd.pdf"))
                    .isInstanceOf(IOException.class);
        }
        try (var dateien = Files.list(e.wurzel.resolve("scan-andere/stapel"))) {
            assertThat(dateien).isEmpty();
        }
    }

    @Test
    void fremderSchluesselAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.verbinden("scan-test")) {
            session.addPublicKeyIdentity(e.andere);
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(SshException.class);
        }
        assertThat(e.logZeile("\"ergebnis\":\"abgelehnt\"")).contains("\"benutzer\":\"scan-test\"");
    }

    @Test
    void erfolgreicheSitzungenJeBenutzerWerdenJeStundeBegrenztUndAblehnungProtokolliert() throws Exception {
        TestUhr uhr = new TestUhr(Instant.parse("2026-12-04T07:00:00Z"));
        Konfiguration k = konfiguration(List.of(), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024, 1, 1024, 1);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false, uhr, uhr::monotoneNanos);
        eingang = e;

        try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
        long erfolgreicheAnmeldungen = e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ergebnis\":\"angenommen\"")).count();
        try (ClientSession abgelehnt = e.verbinden("scan-urinet")) {
            abgelehnt.addPublicKeyIdentity(e.scanner);
            try {
                abgelehnt.auth().verify(TestEingang.WARTEN);
            } catch (IOException erwartet) {
                // Die Gegenseite protokolliert die Ablehnung nach dem erfolgreichen Schlüsselnachweis.
            }
            warteBis(() -> !abgelehnt.isOpen());
            assertThatThrownBy(() -> SftpClientFactory.instance().createSftpClient(abgelehnt))
                    .isInstanceOfAny(IOException.class, IllegalStateException.class);
        }
        assertThat(e.logZeile("\"grund\":\"sitzungskontingent\"")).contains("\"benutzer\":\"scan-urinet\"",
                "\"ergebnis\":\"abgelehnt\"");
        assertThat(e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ergebnis\":\"angenommen\"")).count())
                .isEqualTo(erfolgreicheAnmeldungen);
        assertThat(e.logZeile("\"ereignis\":\"sitzungskontingent_alarm\""))
                .contains("\"benutzer\":\"scan-urinet\"", "\"maxJeStunde\":1")
                .doesNotContain("\"adresse\"", "\"pfad\"");
        assertThat(e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ereignis\":\"sitzungskontingent_alarm\"")).count())
                .isEqualTo(1);
        Path alarmVerzeichnis = e.wurzel.resolve(SitzungskontingentMarkierung.VERZEICHNIS)
                .resolve("scan-urinet");
        assertThat(alarmMarkierungen(alarmVerzeichnis)).isEqualTo(1);
        String markierung = Files.readString(alarmDateien(alarmVerzeichnis).getFirst());
        assertThat(markierung).contains("\"benutzer\":\"scan-urinet\"", "\"kontingent\":1")
                .doesNotContain("\"adresse\"", "\"pfad\"");
        assertThat(e.wurzel.resolve("scan-urinet/stapel")).isEmptyDirectory();
        assertThat(e.wurzel.resolve("scan-urinet/.sftp-staging")).isEmptyDirectory();

        try (ClientSession erneutAbgelehnt = e.verbinden("scan-urinet")) {
            erneutAbgelehnt.addPublicKeyIdentity(e.scanner);
            try {
                erneutAbgelehnt.auth().verify(TestEingang.WARTEN);
            } catch (IOException erwartet) {
                // Die Gegenseite protokolliert die Ablehnung nach dem erfolgreichen Schlüsselnachweis.
            }
            warteBis(() -> !erneutAbgelehnt.isOpen());
        }
        assertThat(e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ereignis\":\"sitzungskontingent_alarm\"")).count())
                .isEqualTo(1);
        assertThat(alarmMarkierungen(alarmVerzeichnis)).isEqualTo(1);

        try (ClientSession andererBenutzer = e.anmelden("scan-test", e.scanner)) {
            assertThat(andererBenutzer.isAuthenticated()).isTrue();
        }
        try (ClientSession andererBenutzerAbgelehnt = e.verbinden("scan-test")) {
            andererBenutzerAbgelehnt.addPublicKeyIdentity(e.scanner);
            try {
                andererBenutzerAbgelehnt.auth().verify(TestEingang.WARTEN);
            } catch (IOException erwartet) {
                // Die Gegenseite protokolliert die Ablehnung nach dem erfolgreichen Schlüsselnachweis.
            }
            warteBis(() -> !andererBenutzerAbgelehnt.isOpen());
        }
        assertThat(e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ereignis\":\"sitzungskontingent_alarm\"")).count())
                .isEqualTo(2);
        assertThat(alarmMarkierungen(e.wurzel.resolve(SitzungskontingentMarkierung.VERZEICHNIS)
                .resolve("scan-test"))).isEqualTo(1);
        uhr.vorruecken(Duration.ofHours(1));
        try (ClientSession abgelaufen = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(abgelaufen.isAuthenticated()).isTrue();
        }
        try (ClientSession nachAblaufAbgelehnt = e.verbinden("scan-urinet")) {
            nachAblaufAbgelehnt.addPublicKeyIdentity(e.scanner);
            try {
                nachAblaufAbgelehnt.auth().verify(TestEingang.WARTEN);
            } catch (IOException erwartet) {
                // Die Gegenseite protokolliert die Ablehnung nach dem erfolgreichen Schlüsselnachweis.
            }
            warteBis(() -> !nachAblaufAbgelehnt.isOpen());
        }
        assertThat(e.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ereignis\":\"sitzungskontingent_alarm\"")).count())
                .isEqualTo(3);
        assertThat(alarmMarkierungen(alarmVerzeichnis)).isEqualTo(2);
    }

    private static long alarmMarkierungen(Path verzeichnis) throws IOException {
        try (var dateien = Files.list(verzeichnis)) {
            return dateien.filter(datei -> datei.getFileName().toString().endsWith(".json")).count();
        }
    }

    private static List<Path> alarmDateien(Path verzeichnis) throws IOException {
        try (var dateien = Files.list(verzeichnis)) {
            return dateien.filter(datei -> datei.getFileName().toString().endsWith(".json")).toList();
        }
    }

    @Test
    void mehrereFalscheSchluesselUndDannDerRichtigeSperrenNicht() throws Exception {
        TestEingang e = starten(List.of());
        for (int i = 1; i <= 4; i++) {
            try (ClientSession session = e.verbinden("scan-urinet")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(e.andere);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
            int erwarteteLogs = i;
            warteBis(() -> anzahlAbgelehnt(e) >= erwarteteLogs);
        }
        try (ClientSession session = e.verbinden("scan-urinet")) {
            for (int i = 0; i < 5; i++) {
                session.addPublicKeyIdentity(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256));
            }
            session.addPublicKeyIdentity(e.scanner);
            session.auth().verify(TestEingang.WARTEN);
            assertThat(session.isAuthenticated()).isTrue();
        }
    }

    @Test
    void mehrereFalscheSchluesselInEinerSitzungZaehlenEinmal() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.verbinden("scan-urinet")) {
            Session serverSitzung = serverSitzung(e, session);
            for (int i = 0; i < 5; i++) {
                session.addPublicKeyIdentity(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256));
            }
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
            session.close();
            warteBis(serverSitzung::isClosed);
        }
        e.logZeile("\"ergebnis\":\"abgelehnt\"");
        for (int i = 2; i <= 4; i++) {
            try (ClientSession session = e.verbinden("scan-urinet")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(e.andere);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
            int erwarteteLogs = i;
            warteBis(() -> anzahlAbgelehnt(e) >= erwarteteLogs);
        }
        try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
    }

    @Test
    void erfolgreicheAnmeldungSetztFehlversucheZurueck() throws Exception {
        TestEingang e = starten(List.of());
        for (int runde = 0; runde < 2; runde++) {
            for (int i = 0; i < 4; i++) {
                int erwarteteLogs = runde * 4 + i + 1;
                try (ClientSession session = e.verbinden("scan-urinet")) {
                    Session serverSitzung = serverSitzung(e, session);
                    session.addPublicKeyIdentity(e.andere);
                    assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                    session.close();
                    warteBis(serverSitzung::isClosed);
                }
                warteBis(() -> anzahlAbgelehnt(e) >= erwarteteLogs);
            }
            try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
                Session serverSitzung = serverSitzung(e, session);
                assertThat(session.isAuthenticated()).isTrue();
                session.close();
                warteBis(serverSitzung::isClosed);
            }
        }
    }

    @Test
    void langerBenutzernameWirdImLogBegrenzt() throws Exception {
        TestEingang e = starten(List.of());
        String benutzer = "scan-test" + "x".repeat(200_000);
        try (ClientSession session = e.verbinden(benutzer)) {
            session.addPublicKeyIdentity(e.andere);
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
        }
        assertThat(e.logZeile("\"ergebnis\":\"abgelehnt\""))
                .contains("\"benutzer\":\"" + benutzer.substring(0, 64) + "\"")
                .doesNotContain(benutzer.substring(0, 65));
    }

    @Test
    void gueltigerKonfigurierbarerBenutzernameWirdNichtGekuerzt() {
        String benutzer = "scan-" + "a".repeat(63);

        assertThat(SchluesselDatei.BENUTZER.matcher(benutzer).matches()).isTrue();
        assertThat(Protokoll.kuerzen(benutzer)).isEqualTo(benutzer);
    }

    @Test
    void registrierterSchluesselOhnePassendenPrivatenHebtAnmeldesperreNichtAuf() throws Exception {
        Konfiguration k = konfiguration(List.of(), 3, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false);
        eingang = e;
        KeyPair falscherPrivaterSchluessel = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);

        List<KeyPair> fehlversuche = List.of(
                new KeyPair(e.scanner.getPublic(), falscherPrivaterSchluessel.getPrivate()),
                e.andere,
                new KeyPair(e.scanner.getPublic(), falscherPrivaterSchluessel.getPrivate()));
        for (KeyPair schluessel : fehlversuche) {
            try (ClientSession session = e.verbinden("scan-test")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(schluessel);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
        }

        assertThatThrownBy(() -> {
            try (ClientSession session = e.verbinden("scan-test")) {
                session.addPublicKeyIdentity(e.scanner);
                session.auth().verify(TestEingang.WARTEN);
            }
        }).isInstanceOf(IOException.class);
    }

    @Test
    void passwortAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.verbinden("scan-test")) {
            session.addPasswordIdentity("geheim");
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(SshException.class);
        }
    }

    @Test
    void keyboardInteractiveAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.verbinden("scan-test")) {
            session.setUserAuthFactories(List.of(new UserAuthKeyboardInteractiveFactory()));
            session.setUserInteraction(new UserInteraction() {
                @Override
                public String[] interactive(ClientSession s, String name, String instruction, String lang,
                        String[] prompt, boolean[] echo) {
                    return new String[] {"geheim"};
                }

                @Override
                public String getUpdatedPassword(ClientSession s, String prompt, String lang) {
                    return null;
                }
            });
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(SshException.class);
        }
    }

    @Test
    void benutzerWirdNachWiederholtenFehlanmeldungenGesperrt() throws Exception {
        Konfiguration k = konfiguration(List.of(), 3, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false);
        eingang = e;

        for (int i = 0; i < 3; i++) {
            try (ClientSession session = e.verbinden("scan-test")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(e.andere);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
        }
        try (ClientSession session = e.verbinden("scan-test")) {
            session.addPublicKeyIdentity(e.scanner);
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
        }
        assertThat(e.logZeile("\"ergebnis\":\"gesperrt\"")).contains("\"adresse\":\"127.0.0.1\"",
                "\"benutzer\":\"scan-test\"", "\"grund\":\"anmeldesperre\"");
    }

    @Test
    void nichtAngemeldeteVerbindungenZaehlenNichtAlsFehlanmeldung() throws Exception {
        TestEingang e = starten(List.of());
        for (int i = 0; i < 10; i++) {
            Session serverSitzung;
            try (ClientSession ignored = e.verbinden("scan-urinet")) {
                serverSitzung = serverSitzung(e, ignored);
            }
            warteBis(serverSitzung::isClosed);
        }
        assertThat(e.logSnapshot()).noneMatch(zeile -> zeile.contains("\"ereignis\":\"anmeldung\""));

        try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
    }

    @Test
    void fehlversucheEinesBenutzersSperrenKeinenAnderenBenutzer() throws Exception {
        Konfiguration k = konfiguration(List.of(), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false);
        eingang = e;

        for (int i = 0; i < 5; i++) {
            try (ClientSession session = e.verbinden("scan-test")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(e.andere);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
        }
        try (ClientSession session = e.verbinden("scan-test")) {
            session.addPublicKeyIdentity(e.scanner);
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
        }

        try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
        assertThat(e.logZeile("\"ergebnis\":\"gesperrt\"")).contains("\"benutzer\":\"scan-test\"",
                "\"grund\":\"anmeldesperre\"");
    }

    @Test
    void sperreFuerScanBenutzerEndetNachSperrzeit() throws Exception {
        Konfiguration k = konfiguration(List.of(), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024);
        TestUhr uhr = new TestUhr(Instant.parse("2026-12-04T07:00:00Z"));
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false, uhr);
        eingang = e;

        for (int i = 0; i < 5; i++) {
            try (ClientSession session = e.verbinden("scan-urinet")) {
                Session serverSitzung = serverSitzung(e, session);
                session.addPublicKeyIdentity(e.andere);
                assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
                session.close();
                warteBis(serverSitzung::isClosed);
            }
        }
        try (ClientSession session = e.verbinden("scan-urinet")) {
            session.addPublicKeyIdentity(e.scanner);
            assertThatThrownBy(() -> session.auth().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
        }
        assertThat(e.logZeile("\"ergebnis\":\"gesperrt\"")).contains("\"benutzer\":\"scan-urinet\"",
                "\"grund\":\"anmeldesperre\"");

        uhr.vorruecken(Duration.ofHours(1).plusSeconds(1));
        try (ClientSession session = e.anmelden("scan-urinet", e.scanner)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
    }

    @Test
    void dateigroesseWirdBegrenztUndTeildateiVerworfen() throws Exception {
        TestEingang e = new TestEingang(tmp, konfiguration(List.of(), 5, Duration.ofMinutes(10),
                Duration.ofHours(1), Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 16),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false);
        eingang = e;

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            OutputStream out = sftp.write("/stapel/zu-gross.pdf");
            out.write(new byte[17]);
            assertThatThrownBy(out::close).isInstanceOf(IOException.class);
        }
        assertThat(e.wurzel.resolve("scan-test/stapel/zu-gross.pdf")).doesNotExist();
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"ergebnis\":\"unvollstaendig\"")).contains("\"grund\":\"dateigroesse\"");
    }

    @Test
    void schreibfehlerBeimSchliessenVerwirftTeildatei() throws Exception {
        SftpDateisystemAccessor.KanalOeffner kanalOeffner = staging -> {
            SeekableByteChannel kanal = SftpDateisystemAccessor.KanalOeffner.dateisystem().oeffnen(staging);
            return new SeekableByteChannel() {
                @Override
                public int read(ByteBuffer ziel) throws IOException {
                    return kanal.read(ziel);
                }

                @Override
                public int write(ByteBuffer quelle) throws IOException {
                    throw new IOException("synthetischer Schreibfehler");
                }

                @Override
                public long position() throws IOException {
                    return kanal.position();
                }

                @Override
                public SeekableByteChannel position(long position) throws IOException {
                    kanal.position(position);
                    return this;
                }

                @Override
                public long size() throws IOException {
                    return kanal.size();
                }

                @Override
                public SeekableByteChannel truncate(long groesse) throws IOException {
                    kanal.truncate(groesse);
                    return this;
                }

                @Override
                public boolean isOpen() {
                    return kanal.isOpen();
                }

                @Override
                public void close() throws IOException {
                    kanal.close();
                }
            };
        };
        TestEingang e = new TestEingang(tmp, konfiguration(List.of(), 5, Duration.ofMinutes(10),
                Duration.ofHours(1), Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false, kanalOeffner);
        eingang = e;

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             SftpClient.CloseableHandle handle = sftp.open("/stapel/schreibfehler.pdf",
                     EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create,
                             SftpClient.OpenMode.Truncate))) {
            byte[] daten = "%PDF-1.7".getBytes();
            assertThatThrownBy(() -> sftp.write(handle, 0, daten, 0, daten.length)).isInstanceOf(IOException.class);
        }

        assertThat(e.wurzel.resolve("scan-test/stapel/schreibfehler.pdf")).doesNotExist();
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"ergebnis\":\"unvollstaendig\"")).contains("\"grund\":\"schreibfehler\"");
    }

    @Test
    void kanalabbruchOhneHandleCloseVerwirftTeildateiBeiOffenerSitzung() throws Exception {
        TestEingang e = starten(List.of());
        Path ziel = e.wurzel.resolve("scan-test/stapel/kanalabbruch.pdf");
        try (ClientSession session = e.anmelden("scan-test", e.scanner)) {
            SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
            SftpClient.CloseableHandle handle = sftp.open("/stapel/kanalabbruch.pdf",
                    EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create,
                            SftpClient.OpenMode.Truncate));
            byte[] daten = "%PDF-1.7 partial".getBytes();
            sftp.write(handle, 0, daten, 0, daten.length);
            sftp.close();

            assertThat(session.isOpen()).isTrue();
            warteBis(() -> e.logSnapshot().stream().anyMatch(zeile ->
                    zeile.contains("\"ergebnis\":\"unvollstaendig\"")
                            && zeile.contains("\"grund\":\"kanalabbruch\""))
                    && !Files.exists(ziel) && verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging")));
        }

        assertThat(ziel).doesNotExist();
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"grund\":\"kanalabbruch\"")).contains("\"ergebnis\":\"unvollstaendig\"");
    }

    @Test
    void bestehendeZieldateiWirdBeimVeroeffentlichenNichtErsetzt() throws Exception {
        TestEingang e = starten(List.of());
        Path ziel = e.wurzel.resolve("scan-test/stapel/bereits-vorhanden.pdf");

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             SftpClient.CloseableHandle handle = sftp.open("/stapel/bereits-vorhanden.pdf",
                     EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create,
                             SftpClient.OpenMode.Truncate))) {
            byte[] daten = "%PDF-1.7 neu".getBytes();
            sftp.write(handle, 0, daten, 0, daten.length);
            Files.writeString(ziel, "synthetische bestehende Datei");
            assertThatThrownBy(handle::close).isInstanceOf(IOException.class);
        }

        assertThat(ziel).hasContent("synthetische bestehende Datei");
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"ergebnis\":\"unvollstaendig\"")).contains("\"grund\":\"schreibfehler\"");
    }

    @Test
    void dateienUndGesamtmengeJeSitzungSindBegrenzt() throws Exception {
        Konfiguration k = konfiguration(List.of(), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 16, 1, 8);
        TestEingang e = new TestEingang(tmp, k, KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256),
                false, false);
        eingang = e;

        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             SftpClient.CloseableHandle handle = sftp.open("/stapel/erste.pdf",
                     EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create,
                             SftpClient.OpenMode.Truncate))) {
            assertThatThrownBy(() -> sftp.open("/stapel/zweite.pdf",
                    EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create,
                            SftpClient.OpenMode.Truncate))).isInstanceOf(IOException.class);

            byte[] ersterTeil = new byte[4];
            sftp.write(handle, 0, ersterTeil, 0, ersterTeil.length);
            byte[] zweiterTeil = new byte[5];
            assertThatThrownBy(() -> sftp.write(handle, ersterTeil.length, zweiterTeil, 0, zweiterTeil.length))
                    .isInstanceOf(IOException.class);
        }

        assertThat(e.wurzel.resolve("scan-test/stapel/erste.pdf")).doesNotExist();
        assertThat(e.wurzel.resolve("scan-test/stapel/zweite.pdf")).doesNotExist();
        assertThat(verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging"))).isTrue();
        assertThat(e.logZeile("\"ergebnis\":\"unvollstaendig\"")).contains("\"grund\":\"sitzungsgroesse\"");
    }

    @Test
    void sitzungsabbruchMachtKeineTeildateiSichtbar() throws Exception {
        TestEingang e = starten(List.of());
        ClientSession session = e.anmelden("scan-test", e.scanner);
        SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
        OutputStream out = sftp.write("/stapel/abgebrochen.pdf");
        out.write("%PDF-1.7 partial".getBytes());
        session.close(true);
        sftp.close();

        warteBis(() -> !Files.exists(e.wurzel.resolve("scan-test/stapel/abgebrochen.pdf"))
                && verzeichnisLeer(e.wurzel.resolve("scan-test/.sftp-staging")));
        assertThat(e.wurzel.resolve("scan-test/stapel/abgebrochen.pdf")).doesNotExist();
        assertThat(e.logZeile("\"ergebnis\":\"unvollstaendig\"")).contains("\"grund\":\"sitzungsabbruch\"");
    }

    @Test
    void gesamtdauerLeerlaufUndGleichzeitigeSitzungenSindBegrenzt() throws Exception {
        TestEingang e = new TestEingang(tmp, konfiguration(List.of(), 5, Duration.ofMinutes(10),
                Duration.ofHours(1), Duration.ofMillis(250), Duration.ofMillis(500), 1, 1024),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false);
        eingang = e;

        try (ClientSession sitzung = e.verbinden("scan-test")) {
            Session serverSitzung = serverSitzung(e, sitzung);
            sitzung.addPublicKeyIdentity(e.scanner);
            sitzung.auth().verify(TestEingang.WARTEN);
            warteBis(sitzung::isClosed);
            warteBis(serverSitzung::isClosed);
        }

        try (ClientSession erste = e.anmelden("scan-test", e.scanner)) {
            assertThatThrownBy(() -> e.anmelden("scan-test", e.scanner)).isInstanceOf(IOException.class);
        }

        Files.createDirectories(tmp.resolve("gesamt"));
        TestEingang zeitlimit = new TestEingang(tmp.resolve("gesamt"), konfiguration(List.of(), 5,
                Duration.ofMinutes(10), Duration.ofHours(1), Duration.ofSeconds(5), Duration.ofMillis(250), 4, 1024),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false);
        try (ClientSession angemeldet = zeitlimit.anmelden("scan-test", zeitlimit.scanner)) {
            warteBis(angemeldet::isClosed);
        } finally {
            zeitlimit.close();
        }
    }

    @Test
    void nichtAngemeldeteSitzungenWerdenGlobalBegrenzt() throws Exception {
        TestEingang e = new TestEingang(tmp, konfiguration(List.of(), 5, Duration.ofMinutes(10),
                Duration.ofHours(1), Duration.ofMinutes(2), Duration.ofMinutes(30), 1, 1024),
                KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), false, false);
        eingang = e;

        Session ersteAmServer;
        try (ClientSession erste = e.verbinden("scan-test")) {
            ersteAmServer = serverSitzung(e, erste);
            e.logZeile("\"ereignis\":\"verfahren\"");
            ClientSession zweite;
            try {
                zweite = e.verbinden("scan-test");
            } catch (IOException abgelehnt) {
                zweite = null;
            }
            if (zweite != null) {
                try (ClientSession abgelehnte = zweite) {
                    warteBis(abgelehnte::isClosed);
                }
            }
            assertThat(erste.isOpen()).isTrue();
        }
        warteBis(ersteAmServer::isClosed);

        try (ClientSession nachFreigabe = e.anmelden("scan-test", e.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(nachFreigabe);
             OutputStream out = sftp.write("/stapel/nach-freigabe.pdf")) {
            out.write("%PDF-1.7\nsynthetischer Test\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        assertThat(e.wurzel.resolve("scan-test/stapel/nach-freigabe.pdf"))
                .hasContent("%PDF-1.7\nsynthetischer Test\n");
    }

    @Test
    void nichtAngemeldeteSitzungHatAnmeldezeitlimit() throws Exception {
        TestEingang e = new TestEingang(tmp, List.of());
        eingang = e;
        assertThat(CoreModuleProperties.AUTH_TIMEOUT.getRequired(e.server)).isEqualTo(Duration.ofMinutes(2));
        CoreModuleProperties.AUTH_TIMEOUT.set(e.server, Duration.ofSeconds(1));
        try (ClientSession sitzung = e.verbinden("scan-test")) {
            Session serverSitzung = serverSitzung(e, sitzung);
            warteBis(serverSitzung::isClosed);
        }
        try (ClientSession nachFreigabe = e.anmelden("scan-test", e.scanner)) {
            assertThat(nachFreigabe.isAuthenticated()).isTrue();
        }
    }

    @Test
    void rsaClientAnmeldungMitSshRsaGelingt() throws Exception {
        KeyPair rsaClient = KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048);
        TestEingang e = new TestEingang(tmp,
                konfiguration(List.of("ssh-rsa"), 5, Duration.ofMinutes(10), Duration.ofHours(1),
                        Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024),
                rsaClient, true, true);
        eingang = e;

        try (ClientSession session = e.anmelden("scan-test", rsaClient)) {
            assertThat(session.isAuthenticated()).isTrue();
        }
        assertThat(e.logZeile("\"ergebnis\":\"angenommen\"")).contains("\"schluesseltyp\":\"ssh-rsa\"");
    }

    @Test
    void shellAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.anmelden("scan-test", e.scanner)) {
            CoreModuleProperties.REQUEST_SHELL_REPLY.set(session, true);
            try (ChannelShell shell = session.createShellChannel()) {
                assertAbgelehnt(shell);
            }
        }
    }

    @Test
    void agentWeiterleitungAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.anmelden("scan-test", e.scanner);
             ChannelShell shell = session.createShellChannel()) {
            shell.setAgentForwarding(true);
            CoreModuleProperties.REQUEST_SHELL_REPLY.set(session, true);
            assertAbgelehnt(shell);
            assertThat(e.server.getAgentFactory()).isNull();
        }
    }

    @Test
    void execAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.anmelden("scan-test", e.scanner)) {
            CoreModuleProperties.REQUEST_EXEC_REPLY.set(session, true);
            try (ChannelExec exec = session.createExecChannel("ls /")) {
                assertAbgelehnt(exec);
            }
        }
    }

    @Test
    void weiterleitungenVonPortsWerdenAbgelehnt() throws Exception {
        TestEingang e = starten(List.of());
        try (ClientSession session = e.anmelden("scan-test", e.scanner)) {
            var ziel = new org.apache.sshd.common.util.net.SshdSocketAddress("127.0.0.1", e.server.getPort());
            try (var direkt = session.createDirectTcpipChannel(
                    new org.apache.sshd.common.util.net.SshdSocketAddress("127.0.0.1", 0), ziel)) {
                assertThatThrownBy(() -> direkt.open().verify(TestEingang.WARTEN)).isInstanceOf(IOException.class);
            }
            assertThatThrownBy(() -> session.startRemotePortForwarding(
                    new org.apache.sshd.common.util.net.SshdSocketAddress("127.0.0.1", 0), ziel))
                    .isInstanceOf(IOException.class);
        }
    }

    @Test
    void andereAeltereVerfahrenBleibenGesperrt() throws Exception {
        String sha1 = BuiltinDHFactories.dhg14.getName();
        TestEingang ohne = starten(List.of());
        assertThat(Verfahren.namen(ohne.server).values()).allSatisfy(namen ->
                assertThat(namen).noneMatch(Verfahren::istAelter));
        assertThatThrownBy(() -> nurMit(ohne, sha1)).isInstanceOf(SshException.class);
        assertThat(ohne.logZeile("keine Einigung")).contains(sha1);
        ohne.close();
        eingang = null;

        assertThatThrownBy(() -> konfiguration(List.of(sha1), 5, Duration.ofMinutes(10),
                Duration.ofHours(1), Duration.ofMinutes(2), Duration.ofMinutes(30), 4, 1024))
                .hasMessageContaining("ausschliesslich ssh-rsa");
    }

    /** Client, der als Schlüsseltausch nur {@code kex} anbietet, wie ein älteres Gerät. */
    private static ClientSession nurMit(TestEingang e, String kex) throws IOException {
        // Keep the client open until the server has processed the proposal and logged its rejection.
        SessionListener serverProtokollAbwarten = new SessionListener() {
            @Override
            public void sessionNegotiationEnd(Session session, Map<KexProposalOption, String> client,
                    Map<KexProposalOption, String> server, Map<KexProposalOption, String> ausgehandelt,
                    Throwable fehler) {
                if (session.isServerSession() || fehler == null) {
                    return;
                }
                try {
                    e.logZeile("keine Einigung");
                } catch (InterruptedException unterbrochen) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Warten auf das Serverprotokoll wurde unterbrochen", unterbrochen);
                }
            }
        };
        e.client.addSessionListener(serverProtokollAbwarten);
        try {
            e.client.setKeyExchangeFactories(
                    List.of(ClientBuilder.DH2KEX.apply(BuiltinDHFactories.fromFactoryName(kex))));
            ClientSession session = e.verbinden("scan-test");
            session.addPublicKeyIdentity(e.scanner);
            try {
                session.auth().verify(TestEingang.WARTEN);
            } catch (IOException | RuntimeException fehler) {
                session.close(true);
                throw fehler;
            }
            return session;
        } finally {
            e.client.removeSessionListener(serverProtokollAbwarten);
        }
    }

    private Konfiguration konfiguration(List<String> aeltere, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
            Duration fehlanmeldeSperre, Duration leerlauf, Duration maxDauer, int maxSitzungen,
            long maxDateigroesse) {
        return new Konfiguration(2222, tmp.resolve("eingang"), tmp.resolve("hostkey"), tmp.resolve("schluessel"),
                aeltere, maxFehlanmeldungen, fehlanmeldeFenster, fehlanmeldeSperre, leerlauf, maxDauer,
                maxSitzungen, maxDateigroesse);
    }

    private Konfiguration konfiguration(List<String> aeltere, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
            Duration fehlanmeldeSperre, Duration leerlauf, Duration maxDauer, int maxSitzungen,
            long maxDateigroesse, int maxDateienProSitzung, long maxGesamtgroesseProSitzung) {
        return new Konfiguration(2222, tmp.resolve("eingang"), tmp.resolve("hostkey"), tmp.resolve("schluessel"),
                aeltere, maxFehlanmeldungen, fehlanmeldeFenster, fehlanmeldeSperre, leerlauf, maxDauer,
                maxSitzungen, maxDateigroesse, maxDateienProSitzung, maxGesamtgroesseProSitzung);
    }

    private Konfiguration konfiguration(List<String> aeltere, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
            Duration fehlanmeldeSperre, Duration leerlauf, Duration maxDauer, int maxSitzungen,
            long maxDateigroesse, int maxDateienProSitzung, long maxGesamtgroesseProSitzung,
            int maxSitzungenProStunde) {
        return new Konfiguration(2222, tmp.resolve("eingang"), tmp.resolve("hostkey"), tmp.resolve("schluessel"),
                aeltere, maxFehlanmeldungen, fehlanmeldeFenster, fehlanmeldeSperre, leerlauf, maxDauer,
                maxSitzungen, maxDateigroesse, maxDateienProSitzung, maxGesamtgroesseProSitzung,
                maxSitzungenProStunde);
    }

    private static void lese(SftpClient sftp, String pfad) throws IOException {
        try (InputStream input = sftp.read(pfad)) {
            input.read();
        }
    }

    private static Session serverSitzung(TestEingang eingang, ClientSession client) throws InterruptedException {
        var adresse = client.getIoSession().getLocalAddress();
        AtomicReference<Session> gefunden = new AtomicReference<>();
        warteBis(() -> {
            eingang.server.getActiveSessions().stream()
                    .filter(sitzung -> adresse.equals(sitzung.getIoSession().getRemoteAddress()))
                    .findFirst().ifPresent(gefunden::set);
            return gefunden.get() != null;
        });
        return gefunden.get();
    }

    private static void warteBis(java.util.function.BooleanSupplier bedingung) throws InterruptedException {
        long ende = System.nanoTime() + TestEingang.WARTEN.toNanos();
        while (!bedingung.getAsBoolean() && System.nanoTime() < ende) {
            Thread.sleep(10);
        }
        assertThat(bedingung.getAsBoolean()).isTrue();
    }

    private static long anzahlAbgelehnt(TestEingang eingang) {
        return eingang.logSnapshot().stream()
                .filter(zeile -> zeile.contains("\"ergebnis\":\"abgelehnt\"")).count();
    }

    private static boolean verzeichnisLeer(Path verzeichnis) {
        try (Stream<Path> dateien = Files.list(verzeichnis)) {
            return dateien.findAny().isEmpty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class TestUhr extends Clock {
        private final AtomicReference<Instant> jetzt;
        private final java.util.concurrent.atomic.AtomicLong monotoneZeit;
        private final ZoneId zone;

        private TestUhr(Instant start) {
            this(new AtomicReference<>(start), new java.util.concurrent.atomic.AtomicLong(), ZoneOffset.UTC);
        }

        private TestUhr(AtomicReference<Instant> jetzt, java.util.concurrent.atomic.AtomicLong monotoneZeit,
                ZoneId zone) {
            this.jetzt = jetzt;
            this.monotoneZeit = monotoneZeit;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new TestUhr(jetzt, monotoneZeit, zone);
        }

        @Override
        public Instant instant() {
            return jetzt.get();
        }

        private void vorruecken(Duration dauer) {
            jetzt.updateAndGet(zeit -> zeit.plus(dauer));
            monotoneZeit.addAndGet(dauer.toNanos());
        }

        private long monotoneNanos() {
            return monotoneZeit.get();
        }
    }

    /** Der Server lehnt die Anfrage ab: Öffnen scheitert oder der Kanal schliesst, ohne etwas auszuführen. */
    private static void assertAbgelehnt(ClientChannel kanal) {
        boolean offen;
        try {
            kanal.open().verify(TestEingang.WARTEN);
            offen = true;
        } catch (IOException | RuntimeException abgelehnt) {
            offen = false;
        }
        if (offen) {
            Set<ClientChannelEvent> ereignisse = kanal.waitFor(EnumSet.of(ClientChannelEvent.CLOSED),
                    TestEingang.WARTEN);
            assertThat(ereignisse).contains(ClientChannelEvent.CLOSED);
        }
        assertThat(kanal.getExitStatus()).isNull();
    }
}
