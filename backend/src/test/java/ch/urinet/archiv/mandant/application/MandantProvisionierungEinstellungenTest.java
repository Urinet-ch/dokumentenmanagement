package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MandantProvisionierungEinstellungenTest {

    @Test
    void uebernimmtAlleSeedEinstellungenMitNeuemGeschaeftsjahresende() {
        var seed = new Konfiguration.Einstellungen("03-31",
                new Konfiguration.Kennungen("SYNTHETISCH", List.of("SYNTHETISCHE-IBAN")),
                new Konfiguration.EinstellungenBranding("Synthetischer Name", "#123456"),
                new Konfiguration.ChatEinstellungen(37),
                new Konfiguration.WebseitenChatEinstellungen(19),
                new Konfiguration.WissenEinstellungen(321, 654, 987,
                        new Konfiguration.LintZeitplan(DayOfWeek.TUESDAY, 17)),
                new Konfiguration.StapelEinstellungen(new BigDecimal("2.7")),
                new Konfiguration.ErstklassifizierungEinstellungen("lokal-zuerst"));

        var uebernommen = seed.mitGeschaeftsjahrEnde("06-30");

        assertThat(uebernommen.geschaeftsjahrEnde()).isEqualTo("06-30");
        assertThat(uebernommen)
                .usingRecursiveComparison()
                .ignoringFields("geschaeftsjahrEnde")
                .isEqualTo(seed);
    }
}
