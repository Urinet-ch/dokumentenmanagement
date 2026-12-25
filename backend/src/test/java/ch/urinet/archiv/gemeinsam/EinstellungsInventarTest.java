package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EinstellungsInventarTest {
    @Test
    void alleKonfigurationsschluesselSindImInventar() throws IOException {
        assertThat(EinstellungsInventar.luecken()).isEmpty();
    }

    @Test
    void alleInventareintraegeEntsprechenAktuellenKonfigurationsschluesseln() throws IOException {
        assertThat(EinstellungsInventar.veralteteInventareintraege()).isEmpty();
    }

    @Test
    void dokumentierteSchluesselSindImCodeOderBegruendeteAusnahme() throws IOException {
        assertThat(EinstellungsInventar.undokumentierteReferenzen()).isEmpty();
        assertThat(EinstellungsInventar.verwendeteAusnahmen())
                .containsExactlyInAnyOrder(
                        "archiv.apps.urinet.ch",
                        "archiv.browser-backend",
                        "archiv.dump",
                        "archiv.dump.age",
                        "archiv.endpunkt-inventar.generieren",
                        "archiv.einfuehrung",
                        "archiv.example.invalid",
                        "archiv.ki.token-datei",
                        "archiv.php",
                        "archiv.tsa.url");
    }

    @Test
    void unbekannteUndMehrdeutigeSchluesselWerdenNichtStillKlassifiziert() {
        var inventar = EinstellungsInventar.inventar(List.of(
                "### Klasse (a)", "| Wert | `archiv.chat.aufbewahrung` | Grenzen |",
                "### Klasse (b)", "| `archiv.chat.*` | Betrieb | Grund |"));
        assertThat(EinstellungsInventar.klasse("archiv.chat.aufbewahrung", inventar)).isEqualTo('a');
        assertThat(EinstellungsInventar.klasse("archiv.chat.rate", inventar)).isEqualTo('b');
        assertThat(EinstellungsInventar.klasse("archiv.unbekannt", inventar)).isNull();
        var doppelt = EinstellungsInventar.inventar(List.of(
                "### Klasse (a)", "| Wert | `archiv.chat.rate` | Grenzen |",
                "### Klasse (b)", "| `archiv.chat.rate` | Betrieb | Grund |"));
        assertThatThrownBy(() -> EinstellungsInventar.klasse("archiv.chat.rate", doppelt))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void stapelTrennungZeitgrenzeIstImInventarUndAlsDauerKonfiguriert() throws IOException {
        String schluessel = "archiv.stapel.trennung.transaktion-zeitgrenze";
        assertThat(EinstellungsInventar.klasseImInventar(schluessel)).isEqualTo('b');
        Properties properties = new Properties();
        try (var leser = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(leser);
        }

        assertThat(properties.getProperty(schluessel)).isEqualTo("540s");
        assertThat(properties).doesNotContainKey("archiv.stapel.trennung-transaktion-zeitgrenze");
    }

    @Test
    void verarbeitungsgrenzenSindImInventarUndAlsStartwerteKonfiguriert() throws IOException {
        Properties properties = new Properties();
        try (var leser = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(leser);
        }

        assertThat(EinstellungsInventar.klasseImInventar("archiv.ocr.max-speicher-bytes")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.ocr.max-pixel")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.ocr.max-seiten")).isEqualTo('b');
        assertThat(properties.getProperty("archiv.ocr.max-speicher-bytes")).isEqualTo("1073741824");
        assertThat(properties.getProperty("archiv.ocr.max-pixel")).isEqualTo("36000000");
        assertThat(properties.getProperty("archiv.ocr.max-seiten")).isEqualTo("500");
    }

    @Test
    void erfassungsAusgabetokenSindKonfiguriert() throws IOException {
        Properties properties = new Properties();
        try (var leser = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(leser);
        }

        assertThat(EinstellungsInventar.klasseImInventar("archiv.ki.erfassung.max-tokens")).isEqualTo('b');
        assertThat(properties.getProperty("archiv.ki.erfassung.max-tokens")).isEqualTo("1024");
    }

    @Test
    void stapelpruefungAnalyseVorschauUndUploadKontingentSindKonfiguriert() throws IOException {
        Properties properties = new Properties();
        try (var leser = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(leser);
        }

        assertThat(EinstellungsInventar.klasseImInventar("archiv.scan.max-groesse")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.scan.platz.hartschwelle")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.stapel.seitenanalyse.max-seiten")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.stapel.seitenanalyse.seitenzeitgrenze")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.stapel.seitenanalyse.gesamtzeitgrenze"))
                .isEqualTo('b');
        assertThat(properties.getProperty("archiv.scan.max-groesse")).isEqualTo("209715200");
        assertThat(properties.getProperty("archiv.scan.platz.hartschwelle")).isEqualTo("3221225472");
        assertThat(properties.getProperty("archiv.scan.platz.warnschwelle")).isEqualTo("4294967296");
        assertThat(properties.getProperty("archiv.stapel.seitenanalyse.max-seiten")).isEqualTo("300");
        assertThat(properties.getProperty("archiv.stapel.seitenanalyse.seitenzeitgrenze")).isEqualTo("30s");
        assertThat(properties.getProperty("archiv.stapel.seitenanalyse.gesamtzeitgrenze")).isEqualTo("10m");
        assertThat(EinstellungsInventar.klasseImInventar("archiv.upload.grenzen.anfragen-je-fenster")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.upload.grenzen.import-anfragen-je-fenster"))
                .isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.upload.grenzen.bytes-je-fenster")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.upload.grenzen.zeitfenster")).isEqualTo('b');
        assertThat(properties.getProperty("archiv.upload.grenzen.anfragen-je-fenster")).isEqualTo("10");
        assertThat(properties.getProperty("archiv.upload.grenzen.import-anfragen-je-fenster")).isEqualTo("200");
        assertThat(properties.getProperty("archiv.upload.grenzen.bytes-je-fenster")).isEqualTo("1024M");
        assertThat(properties.getProperty("archiv.upload.grenzen.zeitfenster")).isEqualTo("1h");
        assertThat(EinstellungsInventar.klasseImInventar("archiv.upload.platzreserve")).isEqualTo('b');
        assertThat(properties.getProperty("archiv.upload.platzreserve")).isEqualTo("3G");
    }

    @Test
    void mailZerlegungHatGrenzenImInventar() throws IOException {
        Properties properties = new Properties();
        try (var leser = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(leser);
        }
        assertThat(EinstellungsInventar.klasseImInventar("archiv.mail.mime-max-tiefe")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.mail.zerlegung-zeitgrenze")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.mail.html-zeitgrenze")).isEqualTo('b');
        assertThat(EinstellungsInventar.klasseImInventar("archiv.mail.quarantaene.alarm-mindestmenge")).isEqualTo('b');
        assertThat(properties.getProperty("archiv.mail.mime-max-tiefe")).isEqualTo("32");
        assertThat(properties.getProperty("archiv.mail.zerlegung-zeitgrenze")).isEqualTo("5s");
        assertThat(properties.getProperty("archiv.mail.html-zeitgrenze")).isEqualTo("500ms");
        assertThat(properties.getProperty("archiv.mail.quarantaene.alarm-mindestmenge")).isEqualTo("5");
    }

    @Test
    void testprofilWirdUebersprungenAberAndereProfileWerdenGeprueft() {
        assertThat(EinstellungsInventar.schluessel("%test.archiv.neu")).isNull();
        assertThat(EinstellungsInventar.schluessel("%dev.archiv.neu")).isEqualTo("archiv.neu");
        assertThat(EinstellungsInventar.schluessel("%test,dev.archiv.neu")).isEqualTo("archiv.neu");
        assertThat(EinstellungsInventar.schluessel("quarkus.neu")).isNull();
    }
}
