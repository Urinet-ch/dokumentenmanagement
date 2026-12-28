package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KlassifizierungsTokenTest {

    private static final String TOKEN = "ua_" + "abcdefghijk1" + "_" + String.valueOf((char) 65).repeat(43);

    @TempDir
    Path tmp;

    @Test
    void liestNurTokenAusEigenerDateiMitRechten600Oder400() throws Exception {
        Path lesbar = datei(TOKEN, "rw-------");
        Path nurLesbar = datei(TOKEN, "r--------");

        assertThat(KlassifizierungsToken.ausDatei(lesbar)).isEqualTo(TOKEN);
        assertThat(KlassifizierungsToken.ausDatei(nurLesbar)).isEqualTo(TOKEN);
    }

    @Test
    void erkenntProduktiveTokensUndakzeptiertNurExpliziteDevOderTestkennungen() throws Exception {
        Path dev = datei("dev-lokaler-test", "rw-------");
        Path test = datei("test-lokaler-test", "rw-------");

        assertThat(KlassifizierungsToken.istProduktivesToken(TOKEN)).isTrue();
        assertThat(KlassifizierungsToken.istProduktivesToken("test-lokaler-test")).isFalse();
        assertThat(KlassifizierungsToken.ausDatei(dev)).isEqualTo("dev-lokaler-test");
        assertThat(KlassifizierungsToken.ausDatei(test)).isEqualTo("test-lokaler-test");
    }

    @Test
    void lehntZuWeiteRechteLinksUndUngueltigeTokensAbOhneWerteZuNennen() throws Exception {
        Path zuWeit = datei(TOKEN, "rw-r-----");
        Path falsch = datei("synthetisch-geheim", "rw-------");
        Path echt = datei(TOKEN, "rw-------");
        Path link = tmp.resolve("token-link");
        Files.createSymbolicLink(link, echt);

        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(zuWeit))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class);
        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(falsch))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class)
                .hasMessageNotContaining("synthetisch-geheim");
        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(link))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class);
    }

    private Path datei(String inhalt, String rechte) throws Exception {
        Path datei = Files.createTempFile(tmp, "token", "");
        Files.writeString(datei, inhalt);
        Files.setPosixFilePermissions(datei, PosixFilePermissions.fromString(rechte));
        return datei;
    }
}
