package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowserTestSecretTest {
    @Test
    void testdateiWirdAngelegtAberNichtUeberschrieben(@TempDir Path temp) throws Exception {
        BrowserBackendTest.browserTestSecretAnlegen(temp);
        Path datei = temp.resolve("secret-dateien/archiv_api_token_pepper");
        assertThat(Files.readString(datei)).hasSizeGreaterThanOrEqualTo(32);
        assertThatThrownBy(() -> BrowserBackendTest.browserTestSecretAnlegen(temp))
                .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
    }
}
