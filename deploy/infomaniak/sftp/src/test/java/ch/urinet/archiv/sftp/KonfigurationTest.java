package ch.urinet.archiv.sftp;

import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.SshServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Konfiguration, Schlüsseldatei, Host-Schlüssel und Liste älterer Verfahren (Aufgabe 28.2). */
class KonfigurationTest {

    @TempDir
    Path tmp;

    @Test
    void standardwerteOhneAeltereVerfahren() {
        Konfiguration k = Konfiguration.aus(Map.of());
        assertThat(k.port()).isEqualTo(2222);
        assertThat(k.wurzel()).isEqualTo(Path.of("/srv/eingang"));
        assertThat(k.hostSchluessel()).isEqualTo(Path.of("/run/secrets/archiv_sftp_hostkey"));
        assertThat(k.schluesselDatei()).isEqualTo(Path.of("/run/secrets/archiv_sftp_schluessel"));
        assertThat(k.aeltereVerfahren()).isEmpty();
        assertThat(Konfiguration.aus(Map.of(Konfiguration.AELTERE_VERFAHREN, " ssh-rsa "))
                .aeltereVerfahren()).containsExactly("ssh-rsa");
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.AELTERE_VERFAHREN, "ssh-rsa,hmac-sha1")))
                .hasMessageContaining(Konfiguration.AELTERE_VERFAHREN);
        assertThat(k.maxFehlanmeldungen()).isEqualTo(5);
        assertThat(k.fehlanmeldeFenster()).isEqualTo(Duration.ofMinutes(10));
        assertThat(k.fehlanmeldeSperre()).isEqualTo(Duration.ofHours(1));
        assertThat(k.sitzungsLeerlauf()).isEqualTo(Duration.ofMinutes(2));
        assertThat(k.sitzungsMaxDauer()).isEqualTo(Duration.ofMinutes(30));
        assertThat(k.maxSitzungen()).isEqualTo(4);
        assertThat(k.maxDateigroesseBytes()).isEqualTo(200L * 1024 * 1024);
        assertThat(k.maxDateienProSitzung()).isEqualTo(1);
        assertThat(k.maxGesamtgroesseProSitzungBytes()).isEqualTo(200L * 1024 * 1024);
        assertThat(k.maxSitzungenProStunde()).isEqualTo(60);
    }

    @Test
    void sicherheitsgrenzenSindKonfigurierbarUndValidiert() {
        Konfiguration k = Konfiguration.aus(Map.of(
                Konfiguration.MAX_FEHLANMELDUNGEN, "3",
                Konfiguration.FEHLANMELDE_FENSTER, "PT5M",
                Konfiguration.FEHLANMELDE_SPERRZEIT, "PT2H",
                Konfiguration.SITZUNGS_LEERLAUF, "PT1M",
                Konfiguration.SITZUNGS_MAX_DAUER, "PT20M",
                Konfiguration.MAX_SITZUNGEN, "2",
                Konfiguration.MAX_SITZUNGEN_PRO_STUNDE, "3",
                Konfiguration.MAX_DATEIGROESSE, "1024",
                Konfiguration.MAX_DATEIEN_PRO_SITZUNG, "2",
                Konfiguration.MAX_GESAMTGROESSE_PRO_SITZUNG, "2048"));
        assertThat(k.maxFehlanmeldungen()).isEqualTo(3);
        assertThat(k.fehlanmeldeFenster()).isEqualTo(Duration.ofMinutes(5));
        assertThat(k.fehlanmeldeSperre()).isEqualTo(Duration.ofHours(2));
        assertThat(k.sitzungsLeerlauf()).isEqualTo(Duration.ofMinutes(1));
        assertThat(k.sitzungsMaxDauer()).isEqualTo(Duration.ofMinutes(20));
        assertThat(k.maxSitzungen()).isEqualTo(2);
        assertThat(k.maxSitzungenProStunde()).isEqualTo(3);
        assertThat(k.maxDateigroesseBytes()).isEqualTo(1024);
        assertThat(k.maxDateienProSitzung()).isEqualTo(2);
        assertThat(k.maxGesamtgroesseProSitzungBytes()).isEqualTo(2048);

        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_SITZUNGEN, "0")))
                .hasMessageContaining(Konfiguration.MAX_SITZUNGEN);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_SITZUNGEN_PRO_STUNDE, "0")))
                .hasMessageContaining(Konfiguration.MAX_SITZUNGEN_PRO_STUNDE);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_DATEIEN_PRO_SITZUNG, "0")))
                .hasMessageContaining(Konfiguration.MAX_DATEIEN_PRO_SITZUNG);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_GESAMTGROESSE_PRO_SITZUNG, "0")))
                .hasMessageContaining(Konfiguration.MAX_GESAMTGROESSE_PRO_SITZUNG);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.SITZUNGS_LEERLAUF, "PT0S")))
                .hasMessageContaining(Konfiguration.SITZUNGS_LEERLAUF);
    }

    @Test
    void dateiUndSitzungsgroesseBleibenInnerhalbDerScanEingangsgrenze() {
        long obergrenze = 200L * 1024 * 1024;
        assertThat(Konfiguration.aus(Map.of(Konfiguration.MAX_DATEIGROESSE, Long.toString(obergrenze)))
                .maxDateigroesseBytes()).isEqualTo(obergrenze);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_DATEIGROESSE,
                Long.toString(obergrenze + 1)))).hasMessageContaining(Konfiguration.MAX_DATEIGROESSE);
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.MAX_GESAMTGROESSE_PRO_SITZUNG,
                Long.toString(obergrenze + 1)))).hasMessageContaining(Konfiguration.MAX_GESAMTGROESSE_PRO_SITZUNG);
    }

    @Test
    void portNurUeber1024() {
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.PORT, "22")))
                .hasMessageContaining("ohne Root");
        assertThatThrownBy(() -> Konfiguration.aus(Map.of(Konfiguration.PORT, "zwei")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void schluesseldateiPrueftBenutzerUndSchluessel() throws Exception {
        String key = PublicKeyEntry.toString(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256).getPublic());
        String zweiterKey = PublicKeyEntry.toString(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256).getPublic());
        Path datei = tmp.resolve("schluessel");

        Files.writeString(datei, "\n# Kommentar\nscan-urinet " + key + " geraet\nscan-urinet " + key + "\n"
                + "scan-fabian " + zweiterKey + " zweites-geraet\n");
        assertThat(SchluesselDatei.lesen(datei)).containsOnlyKeys("scan-urinet", "scan-fabian")
                .extractingByKey("scan-urinet").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .hasSize(2);
        assertThat(SchluesselDatei.lesen(datei).get("scan-fabian")).hasSize(1);

        Files.writeString(datei, "root " + key + "\n");
        assertThatThrownBy(() -> SchluesselDatei.lesen(datei)).hasMessageContaining("mit «scan-» beginnen");

        Files.writeString(datei, "scan-urinet ssh-ed25519 AAAAkaputt\n");
        assertThatThrownBy(() -> SchluesselDatei.lesen(datei)).hasMessageContaining("Zeile 1")
                .hasMessageNotContaining("AAAAkaputt");

        Files.writeString(datei, "# leer\n");
        assertThatThrownBy(() -> SchluesselDatei.lesen(datei)).hasMessageContaining("keinen Scan-Benutzer");
    }

    @Test
    void ohneHostSchluesselKeinStart() throws Exception {
        String key = PublicKeyEntry.toString(KeyUtils.generateKeyPair(KeyPairProvider.SSH_ED25519, 256).getPublic());
        Path schluessel = Files.writeString(tmp.resolve("schluessel"), "scan-test " + key + "\n");
        Path host = tmp.resolve("fehlt");
        Konfiguration k = new Konfiguration(2222, tmp.resolve("eingang"), host, schluessel, List.of());
        assertThatThrownBy(() -> ScanServer.bauen(k, new JsonLog(z -> { })))
                .hasMessageContaining("Host-Schlüssel fehlt");
        assertThat(host).doesNotExist();
    }

    @Test
    void aeltereVerfahrenNurBekannteUndHinten() {
        SshServer server = SshServer.setUpDefaultServer();
        Verfahren.anwenden(server, List.of("ssh-rsa"));
        Map<String, List<String>> namen = Verfahren.namen(server);
        assertThat(namen.get("signatur")).endsWith("ssh-rsa");
        assertThat(namen.get("schluesseltausch")).noneMatch(Verfahren::istAelter);
        assertThat(namen.get("mac")).noneMatch(Verfahren::istAelter);
        assertThat(namen.get("verschluesselung")).noneMatch(Verfahren::istAelter);

        assertThatThrownBy(() -> Verfahren.anwenden(SshServer.setUpDefaultServer(), List.of("ssh-rza")))
                .hasMessageContaining("ausschliesslich ssh-rsa");
        assertThatThrownBy(() -> Verfahren.anwenden(SshServer.setUpDefaultServer(),
                List.of("diffie-hellman-group14-sha1", "hmac-sha1")))
                .hasMessageContaining("ausschliesslich ssh-rsa");
    }

    @Test
    void jsonLogMaskiertSonderzeichen() {
        assertThat(JsonLog.json(Map.of("a", "x\"y\\z\n\u0001"))).isEqualTo("{\"a\":\"x\\\"y\\\\z\\n\\u0001\"}");
        assertThat(JsonLog.json(List.of(1, true, "b"))).isEqualTo("[1,true,\"b\"]");
    }
}
