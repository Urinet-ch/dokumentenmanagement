package ch.urinet.archiv.sftp;

import com.github.dockerjava.api.model.Capability;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Mount;
import com.github.dockerjava.api.model.MountType;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.BindMode;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;

import java.io.OutputStream;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ScanEingangContainerSmokeIT {

    private static final int PORT = 2222;

    @BeforeAll
    static void dockerVerfuegbar() {
        assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker ist nicht verfügbar");
    }

    @Test
    void containerNimmtUploadImGehärtetenDockerVolumeAn() throws Exception {
        KeyPair hostSchluessel = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);
        KeyPair clientSchluessel = KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256);
        Path secrets = Files.createTempDirectory(Path.of("target"), "sftp-smoke-secrets-").toAbsolutePath();
        Path hostKeyDatei = secrets.resolve("archiv_sftp_hostkey");
        Path erlaubteSchluesselDatei = secrets.resolve("archiv_sftp_schluessel");
        String volumeName = "archiv-sftp-smoke-" + UUID.randomUUID();
        ImageFromDockerfile image = new ImageFromDockerfile()
                .withFileFromPath("Dockerfile", Path.of("Dockerfile"))
                .withFileFromPath("target/scan-eingang-sftp.jar", Path.of("target/scan-eingang-sftp.jar"));
        boolean volumeErstellt = false;
        try {
            try (OutputStream out = Files.newOutputStream(hostKeyDatei)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(hostSchluessel, "smoke-test", null, out);
            }
            Files.writeString(erlaubteSchluesselDatei,
                    "scan-smoke " + PublicKeyEntry.toString(clientSchluessel.getPublic()) + "\n",
                    StandardCharsets.UTF_8);
            Set<PosixFilePermission> lesbarFuerDienst = EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE,
                    PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_EXECUTE);
            Files.setPosixFilePermissions(secrets, lesbarFuerDienst);
            Set<PosixFilePermission> lesbar = EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.OTHERS_READ);
            Files.setPosixFilePermissions(hostKeyDatei, lesbar);
            Files.setPosixFilePermissions(erlaubteSchluesselDatei, lesbar);

            DockerClientFactory.instance().client().createVolumeCmd().withName(volumeName).exec();
            volumeErstellt = true;
            try (GenericContainer<?> container = new GenericContainer<>(image)
                    .withExposedPorts(PORT)
                    .withEnv("ARCHIV_SFTP_WURZEL", "/srv/eingang")
                    .withFileSystemBind(secrets.toString(), "/run/secrets", BindMode.READ_ONLY)
                    .withCreateContainerCmdModifier(cmd -> {
                        HostConfig hostConfig = cmd.getHostConfig();
                        cmd.withUser("10001").withHostConfig(hostConfig
                                .withReadonlyRootfs(true)
                                .withCapDrop(Capability.ALL)
                                .withSecurityOpts(List.of("no-new-privileges:true"))
                                .withTmpFs(Map.of("/tmp", "rw,noexec,nosuid,size=16m"))
                                .withMounts(List.of(new Mount()
                                        .withType(MountType.VOLUME)
                                        .withSource(volumeName)
                                        .withTarget("/srv/eingang"))));
                    })
                    .withStartupTimeout(Duration.ofSeconds(45))) {
                container.start();

                SshClient client = SshClient.setUpDefaultClient();
                client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
                client.start();
                try {
                    try (ClientSession session = client.connect("scan-smoke", container.getHost(),
                            container.getMappedPort(PORT)).verify(Duration.ofSeconds(15)).getSession()) {
                        session.addPublicKeyIdentity(clientSchluessel);
                        session.auth().verify(Duration.ofSeconds(15));
                        try (SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
                            try (OutputStream out = sftp.write("/stapel/container-smoke.pdf")) {
                                out.write("%PDF-1.7\nsynthetischer Container-Smoke-Test\n"
                                        .getBytes(StandardCharsets.UTF_8));
                            }
                            assertThat(sftpEintraege(sftp.readDir("/stapel")))
                                    .contains("container-smoke.pdf");
                        }
                    }
                } finally {
                    client.stop();
                }

                var enddatei = container.execInContainer("sh", "-c",
                        "test -f /srv/eingang/scan-smoke/stapel/container-smoke.pdf");
                assertThat(enddatei.getExitCode()).as(enddatei.getStderr()).isZero();
                var staging = container.execInContainer("sh", "-c",
                        "test -d /srv/eingang/scan-smoke/.sftp-staging && "
                                + "set -- /srv/eingang/scan-smoke/.sftp-staging/* && test ! -e \"$1\"");
                assertThat(staging.getExitCode()).as(staging.getStderr()).isZero();
            }
        } finally {
            try {
                if (volumeErstellt) {
                    DockerClientFactory.instance().client().removeVolumeCmd(volumeName).exec();
                }
            } finally {
                Files.deleteIfExists(hostKeyDatei);
                Files.deleteIfExists(erlaubteSchluesselDatei);
                Files.deleteIfExists(secrets);
            }
        }
    }

    private static List<String> sftpEintraege(Iterable<SftpClient.DirEntry> eintraege) {
        var namen = new ArrayList<String>();
        for (SftpClient.DirEntry eintrag : eintraege) {
            namen.add(eintrag.getFilename());
        }
        return namen;
    }
}
