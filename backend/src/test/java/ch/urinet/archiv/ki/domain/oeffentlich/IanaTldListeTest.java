package ch.urinet.archiv.ki.domain.oeffentlich;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class IanaTldListeTest {

    private static final String RESSOURCE = "/ch/urinet/archiv/ki/domain/oeffentlich/iana-tlds.txt";
    private static final Pattern VERSION = Pattern.compile("^# Version (\\d{8})\\d{2}, Last Updated .+$");

    @Test
    void listeIstHoechstensNeunMonateAlt() throws IOException {
        InputStream quelle = getClass().getResourceAsStream(RESSOURCE);
        assertThat(quelle).as("Die IANA-TLD-Liste fehlt unter %s", RESSOURCE).isNotNull();

        try (BufferedReader leser = new BufferedReader(new InputStreamReader(quelle, StandardCharsets.US_ASCII))) {
            leser.readLine();
            String versionszeile = leser.readLine();
            Matcher version = VERSION.matcher(versionszeile == null ? "" : versionszeile);
            assertThat(version.matches())
                    .as("Der IANA-Listenkopf muss eine Version im Format YYYYMMDDnn enthalten")
                    .isTrue();

            LocalDate aktualisiert = LocalDate.parse(version.group(1), DateTimeFormatter.BASIC_ISO_DATE);
            assertThat(aktualisiert)
                    .as("IANA-TLD-Liste Version %s ist älter als neun Monate. Aktualisiere sie halbjährlich "
                            + "manuell aus https://data.iana.org/TLD/tlds-alpha-by-domain.txt; "
                            + "die Anwendung lädt die Liste nie zur Laufzeit.", version.group(1))
                    .isAfterOrEqualTo(LocalDate.now().minusMonths(9));
        }
    }
}
