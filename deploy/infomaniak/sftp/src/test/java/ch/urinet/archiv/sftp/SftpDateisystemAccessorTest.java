package ch.urinet.archiv.sftp;

import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SftpDateisystemAccessorTest {

    @TempDir
    Path tmp;

    private TestEingang eingang;

    @AfterEach
    void stoppen() throws IOException {
        if (eingang != null) {
            eingang.close();
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void dateiereignisEnthaeltSha256OhneDateiinhalt() throws Exception {
        eingang = new TestEingang(tmp, List.of());
        byte[] inhalt = "%PDF-1.7\nsynthetischer Upload\n".getBytes(StandardCharsets.UTF_8);

        try (ClientSession session = eingang.anmelden("scan-test", eingang.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             OutputStream out = sftp.write("/stapel/synthetisch.pdf")) {
            out.write(inhalt);
        }

        String ereignis = eingang.logZeile("\"ereignis\":\"datei\"");
        assertThat(ereignis).contains("\"sha256\":\"" + sha256(inhalt) + "\"")
                .contains("\"schluesselFingerabdruck\":\""
                        + org.apache.sshd.common.config.keys.KeyUtils.getFingerPrint(eingang.scanner.getPublic())
                        + "\"")
                .doesNotContain("synthetischer Upload");
    }

    @Test
    void dateiereignisVerwendetDenFingerabdruckDesErfolgreichenSchluessels() throws Exception {
        eingang = new TestEingang(tmp, List.of(), true);
        byte[] inhalt = "%PDF-1.7\nsynthetischer Upload\n".getBytes(StandardCharsets.UTF_8);

        try (ClientSession session = eingang.anmelden("scan-test", eingang.andere);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session);
             OutputStream out = sftp.write("/stapel/synthetisch.pdf")) {
            out.write(inhalt);
        }

        String ereignis = eingang.logZeile("\"ereignis\":\"datei\"");
        assertThat(ereignis).contains("\"schluesselFingerabdruck\":\""
                + org.apache.sshd.common.config.keys.KeyUtils.getFingerPrint(eingang.andere.getPublic()) + "\"");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void schreibfehlerNachHashProtokolliertUnvollstaendigesDateiereignis() throws Exception {
        eingang = new TestEingang(tmp, List.of(), _ -> {
            throw new IOException("synthetischer Veröffentlichungsfehler");
        });
        byte[] inhalt = "%PDF-1.7\nsynthetischer Upload\n".getBytes(StandardCharsets.UTF_8);

        try (ClientSession session = eingang.anmelden("scan-test", eingang.scanner);
             SftpClient sftp = SftpClientFactory.instance().createSftpClient(session)) {
            OutputStream out = sftp.write("/stapel/synthetisch.pdf");
            out.write(inhalt);
            org.assertj.core.api.Assertions.assertThatThrownBy(out::close).isInstanceOf(IOException.class);
        }

        String ereignis = eingang.logZeile("\"grund\":\"schreibfehler\"");
        assertThat(ereignis).contains("\"ereignis\":\"datei\"", "\"ergebnis\":\"unvollstaendig\"",
                "\"dateiname\":\"synthetisch.pdf\"", "\"sha256\":\"" + sha256(inhalt) + "\"",
                "\"schluesselFingerabdruck\":\""
                        + org.apache.sshd.common.config.keys.KeyUtils.getFingerPrint(eingang.scanner.getPublic())
                        + "\"");
        assertThat(eingang.wurzel.resolve("scan-test/stapel/synthetisch.pdf")).doesNotExist();
    }

    private static String sha256(byte[] inhalt) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
    }
}
