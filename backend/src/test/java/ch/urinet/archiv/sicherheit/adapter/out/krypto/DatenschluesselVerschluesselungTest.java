package ch.urinet.archiv.sicherheit.adapter.out.krypto;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import io.smallrye.config.source.file.FileSystemConfigSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Schutzregel für {@code archiv_data_key} (tech.md Regel 7; Spec 02, design.md «Verschluesselung»): optional, in prod
 * nur aus der Secret-Datei, ein ungültiger Schlüssel bricht ab, ohne den Inhalt zu nennen. Wie {@code SecretPruefungTest}
 * mit Datei-Quelle und einer Quelle, die die Umgebung nachbildet.
 */
class DatenschluesselVerschluesselungTest {

    @TempDir
    Path verzeichnis;

    @Test
    void ohneDateiOderMitLeererDateiNichtVerfuegbar() throws Exception {
        assertThat(new DatenschluesselVerschluesselung(config(Map.of()), true).verfuegbar()).isFalse();
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "");
        DatenschluesselVerschluesselung leer = new DatenschluesselVerschluesselung(config(Map.of()), true);
        assertThat(leer.verfuegbar()).isFalse();
        assertThatThrownBy(() -> leer.verschluesseln(new byte[1], "b")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void gueltigeDateiIstVerfuegbar() throws Exception {
        Files.writeString(verzeichnis.resolve("archiv_data_key"), schluessel() + "\n");
        DatenschluesselVerschluesselung krypto = new DatenschluesselVerschluesselung(config(Map.of()), true);
        assertThat(krypto.verfuegbar()).isTrue();
        byte[] chiffrat = krypto.verschluesseln("pw".getBytes(StandardCharsets.UTF_8), "b");
        assertThat(krypto.entschluesseln(chiffrat, "b")).isEqualTo("pw".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void ausDerUmgebungNurWennNichtNurDateiVerlangt() {
        String wert = schluessel();
        assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of("archiv_data_key", wert)), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Secret-Datei")
                .hasMessageNotContaining(wert);
        assertThat(new DatenschluesselVerschluesselung(config(Map.of("archiv_data_key", wert)), false).verfuegbar())
                .isTrue();
    }

    @Test
    void ungueltigeDateiBrichtAbOhneDenInhaltZuNennen() throws Exception {
        String kurz = Base64.getEncoder().encodeToString(new byte[16]);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), kurz);
        assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of()), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("archiv_data_key ungültig")
                .hasMessageNotContaining(kurz);
    }

    @Test
    void formatgrenzenFuerAktuellenUndVorherigenSchluessel() throws Exception {
        String schluessel = Base64.getEncoder().encodeToString(new byte[32]);
        for (String wert : List.of("02:" + schluessel, "00000000002:" + schluessel, "+2:" + schluessel,
                "٢:" + schluessel, " \t02: \t" + schluessel + "\n", "2:" + schluessel.substring(0, 43),
                "2147483647:" + schluessel)) {
            Files.writeString(verzeichnis.resolve("archiv_data_key"), wert);
            Files.deleteIfExists(verzeichnis.resolve("archiv_data_key_vorher"));
            DatenschluesselVerschluesselung aktuell = new DatenschluesselVerschluesselung(config(Map.of()), true);
            int version = ByteBuffer.wrap(aktuell.verschluesseln(new byte[0], "b"), 8, 4).getInt();
            assertThat(version).isEqualTo(wert.startsWith("2147483647:") ? Integer.MAX_VALUE : 2);

            Files.writeString(verzeichnis.resolve("archiv_data_key"), "1:" + schluessel);
            Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), wert);
            assertThat(new DatenschluesselVerschluesselung(config(Map.of()), true).verfuegbar()).isTrue();
        }
        for (String wert : List.of(":".concat(schluessel), "2::" + schluessel, "2 :" + schluessel,
                "2:" + schluessel.substring(0, 10) + " " + schluessel.substring(10),
                "0:" + schluessel, "-1:" + schluessel, "2147483648:" + schluessel)) {
            Files.deleteIfExists(verzeichnis.resolve("archiv_data_key_vorher"));
            Files.writeString(verzeichnis.resolve("archiv_data_key"), wert);
            assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of()), true))
                    .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(wert);
            Files.writeString(verzeichnis.resolve("archiv_data_key"), "1:" + schluessel);
            Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), wert);
            assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of()), true))
                    .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(wert);
        }
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "02:" + schluessel);
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), "2:" + schluessel);
        assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of()), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Versionen");
    }

    @Test
    void base64UnterscheidetGrossUndKleinschreibung() throws Exception {
        String gross = Base64.getEncoder().encodeToString(new byte[32]);
        String klein = "a" + gross.substring(1);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + gross);
        byte[] chiffrat = new DatenschluesselVerschluesselung(config(Map.of()), true)
                .verschluesseln(new byte[]{1}, "b");
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + klein);
        DatenschluesselVerschluesselung anderer = new DatenschluesselVerschluesselung(config(Map.of()), true);
        assertThatThrownBy(() -> anderer.entschluesseln(chiffrat, "b"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void wechselLiestAltbestandBindetDenBezugUndIstIdempotent() throws Exception {
        String alt = schluessel();
        String neu = schluessel();
        String bezug = "integration_mail.passwort:mandant-a";
        byte[] klartext = "synthetisch".getBytes(StandardCharsets.UTF_8);
        byte[] altbestand = Datenschluessel.aus(alt).verschluesseln(klartext, bezug);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), alt);
        byte[] altVersioniert = new DatenschluesselVerschluesselung(config(Map.of()), true)
                .verschluesseln(klartext, bezug);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + neu);
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), alt);
        DatenschluesselVerschluesselung rotation = new DatenschluesselVerschluesselung(config(Map.of()), true);

        assertThat(rotation.entschluesseln(altbestand, bezug)).isEqualTo(klartext);
        assertThat(rotation.entschluesseln(altVersioniert, bezug)).isEqualTo(klartext);
        assertThat(rotation.entschluesseln(rotation.neuVerschluesseln(altVersioniert, bezug).orElseThrow(), bezug))
                .isEqualTo(klartext);
        byte[] neuChiffrat = rotation.neuVerschluesseln(altbestand, bezug).orElseThrow();
        assertThat(Arrays.copyOfRange(neuChiffrat, 0, 8))
                .isEqualTo("URINETDK".getBytes(StandardCharsets.US_ASCII));
        assertThat(java.nio.ByteBuffer.wrap(neuChiffrat, 8, 4).getInt()).isEqualTo(2);
        assertThat(rotation.entschluesseln(neuChiffrat, bezug)).isEqualTo(klartext);
        assertThat(rotation.neuVerschluesseln(neuChiffrat, bezug)).isEmpty();
        assertThatThrownBy(() -> rotation.entschluesseln(neuChiffrat, "integration_mail.passwort:mandant-b"))
                .isInstanceOf(IllegalArgumentException.class);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + schluessel());
        DatenschluesselVerschluesselung falsch = new DatenschluesselVerschluesselung(config(Map.of()), true);
        assertThatThrownBy(() -> falsch.entschluesseln(neuChiffrat, bezug))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rueckrotationMitBeidenSchluesselnFunktioniertAberAltesFormatBleibtInkompatibel() throws Exception {
        String alt = schluessel();
        String neu = schluessel();
        String bezug = "integration_mail.passwort:mandant-a";
        byte[] klartext = "synthetisch".getBytes(StandardCharsets.UTF_8);
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + neu);
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), "1:" + alt);
        byte[] chiffratNeu = new DatenschluesselVerschluesselung(config(Map.of()), true)
                .verschluesseln(klartext, bezug);

        Files.writeString(verzeichnis.resolve("archiv_data_key"), "1:" + alt);
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), "2:" + neu);
        DatenschluesselVerschluesselung rueckrotation = new DatenschluesselVerschluesselung(config(Map.of()), true);
        byte[] chiffratZurueck = rueckrotation.neuVerschluesseln(chiffratNeu, bezug).orElseThrow();

        assertThat(ByteBuffer.wrap(chiffratZurueck, 8, 4).getInt()).isEqualTo(1);
        assertThat(rueckrotation.entschluesseln(chiffratZurueck, bezug)).isEqualTo(klartext);
        assertThatThrownBy(() -> Datenschluessel.aus(alt).entschluesseln(chiffratZurueck, bezug))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void vorherigerSchluesselMussAusDateiKommenUndEineAndereVersionHaben() throws Exception {
        Files.writeString(verzeichnis.resolve("archiv_data_key"), schluessel());
        assertThatThrownBy(() -> new DatenschluesselVerschluesselung(
                config(Map.of("archiv_data_key_vorher", "2:" + schluessel())), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Secret-Datei");
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), schluessel());
        assertThatThrownBy(() -> new DatenschluesselVerschluesselung(config(Map.of()), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Versionen");
    }

    @Test
    void altbestandMitKennungImZufaelligenIvBleibtLesbar() throws Exception {
        String alt = schluessel();
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + schluessel());
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), alt);
        byte[] iv = ByteBuffer.allocate(12).put("URINETDK".getBytes(StandardCharsets.US_ASCII)).putInt(2).array();
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Base64.getDecoder().decode(alt), "AES"),
                new GCMParameterSpec(128, iv));
        aes.updateAAD("bezug".getBytes(StandardCharsets.UTF_8));
        byte[] klartext = "synthetischer Altbestand".getBytes(StandardCharsets.UTF_8);
        byte[] rest = aes.doFinal(klartext);
        byte[] chiffrat = ByteBuffer.allocate(iv.length + rest.length).put(iv).put(rest).array();
        assertThat(new DatenschluesselVerschluesselung(config(Map.of()), true).entschluesseln(chiffrat, "bezug"))
                .isEqualTo(klartext);
    }

    @Test
    void kennungUndVersionSindAuthentifiziert() throws Exception {
        Files.writeString(verzeichnis.resolve("archiv_data_key"), "2:" + schluessel());
        Files.writeString(verzeichnis.resolve("archiv_data_key_vorher"), schluessel());
        DatenschluesselVerschluesselung krypto = new DatenschluesselVerschluesselung(config(Map.of()), true);
        byte[] chiffrat = krypto.verschluesseln(new byte[]{1}, "bezug");
        chiffrat[11] = 1;
        assertThatThrownBy(() -> krypto.entschluesseln(chiffrat, "bezug"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private SmallRyeConfig config(Map<String, String> umgebung) {
        return new SmallRyeConfigBuilder()
                .withSources(new PropertiesConfigSource(umgebung, "EnvConfigSource", 300),
                        new FileSystemConfigSource(verzeichnis.toFile()))
                .build();
    }

    private static String schluessel() {
        byte[] roh = new byte[32];
        new SecureRandom().nextBytes(roh);
        return Base64.getEncoder().encodeToString(roh);
    }
}
