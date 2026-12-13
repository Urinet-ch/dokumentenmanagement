package ch.urinet.archiv.mandant;

import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.KonfigurationSeed;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class PrivaterMandantSeedTest {
    @Inject KonfigurationSeed seed;
    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject ObjectMapper json;

    @Test
    void privaterSeedWirdAlsVersionEingespielt() throws Exception {
        var code = new MandantCode("fabian-aschwanden");
        var gelesen = seed.lesen(code);
        assertThat(gelesen.pruefen()).isEmpty();
        assertThat(gelesen.einstellungen().geschaeftsjahrEnde()).isEqualTo("12-31");
        assertThat(gelesen.steuer().mandantenart()).isEqualTo(SteuerMandantenart.PRIVAT);
        assertThat(gelesen.steuer().funktionVerfuegbar()).isTrue();
        assertThat(gelesen.steuer().kategorien())
                .allSatisfy(kategorie -> assertThat(kategorie.bereich()).isEqualTo(SteuerAnwendungsbereich.PRIVAT));

        try (var vorlage = getClass().getClassLoader().getResourceAsStream("seed/vorlagen/steuer-privat.json");
             var datei = getClass().getClassLoader().getResourceAsStream("seed/fabian-aschwanden/konfiguration.json")) {
            assertThat(vorlage).isNotNull();
            assertThat(datei).isNotNull();
            var erwartet = (ObjectNode) json.readTree(vorlage).path("steuer");
            erwartet.put("funktionAktiv", true);
            assertThat(json.readTree(datei).path("steuer")).isEqualTo(erwartet);
        }

        var mandant = provisionierung.anlegen(code.wert(), "fabianAschwanden", null);
        assertThat(mandant.geschaeftsjahresende().wert()).isEqualTo("12-31");
        try (var verbindung = datenbank.get().getConnection();
             var befehl = verbindung.createStatement();
             var ergebnis = befehl.executeQuery("select inhalt::text from " + code.schema()
                     + ".konfiguration_version where quelle = 'SEED'")) {
            assertThat(ergebnis.next()).isTrue();
            var gespeichert = json.readTree(ergebnis.getString(1));
            assertThat(gespeichert.path("steuer")).isEqualTo(json.valueToTree(gelesen.steuer()));
            assertThat(gespeichert.path("arten").findValuesAsText("code"))
                    .contains("LOHNAUSWEIS", "BANKAUSZUG", "GESUNDHEIT", "VERTRAG");
            assertThat(ergebnis.next()).isFalse();
        }
    }
}
