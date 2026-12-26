package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SftpSitzungskontingentMarkierungenIntegrationTest {
    private static final String BENUTZER = "scan-urinet";
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Inject StapelEmpfang empfang;
    @Inject MandantKontext kontext;
    @Inject AuftragTestHilfe auftraege;
    @Inject AbgleichAlarmQuelle alarmQuelle;
    @Inject Instance<AgroalDataSource> datenbank;

    @TempDir Path temp;

    @Test
    @Tag("spec-09")
    @Tag("req-1.11")
    void markierungWirdNachDatenbankCommitEntfernt() throws Exception {
        auftraege.vorbereiten();
        Instant zeitpunkt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        UUID id = id(BENUTZER, zeitpunkt);
        String schluessel = "scan:" + id + ":SFTP_SITZUNGSKONTINGENT_ERREICHT";
        Path datei = Files.createDirectories(temp.resolve(".sftp-alarme").resolve(BENUTZER))
                .resolve(id + ".json");
        Files.writeString(datei, """
                {"benutzer":"%s","zeitpunkt":"%s","kontingent":60}
                """.formatted(BENUTZER, zeitpunkt));
        entferneAlarm(schluessel);
        var markierungen = new SftpSitzungskontingentMarkierungen(temp, Map.of(BENUTZER, MANDANT),
                empfang, kontext);

        try {
            try (var thread = Executors.newSingleThreadExecutor()) {
                assertThat(thread.submit(() -> markierungen.verarbeiten(zeitpunkt)).get()).isEqualTo(1);
            }

            assertThat(datei).doesNotExist();
            assertThat(alarmQuelle.offene(MANDANT).stream()
                    .filter(befund -> befund.schluessel().equals(schluessel))).hasSize(1);
            assertThat(markierungen.verarbeiten(zeitpunkt)).isZero();
            assertThat(alarmQuelle.offene(MANDANT).stream()
                    .filter(befund -> befund.schluessel().equals(schluessel))).hasSize(1);
        } finally {
            entferneAlarm(schluessel);
        }
    }

    private void entferneAlarm(String schluessel) throws Exception {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement anweisung = verbindung.prepareStatement(
                     "delete from " + MANDANT.schema() + ".alarm where schluessel = ?")) {
            anweisung.setString(1, schluessel);
            anweisung.executeUpdate();
        }
    }

    private static UUID id(String benutzer, Instant zeitpunkt) {
        String stundenschluessel = zeitpunkt.truncatedTo(ChronoUnit.HOURS).toString();
        return UUID.nameUUIDFromBytes(("sftp-sitzungskontingent:" + benutzer + ":" + stundenschluessel)
                .getBytes(StandardCharsets.UTF_8));
    }
}
