package ch.urinet.archiv.sftp;

import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.junit.jupiter.api.AfterEach;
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
                .doesNotContain("synthetischer Upload");
    }

    private static String sha256(byte[] inhalt) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(inhalt));
    }
}
