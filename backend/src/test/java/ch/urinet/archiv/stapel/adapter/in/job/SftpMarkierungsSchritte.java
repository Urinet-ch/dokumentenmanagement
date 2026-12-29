package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.AbgleichAlarmQuelle;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

public class SftpMarkierungsSchritte {
    private static final String BENUTZER = "scan-urinet";
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Inject
    StapelEmpfang empfang;

    @Inject
    MandantKontext kontext;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    AbgleichAlarmQuelle alarmQuelle;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private Path temp;
    private Path markierungsdatei;
    private Instant zeitpunkt;
    private String schluessel;
    private SftpSitzungskontingentMarkierungen markierungen;

    @Angenommen("eine synthetische SFTP-Kontingentmarkierung für «scan-urinet» liegt vor")
    public void markierungAnlegen() throws Exception {
        auftraege.vorbereiten();
        zeitpunkt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        UUID id = id(BENUTZER, zeitpunkt);
        schluessel = "scan:" + id + ":SFTP_SITZUNGSKONTINGENT_ERREICHT";
        temp = Files.createTempDirectory("archiv-sftp-alarm-");
        markierungsdatei = Files.createDirectories(temp.resolve(".sftp-alarme").resolve(BENUTZER))
                .resolve(id + ".json");
        Files.writeString(markierungsdatei, """
                {"benutzer":"%s","zeitpunkt":"%s","kontingent":60}
                """.formatted(BENUTZER, zeitpunkt));
        alarmEntfernen();
        markierungen = new SftpSitzungskontingentMarkierungen(temp, Map.of(BENUTZER, MANDANT), empfang, kontext);
    }

    @Wenn("das Backend die SFTP-Kontingentmarkierungen verarbeitet")
    public void markierungenVerarbeiten() throws Exception {
        try (var thread = Executors.newSingleThreadExecutor()) {
            assertThat(thread.submit(() -> markierungen.verarbeiten(zeitpunkt)).get()).isEqualTo(1);
        }
    }

    @Dann("wird ein App-Alarm vorgemerkt und die Markierung entfernt")
    public void alarmVorgemerkt() throws Exception {
        assertThat(markierungsdatei).doesNotExist();
        assertThat(alarmQuelle.offene(MANDANT).stream()
                .filter(befund -> befund.schluessel().equals(schluessel))).hasSize(1);
        assertThat(markierungen.verarbeiten(zeitpunkt)).isZero();
        assertThat(alarmQuelle.offene(MANDANT).stream()
                .filter(befund -> befund.schluessel().equals(schluessel))).hasSize(1);
    }

    @After
    public void aufraeumen() throws Exception {
        if (schluessel != null) {
            alarmEntfernen();
        }
        if (temp != null) {
            try (Stream<Path> pfade = Files.walk(temp)) {
                for (Path pfad : pfade.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(pfad);
                }
            }
        }
    }

    private void alarmEntfernen() throws Exception {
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
