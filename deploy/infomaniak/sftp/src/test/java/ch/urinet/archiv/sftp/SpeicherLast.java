package ch.urinet.archiv.sftp;

import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.HealthCheck;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Mount;
import com.github.dockerjava.api.model.MountType;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.common.signature.BuiltinSignatures;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyPair;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Manuell: Image bauen, dann mit -Dtest=SpeicherLast test ausführen. */
class SpeicherLast {
    private static final Duration WARTEN = Duration.ofSeconds(60);
    private static final long MIB = 1024L * 1024;
    private static final long DATEI = 200 * MIB;
    private static final int PORT = Konfiguration.aus(Map.of()).port();

    @Test
    void containerUnterLast() throws Exception {
        String image = System.getProperty("sftp.test.image");
        if (image == null || image.isBlank()) {
            throw new IllegalArgumentException("-Dsftp.test.image muss das lokal gebaute Image bezeichnen");
        }
        KeyPair host = KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048);
        KeyPair clientKey = KeyUtils.generateKeyPair(KeyPairProvider.SSH_RSA, 2048);
        Path secrets = Files.createTempDirectory(Path.of("target"), "sftp-last-").toAbsolutePath();
        Path hostDatei = secrets.resolve("archiv_sftp_hostkey");
        Path clientDatei = secrets.resolve("archiv_sftp_schluessel");
        String volume = "archiv-sftp-last-" + UUID.randomUUID();
        boolean erstellt = false;
        try {
            try (OutputStream out = Files.newOutputStream(hostDatei)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(host, "test", null, out);
            }
            Files.writeString(clientDatei, "scan-test " + PublicKeyEntry.toString(clientKey.getPublic()) + "\n");
            Files.setPosixFilePermissions(secrets, EnumSet.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE));
            for (Path datei : List.of(hostDatei, clientDatei)) {
                Files.setPosixFilePermissions(datei, EnumSet.of(PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE, PosixFilePermission.GROUP_READ,
                        PosixFilePermission.OTHERS_READ));
            }
            DockerClientFactory.instance().client().createVolumeCmd().withName(volume).exec();
            erstellt = true;
            try (GenericContainer<?> container = new GenericContainer<>(image)
                    .withExposedPorts(PORT)
                    .withEnv("ARCHIV_SFTP_AELTERE_VERFAHREN", "ssh-rsa")
                    .withFileSystemBind(secrets.toString(), "/run/secrets", BindMode.READ_ONLY)
                    .withCreateContainerCmdModifier(cmd -> {
                        HostConfig config = cmd.getHostConfig();
                        cmd.withUser("10001:10001")
                                .withHealthcheck(new HealthCheck()
                                        .withTest(List.of("CMD", "bash", "-c",
                                                "exec 3<>/dev/tcp/localhost/" + PORT))
                                        .withInterval(15_000_000_000L).withTimeout(5_000_000_000L)
                                        .withRetries(4).withStartPeriod(30_000_000_000L))
                                .withHostConfig(config.withReadonlyRootfs(true).withCapDrop(Capability.ALL)
                                        .withSecurityOpts(List.of("no-new-privileges:true"))
                                        .withPortBindings(new PortBinding(
                                                Ports.Binding.bindIp(InetAddress.getLoopbackAddress().getHostAddress()),
                                                new ExposedPort(PORT)))
                                        .withMemory(96 * MIB).withMemorySwap(96 * MIB)
                                        .withNanoCPUs(100_000_000L).withPidsLimit(64L).withInit(true)
                                        .withTmpFs(Map.of("/tmp", "rw,noexec,nosuid,size=16m,uid=10001,gid=10001"))
                                        .withMounts(List.of(new Mount().withType(MountType.VOLUME)
                                                .withSource(volume).withTarget("/srv/eingang"))));
                    }).withStartupTimeout(Duration.ofMinutes(2))) {
                container.start();
                messen(container, host, clientKey);
            }
        } finally {
            try {
                if (erstellt) {
                    DockerClientFactory.instance().client().removeVolumeCmd(volume).exec();
                }
            } finally {
                Files.deleteIfExists(hostDatei);
                Files.deleteIfExists(clientDatei);
                Files.deleteIfExists(secrets);
            }
        }
    }

    private static void messen(GenericContainer<?> container, KeyPair host, KeyPair key) throws Exception {
        Process stats = new ProcessBuilder("docker", "stats", "--format", "{{.MemUsage}}",
                container.getContainerId()).redirectErrorStream(true).start();
        AtomicLong peak = new AtomicLong();
        AtomicLong gesamt = new AtomicLong();
        AtomicReference<Exception> messfehler = new AtomicReference<>();
        Thread sampler = Thread.ofPlatform().daemon().start(() -> {
            try (var reader = new BufferedReader(new InputStreamReader(stats.getInputStream(), StandardCharsets.UTF_8))) {
                String zeile;
                while ((zeile = reader.readLine()) != null) {
                    String wert = zeile.replaceAll("\u001b\\[[0-9;]*[A-Za-z]", "").split("/")[0].trim();
                    if (!wert.isEmpty()) {
                        long messwert = bytes(wert);
                        peak.accumulateAndGet(messwert, Math::max);
                        gesamt.accumulateAndGet(messwert, Math::max);
                    }
                }
            } catch (Exception e) {
                messfehler.set(e);
            }
        });
        SshClient client = SshClient.setUpDefaultClient();
        client.setServerKeyVerifier((session, address, serverKey) -> KeyUtils.compareKeys(host.getPublic(), serverKey));
        client.setSignatureFactories(List.of(BuiltinSignatures.rsa));
        client.start();
        try {
            Thread.sleep(20_000);
            ausgabe("Leerlauf", peak);
            for (int i = 0; i < 40; i++) {
                try (ClientSession session = anmelden(client, container, key)) {
                    assertThat(session.isAuthenticated()).isTrue();
                }
            }
            ausgabe("Kurze Verbindungen", peak);
            for (int i = 0; i < 100; i++) {
                try (Socket socket = new Socket(container.getHost(), container.getMappedPort(PORT))) {
                    socket.getOutputStream().write("SSH-2.0-test\r\n".getBytes(StandardCharsets.US_ASCII));
                }
            }
            Thread.sleep(5_000);
            for (int i = 0; i < 4; i++) {
                try (ClientSession session = anmelden(client, container, key)) {
                    SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
                    OutputStream out = sftp.write("/stapel/abbruch-" + i + ".pdf");
                    out.write(new byte[1024 * 1024]);
                    session.close(true);
                }
            }
            Thread.sleep(5_000);
            var staging = container.execInContainer("sh", "-c",
                    "test -d /srv/eingang/scan-test/.sftp-staging && "
                            + "test -z \"$(ls -A /srv/eingang/scan-test/.sftp-staging)\"");
            assertThat(staging.getExitCode()).as("Abgebrochene Uploads aufgeräumt").isZero();
            ausgabe("Abgebrochene Verbindungen", peak);
            var start = new CountDownLatch(1);
            var bereit = new CountDownLatch(4);
            try (var pool = Executors.newFixedThreadPool(4)) {
                var aufgaben = new ArrayList<java.util.concurrent.Future<?>>();
                for (int i = 0; i < 4; i++) {
                    int nummer = i;
                    aufgaben.add(pool.submit(() -> {
                        try (ClientSession session = anmelden(client, container, key);
                             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
                             OutputStream out = sftp.write("/stapel/last-" + nummer + ".pdf")) {
                            bereit.countDown();
                            if (!start.await(2, TimeUnit.MINUTES)) {
                                throw new IllegalStateException("Start der Uploads zeitlich überschritten");
                            }
                            byte[] daten = new byte[64 * 1024];
                            for (long geschrieben = 0; geschrieben < DATEI; geschrieben += daten.length) {
                                out.write(daten);
                            }
                        }
                        return null;
                    }));
                }
                assertThat(bereit.await(3, TimeUnit.MINUTES)).as("Vier Uploads bereit").isTrue();
                start.countDown();
                for (var aufgabe : aufgaben) {
                    aufgabe.get(30, TimeUnit.MINUTES);
                }
            }
            Thread.sleep(2_000);
            ausgabe("Uploads", peak);
            var status = DockerClientFactory.instance().client().inspectContainerCmd(container.getContainerId()).exec();
            assertThat(status.getState().getRunning()).isTrue();
            assertThat(status.getState().getOOMKilled()).isFalse();
            assertThat(status.getState().getHealth().getStatus()).isEqualTo("healthy");
            var dateien = container.execInContainer("sh", "-c",
                    "for f in /srv/eingang/scan-test/stapel/last-*.pdf; do wc -c < \"$f\"; done");
            assertThat(dateien.getExitCode()).isZero();
            assertThat(dateien.getStdout().lines().map(String::trim).toList())
                    .containsExactly("209715200", "209715200", "209715200", "209715200");
            assertThat(messfehler.get()).as("Docker-Speichermessung").isNull();
            assertThat(stats.isAlive()).as("Docker-Speichermessung läuft").isTrue();
            assertThat(gesamt.get()).as("Container-Arbeitssatz inklusive Healthcheck").isLessThanOrEqualTo(81 * MIB);
        } finally {
            client.stop();
            stats.destroy();
            sampler.join(5000);
            var zustand = DockerClientFactory.instance().client()
                    .inspectContainerCmd(container.getContainerId()).exec().getState();
            System.out.printf("Gesamt: %.2f MiB, laufend=%s, OOM=%s, Exit=%s%n",
                    (double) gesamt.get() / MIB, zustand.getRunning(), zustand.getOOMKilled(),
                    zustand.getExitCodeLong());
            container.getLogs().lines().filter(zeile -> zeile.contains("OutOfMemoryError"))
                    .forEach(System.out::println);
        }
    }

    private static ClientSession anmelden(SshClient client, GenericContainer<?> container, KeyPair key)
            throws Exception {
        ClientSession session = client.connect("scan-test", container.getHost(), container.getMappedPort(PORT))
                .verify(WARTEN).getSession();
        try {
            session.addPublicKeyIdentity(key);
            session.auth().verify(WARTEN);
            return session;
        } catch (Exception e) {
            session.close(true);
            throw e;
        }
    }

    private static long ausgabe(String phase, AtomicLong peak) {
        long wert = peak.getAndSet(0);
        System.out.printf("%s: %.2f MiB (Spitze)%n", phase, (double) wert / MIB);
        if (wert == 0) {
            throw new IllegalStateException("Keine Docker-Speichermessung empfangen");
        }
        return wert;
    }

    private static long bytes(String text) {
        var treffer = java.util.regex.Pattern.compile("([0-9.]+)\\s*(B|KiB|MiB|GiB)").matcher(text);
        if (!treffer.matches()) {
            throw new IllegalArgumentException("Unbekannter Speicherwert: " + text);
        }
        double zahl = Double.parseDouble(treffer.group(1));
        return (long) (zahl * switch (treffer.group(2)) {
            case "B" -> 1;
            case "KiB" -> 1024;
            case "MiB" -> MIB;
            case "GiB" -> 1024 * MIB;
            default -> throw new IllegalArgumentException("Unbekannte Speichereinheit: " + treffer.group(2));
        });
    }
}
