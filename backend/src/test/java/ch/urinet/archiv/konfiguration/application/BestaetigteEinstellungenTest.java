package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BestaetigteEinstellungenTest {

    @Test
    void liestMehrereBekannteSchluesselMitLeerraum() {
        var einstellungen = BestaetigteEinstellungen.lesen(
                " \tchat.aufbewahrungMonate  ,  webseitenChat.aufbewahrungTage\n");

        assertThat(einstellungen.schluessel())
                .containsExactlyInAnyOrder("chat.aufbewahrungMonate", "webseitenChat.aufbewahrungTage");
        assertThat(einstellungen.gueltig()).isTrue();
        einstellungen.pruefen();
    }

    @Test
    void prueftUnbekannteLeereUndZuLangeEingabenMitBefundcode() {
        pruefeUngueltig("nicht.bekannt");
        pruefeUngueltig("chat.aufbewahrungMonate,");
        var schluessel = "chat.aufbewahrungMonate";
        pruefeUngueltig(" ".repeat(1025 - schluessel.length()) + schluessel);
    }

    @Test
    void akzeptiertLeereEingaben() {
        for (String text : new String[] { null, "", " \t\n" }) {
            var einstellungen = BestaetigteEinstellungen.lesen(text);

            assertThat(einstellungen.schluessel()).isEmpty();
            assertThat(einstellungen.gueltig()).isTrue();
            einstellungen.pruefen();
        }
    }

    @Test
    void schluesselSindEineUnveraenderlicheKopie() {
        var quelle = new HashSet<>(Set.of("chat.aufbewahrungMonate"));
        var einstellungen = new BestaetigteEinstellungen(quelle, true);

        quelle.add("webseitenChat.aufbewahrungTage");

        assertThat(einstellungen.schluessel()).containsExactly("chat.aufbewahrungMonate");
        assertThatThrownBy(() -> einstellungen.schluessel().add("wissen.budgetTokens"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static void pruefeUngueltig(String text) {
        var einstellungen = BestaetigteEinstellungen.lesen(text);

        assertThat(einstellungen.gueltig()).isFalse();
        assertThatThrownBy(einstellungen::pruefen)
                .isInstanceOfSatisfying(KonfigurationUngueltig.class, fehler ->
                        assertThat(fehler.befunde()).singleElement()
                                .extracting(KonfigurationUngueltig.Befund::code)
                                .isEqualTo("BESTAETIGUNG_UNGUELTIG"));
    }
}
