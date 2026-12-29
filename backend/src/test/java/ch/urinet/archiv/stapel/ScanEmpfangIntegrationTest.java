package ch.urinet.archiv.stapel;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sftp.JsonLog;
import ch.urinet.archiv.sftp.Konfiguration;
import ch.urinet.archiv.sftp.ScanServer;
import ch.urinet.archiv.stapel.application.ScanDateien;
import ch.urinet.archiv.stapel.application.ScanPdfPort;
import ch.urinet.archiv.stapel.application.ScanProfil;
import ch.urinet.archiv.stapel.application.ScanStabilitaet;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ScanEmpfangIntegrationTest {
    @Inject StapelEmpfang empfang;
    @Inject MandantKontext kontext;
    @Inject AuftragTestHilfe auftraege;
    @Inject MandantBucket buckets;
    @Inject AblagePort ablage;
    @Inject S3Client s3;
    @Inject ScanPdfPort pruefung;
    @Inject AbgleichAlarmQuelle alarmQuelle;
    @Inject Instance<AgroalDataSource> datenbank;
    @ConfigProperty(name = "archiv.ablage.bucket-praefix") String bucketPraefix;
    @TempDir Path temp;

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void identischeScansBleibenAufIhreMandantenBeschraenkt() throws Exception {
        auftraege.vorbereiten();
        MandantCode a = new MandantCode("urinet");
        MandantCode b = new MandantCode("vhf-gsk");
        buckets.einrichten(a.bucket(bucketPraefix));
        buckets.einrichten(b.bucket(bucketPraefix));
        Path muster = temp.resolve("muster.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            PDDocumentInformation info = new PDDocumentInformation();
            info.setTitle(UUID.randomUUID().toString());
            pdf.setDocumentInformation(info);
            pdf.save(muster.toFile());
        }
        String sha = pruefung.pruefsumme(muster).sha256();
        UUID idA = id(a, sha);
        UUID idB = id(b, sha);
        try (SftpTestdienst dienst = new SftpTestdienst(temp.resolve("dienst"))) {
            dienst.senden("scan-urinet", "/stapel/scan.pdf", Files.readAllBytes(muster));
            dienst.senden("scan-vhf-gsk", "/glas/scan.pdf", Files.readAllBytes(muster));
            Path erstes = dienst.wurzel.resolve("scan-urinet/stapel/scan.pdf");
            Path zweites = dienst.wurzel.resolve("scan-vhf-gsk/glas/scan.pdf");
            var scan = new ScanDateien(dienst.wurzel,
                    ScanVerzeichnisse.lesen("scan-urinet=urinet,scan-vhf-gsk=vhf-gsk"),
                    new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*[.]tmp")));
            ScanDateien.Empfang callback = (mandant, profil, datei, attr) -> {
                try {
                    annehmen(mandant, profil, datei);
                } catch (Exception e) {
                    throw new java.io.IOException(e);
                }
            };
            Instant zeit = Instant.now();
            scan.abrufen(zeit, callback);
            assertThat(Files.exists(erstes)).isTrue();
            scan.abrufen(zeit.plusSeconds(30), callback);
            assertThat(Files.exists(erstes)).isFalse();
            assertThat(Files.exists(zweites)).isFalse();
            assertThat(wert("select count(*) from " + a.schema() + ".stapel where id = ? and sha256 = ?", idA, sha))
                    .isEqualTo(1);
            assertThat(wert("select count(*) from " + a.schema()
                    + ".stapel where id = ? and dateiname = ? and empfangen is not null", idA, "scan.pdf"))
                    .isEqualTo(1);
            assertThat(wert("select count(*) from " + b.schema()
                    + ".stapel where id = ? and sha256 = ? and dateiname = ? and empfangen is not null",
                    idB, sha, "scan.pdf"))
                    .isEqualTo(1);
            assertThat(wert("select count(*) from public.auftrag where typ = 'STAPEL_ANALYSE' "
                    + "and nutzlast ->> 'stapelId' in (?, ?)", idA.toString(), idB.toString())).isEqualTo(2);
            ausfuehren("update " + a.schema() + ".stapel set status = 'VERWORFEN', s3_version = null where id = ?",
                    idA);
            ablage.loeschenStapelEingang(a, idA);
            dienst.senden("scan-urinet", "/stapel/dublette.pdf", Files.readAllBytes(muster));
            Path dublette = dienst.wurzel.resolve("scan-urinet/stapel/dublette.pdf");
            annehmen(a, ScanProfil.STAPEL, dublette);
            assertThat(Files.exists(dublette)).isFalse();
            assertThat(wert("select count(*) from " + a.schema()
                    + ".zugriff_protokoll where aktion = 'STAPEL_DUBLETTE' and details ->> 'grund' = ?", "Stapel " + idA))
                    .isEqualTo(1);
            assertThat(wert("select count(*) from " + a.schema()
                    + ".zugriff_protokoll where aktion = 'STAPEL_EMPFANGEN' and details ->> 'grund' = ?",
                    "Stapel " + idA)).isEqualTo(1);
        } finally {
            loeschen(a, idA);
            loeschen(b, idB);
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void datenbankabbruchNachAblageLaesstScanWiederaufnehmenOhneDoppeltenStapel() throws Exception {
        auftraege.vorbereiten();
        MandantCode mandant = new MandantCode("urinet");
        buckets.einrichten(mandant.bucket(bucketPraefix));
        Path datei = Files.createDirectories(temp.resolve("scan-urinet/stapel")).resolve("wiederaufnahme.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(datei.toFile());
        }
        String sha = pruefung.pruefsumme(datei).sha256();
        UUID stapelId = id(mandant, sha);
        String funktion = "mf24_fehler_" + UUID.randomUUID().toString().replace("-", "");
        String trigger = "mf24_trigger_" + UUID.randomUUID().toString().replace("-", "");
        ddl("create function " + mandant.schema() + "." + funktion + "() returns trigger language plpgsql as $$ "
                + "begin if new.id = '" + stapelId + "'::uuid then "
                + "raise exception 'synthetic MF-24 database interruption'; end if; return new; end $$");
        ddl("create trigger " + trigger + " before insert on " + mandant.schema() + ".stapel "
                + "for each row execute function " + mandant.schema() + "." + funktion + "()");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> annehmen(mandant, ScanProfil.STAPEL, datei))
                    .isInstanceOf(java.util.concurrent.ExecutionException.class);
            Path beansprucht;
            try (var dateien = Files.walk(temp.resolve(".worker"))) {
                beansprucht = dateien.filter(Files::isRegularFile).findFirst().orElseThrow();
            }
            assertThat(datei).doesNotExist();
            assertThat(beansprucht).exists();
            assertThat(wert("select count(*) from " + mandant.schema() + ".stapel where id = ?", stapelId))
                    .isZero();
            assertThat(wert("select count(*) from public.auftrag where typ = 'STAPEL_ANALYSE' "
                    + "and nutzlast ->> 'stapelId' = ?", stapelId.toString())).isZero();
            assertThat(stapelVersionen(mandant, stapelId)).isEqualTo(1);

            ddl("drop trigger " + trigger + " on " + mandant.schema() + ".stapel");
            annehmen(mandant, ScanProfil.STAPEL, beansprucht);

            assertThat(beansprucht).doesNotExist();
            assertThat(wert("select count(*) from " + mandant.schema()
                    + ".stapel where id = ? and sha256 = ?", stapelId, sha)).isEqualTo(1);
            assertThat(wert("select count(*) from public.auftrag where typ = 'STAPEL_ANALYSE' "
                    + "and nutzlast ->> 'stapelId' = ?", stapelId.toString())).isEqualTo(1);
            assertThat(wert("select count(*) from " + mandant.schema()
                    + ".zugriff_protokoll where aktion = 'STAPEL_EMPFANGEN' and details ->> 'grund' = ?",
                    "Stapel " + stapelId)).isEqualTo(1);
            assertThat(stapelVersionen(mandant, stapelId)).isEqualTo(1);
            Path abweichend = Files.writeString(temp.resolve("abweichend.pdf"), "anderer synthetischer Inhalt");
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> ablage.ablegenStapelEingang(mandant, stapelId, abweichend))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(stapelVersionen(mandant, stapelId)).isEqualTo(1);
        } finally {
            ddl("drop trigger if exists " + trigger + " on " + mandant.schema() + ".stapel");
            ddl("drop function if exists " + mandant.schema() + "." + funktion + "()");
            loeschen(mandant, stapelId);
        }
    }

    @Test
    void empfangsprotokollAbfrageNutztDenPartiellenIndex() throws Exception {
        auftraege.vorbereiten();
        try (Connection c = datenbank.get().getConnection(); var s = c.createStatement()) {
            c.setAutoCommit(false);
            s.execute("set local enable_seqscan = off");
            for (MandantCode mandant : java.util.List.of(new MandantCode("urinet"), new MandantCode("vhf-gsk"))) {
                try (var plan = s.executeQuery("explain select 1 from " + mandant.schema()
                        + ".zugriff_protokoll where aktion = 'STAPEL_EMPFANGEN'"
                        + " and details ->> 'grund' = 'Stapel synthetisch' and details ->> 'sha256' = 'synthetisch'")) {
                    StringBuilder text = new StringBuilder();
                    while (plan.next()) {
                        text.append(plan.getString(1)).append('\n');
                    }
                    assertThat(text.toString()).contains("zugriff_protokoll_scan_empfang_ix");
                }
            }
            c.rollback();
        }
    }

    @Test
    void wiederholteScanFehlerKoennenEinenMandantenalarmAusloesen() throws Exception {
        auftraege.vorbereiten();
        MandantCode mandant = new MandantCode("urinet");
        Path datei = temp.resolve("private-scan.pdf");
        UUID id = UUID.nameUUIDFromBytes(("scan-fehler:" + mandant.wert() + ":"
                + datei.toAbsolutePath().normalize()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        try {
            try (var thread = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                thread.submit(() -> kontext.mit(mandant, () -> empfang.scanFehlgeschlagen(mandant, datei))).get();
            }
            assertThat(alarmQuelle.offene(mandant)).anySatisfy(befund -> {
                assertThat(befund.gegenstand()).isEqualTo(id.toString());
                assertThat(befund.status()).isEqualTo("SCAN_SCAN");
            });
        } finally {
            ausfuehren("delete from " + mandant.schema() + ".alarm where schluessel = ?", "scan:" + id + ":SCAN_SCAN");
        }
    }

    @Test
    @Tag("spec-09")
    @Tag("req-1.11")
    void sftpKontingentalarmWirdIdempotentInDerMandantendatenbankVorgemerkt() throws Exception {
        auftraege.vorbereiten();
        MandantCode mandant = new MandantCode("urinet");
        MandantCode andererMandant = new MandantCode("vhf-gsk");
        UUID id = UUID.randomUUID();
        String schluessel = "scan:" + id + ":SFTP_SITZUNGSKONTINGENT_ERREICHT";
        try {
            try (var thread = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                thread.submit(() -> {
                    for (MandantCode code : List.of(mandant, andererMandant)) {
                        kontext.mit(code, () -> {
                            empfang.sftpSitzungskontingentAlarm(id);
                            empfang.sftpSitzungskontingentAlarm(id);
                        });
                    }
                }).get();
            }

            assertThat(alarmQuelle.offene(mandant).stream()
                    .filter(befund -> befund.schluessel().equals(schluessel)).toList()).hasSize(1);
            assertThat(alarmQuelle.offene(andererMandant).stream()
                    .filter(befund -> befund.schluessel().equals(schluessel)).toList()).hasSize(1);
        } finally {
            ausfuehren("delete from " + mandant.schema() + ".alarm where schluessel = ?", schluessel);
            ausfuehren("delete from " + andererMandant.schema() + ".alarm where schluessel = ?", schluessel);
        }
    }

    @Test
    void ungueltigerScanErzeugtNachhaltigenMandantenalarm() throws Exception {
        auftraege.vorbereiten();
        MandantCode mandant = new MandantCode("urinet");
        Path datei = Files.createDirectories(temp.resolve("scan-urinet/einzeln")).resolve("scan.pdf");
        Files.writeString(datei, "%PDF-ungültig-" + UUID.randomUUID());
        UUID id = id(mandant, pruefung.pruefsumme(datei).sha256());
        try {
            annehmen(mandant, ScanProfil.EINZELN, datei);
            assertThat(Files.exists(datei)).isFalse();
            assertThat(alarmQuelle.offene(mandant)).anySatisfy(befund -> {
                assertThat(befund.gegenstand()).isEqualTo(id.toString());
                assertThat(befund.status()).isEqualTo("SCAN_PDF");
            });
        } finally {
            ausfuehren("delete from " + mandant.schema() + ".alarm where schluessel = ?", "scan:" + id + ":SCAN_PDF");
        }
    }

    @Test
    void offenerSftpUploadBleibtUnsichtbarBisZumSchliessen() throws Exception {
        try (SftpTestdienst dienst = new SftpTestdienst(temp.resolve("teilupload"));
             var session = dienst.client.connect("scan-urinet", "127.0.0.1", dienst.server.getPort())
                     .verify(Duration.ofSeconds(10)).getSession()) {
            session.addPublicKeyIdentity(dienst.schluessel.get("scan-urinet"));
            session.auth().verify(Duration.ofSeconds(10));
            var scan = new ScanDateien(dienst.wurzel, ScanVerzeichnisse.lesen("scan-urinet=urinet"),
                    new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*[.]part")));
            var empfangen = new java.util.ArrayList<Path>();
            ScanDateien.Empfang empfang = (mandant, profil, datei, attr) -> empfangen.add(datei);
            Instant zeit = Instant.now();
            try (var sftp = SftpClientFactory.instance().createSftpClient(session)) {
                try (var ausgabe = sftp.write("/stapel/offen.pdf")) {
                    ausgabe.write("%PDF-1.7\nsynthetisch".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    ausgabe.flush();
                    scan.abrufen(zeit, empfang);
                    scan.abrufen(zeit.plusSeconds(60), empfang);
                    assertThat(empfangen).isEmpty();
                    assertThat(dienst.wurzel.resolve("scan-urinet/stapel/offen.pdf")).doesNotExist();
                    try (var staging = Files.list(dienst.wurzel.resolve("scan-urinet/.sftp-staging"))) {
                        assertThat(staging).hasSize(1);
                    }
                }
                scan.abrufen(zeit.plusSeconds(61), empfang);
                scan.abrufen(zeit.plusSeconds(91), empfang);
                assertThat(empfangen).containsExactly(dienst.wurzel.resolve("scan-urinet/stapel/offen.pdf"));
            }
        }
    }

    private void annehmen(MandantCode mandant, ScanProfil profil, Path datei) throws Exception {
        BasicFileAttributes attribute = Files.readAttributes(datei, BasicFileAttributes.class);
        try (var thread = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            thread.submit(() -> kontext.mit(mandant, () -> {
                try {
                    empfang.annehmen(mandant, profil, datei, attribute);
                } catch (java.io.IOException e) {
                    throw new UncheckedIOException(e);
                }
            })).get();
        }
    }

    private long wert(String sql, Object... parameter) throws Exception {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                s.setObject(i + 1, parameter[i]);
            }
            try (var result = s.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    private long stapelVersionen(MandantCode mandant, UUID stapelId) {
        String key = ch.urinet.archiv.ablage.domain.StapelSchluessel.eingang(stapelId);
        return java.util.stream.StreamSupport.stream(
                        s3.listObjectVersionsPaginator(b -> b.bucket(mandant.bucket(bucketPraefix)).prefix(key))
                                .spliterator(), false)
                .flatMap(seite -> seite.versions().stream())
                .filter(version -> version.key().equals(key))
                .count();
    }

    private void ausfuehren(String sql, Object parameter) throws Exception {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            s.setObject(1, parameter);
            s.executeUpdate();
        }
    }

    private void ddl(String sql) throws Exception {
        try (Connection c = datenbank.get().getConnection(); var statement = c.createStatement()) {
            statement.execute(sql);
        }
    }

    private void loeschen(MandantCode mandant, UUID id) throws Exception {
        try (Connection c = datenbank.get().getConnection()) {
            try (PreparedStatement s = c.prepareStatement(
                    "delete from public.auftrag where typ = 'STAPEL_ANALYSE' and nutzlast ->> 'stapelId' = ?")) {
                s.setString(1, id.toString());
                s.executeUpdate();
            }
            try (PreparedStatement s = c.prepareStatement("delete from " + mandant.schema() + ".stapel where id = ?")) {
                s.setObject(1, id);
                s.executeUpdate();
            }
        }
        ablage.loeschenStapelEingang(mandant, id);
    }

    private static UUID id(MandantCode mandant, String sha) {
        return UUID.nameUUIDFromBytes(("scan:" + mandant.wert() + ":" + sha)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static class SftpTestdienst implements AutoCloseable {
        private final Path wurzel;
        private final Map<String, java.security.KeyPair> schluessel;
        private final SshServer server;
        private final SshClient client;

        SftpTestdienst(Path temp) throws Exception {
            Files.createDirectories(temp);
            wurzel = temp.resolve("eingang");
            var a = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);
            var b = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);
            schluessel = Map.of("scan-urinet", a, "scan-vhf-gsk", b);
            Path autorisiert = temp.resolve("schluessel");
            Files.writeString(autorisiert, "scan-urinet " + PublicKeyEntry.toString(a.getPublic()) + "\n"
                    + "scan-vhf-gsk " + PublicKeyEntry.toString(b.getPublic()) + "\n");
            Path host = temp.resolve("hostkey");
            try (var ausgabe = Files.newOutputStream(host)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(
                        KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256), "test", null, ausgabe);
            }
            server = ScanServer.bauen(new Konfiguration(2222, wurzel, host, autorisiert, java.util.List.of()),
                    new JsonLog(zeile -> { })).server();
            server.setPort(0);
            server.start();
            client = SshClient.setUpDefaultClient();
            client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
            client.start();
        }

        void senden(String benutzer, String pfad, byte[] daten) throws Exception {
            try (var session = client.connect(benutzer, "127.0.0.1", server.getPort())
                    .verify(Duration.ofSeconds(10)).getSession()) {
                session.addPublicKeyIdentity(schluessel.get(benutzer));
                session.auth().verify(Duration.ofSeconds(10));
                try (var sftp = SftpClientFactory.instance().createSftpClient(session);
                     var ausgabe = sftp.write(pfad)) {
                    ausgabe.write(daten);
                }
            }
        }

        @Override
        public void close() throws Exception {
            client.stop();
            server.stop(true);
        }
    }
}
