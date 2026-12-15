package ch.urinet.archiv.verarbeitung.adapter.in.start;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.SecretDateienTest;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.config.SmallRyeConfig;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.logging.Level;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("start-1")
@QuarkusTest
@TestProfile(SecretDateienTest.ProdMitSecretDateien.class)
class SmtpPasswortStartTest {

    @Inject
    SmtpPasswortPruefung pruefung;

    @Test
    void fehlendesPasswortWirdAlsWarnungOhneKonfigurationswerteGeloggt() {
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            pruefung.aktualisieren(ConfigProvider.getConfig().unwrap(SmallRyeConfig.class)::getConfigValue);

            assertThat(log.eintraege()).filteredOn(eintrag ->
                            eintrag.getLevel().intValue() == Level.WARNING.intValue())
                    .singleElement().satisfies(eintrag -> assertThat(log.nachricht(eintrag))
                            .contains("Mail-Versand").doesNotContain("ARCHIV_SMTP_PASSWORT",
                                    "QUARKUS_MAILER_PASSWORD"));
            assertThat(log.volltext()).doesNotContain("ARCHIV_SMTP_PASSWORT", "QUARKUS_MAILER_PASSWORD");
        }
    }
}
