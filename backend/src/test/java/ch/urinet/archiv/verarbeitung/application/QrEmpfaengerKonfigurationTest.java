package ch.urinet.archiv.verarbeitung.application;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Review PR #1805, Muss 2: Im Container (uid ohne Home, {@code read_only}) ist nur das Volume «arbeit» beschreibbar.
 * Das Arbeitsverzeichnis des Kommandos muss darum in prod darin liegen und darf nicht von {@code user.home} abhängen.
 */
class QrEmpfaengerKonfigurationTest {

    private static final String SCHLUESSEL = "archiv.qr-empfaenger.arbeitsverzeichnis";

    @Test
    void prodLegtDasArbeitsverzeichnisInsVolumeArbeit() throws IOException {
        SmallRyeConfig config = konfiguration("prod");
        String wert = config.getValue(SCHLUESSEL, String.class);

        assertThat(wert).isEqualTo("/var/lib/archiv/arbeit/qr-empfaenger")
                .doesNotContain(System.getProperty("user.home"));
        assertThat(Path.of(wert).startsWith(Path.of(config.getValue("archiv.arbeit.verzeichnis", String.class))))
                .isTrue();
    }

    @Test
    void werkzeugFolgtDemLokalenArbeitsverzeichnis() throws IOException {
        SmallRyeConfig config = konfiguration("werkzeug");

        assertThat(config.getValue(SCHLUESSEL, String.class))
                .isEqualTo(config.getValue("archiv.arbeit.verzeichnis", String.class) + "/qr-empfaenger");
    }

    private static SmallRyeConfig konfiguration(String profil) throws IOException {
        return new SmallRyeConfigBuilder().withProfile(profil).addDefaultInterceptors().addSystemSources()
                .withSources(new PropertiesConfigSource(
                        QrEmpfaengerKonfigurationTest.class.getClassLoader().getResource("application.properties")))
                .build();
    }
}
