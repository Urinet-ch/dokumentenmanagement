package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.konfiguration.domain.SteuerVertraulichkeit;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FunktionenTest {

    private static Konfiguration.Art art(boolean aktiv, String... gruppen) {
        return new Konfiguration.Art("PROBE", "Probe", null, List.of(gruppen), List.of(), null, "NORMAL",
                new Konfiguration.Aufbewahrung(null, null), false, aktiv);
    }

    @Test
    void finanzIstNurBeiMindestensEinerAktivenFinanzArtVerfuegbar() {
        Funktionen ohneFinanz = new Funktionen(() -> new Konfiguration(1, null,
                List.of(art(true, "allgemein"), art(false, "finanz"))));
        Funktionen mitFinanz = new Funktionen(() -> new Konfiguration(1, null,
                List.of(art(false, "finanz"), art(true, "finanz"))));

        assertThat(ohneFinanz.finanzVerfuegbar()).isFalse();
        assertThat(mitFinanz.finanzVerfuegbar()).isTrue();
    }

    @Test
    void steuerfunktionIstUnabhaengigVonAktivenFinanzarten() {
        var kategorie = new SteuerkategorieEinstellung("AUFWAND", "Aufwand", null,
                SteuerAnwendungsbereich.FIRMA, SteuerKategorieStatus.AKTIV,
                SteuerVertraulichkeit.NORMAL, false, 10, List.of());
        var steuer = new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of(kategorie));
        var funktionen = new Funktionen(() -> new Konfiguration(1, null, List.of(art(false, "finanz"),
                art(true, "allgemein")), List.of(), List.of(), Konfiguration.KiTexte.LEER, List.of(), steuer));

        assertThat(funktionen.finanzVerfuegbar()).isFalse();
        assertThat(funktionen.steuerVerfuegbar()).isTrue();
    }

    @Test
    void steuerjahrExportIstNurImPrivatmandantenVerfuegbar() {
        var privat = new Funktionen(() -> new Konfiguration(1, null, List.of(), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.PRIVAT, true, List.of())));
        var firma = new Funktionen(() -> new Konfiguration(1, null, List.of(), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of())));

        assertThat(privat.steuerjahrExportVerfuegbar()).isTrue();
        assertThat(firma.steuerjahrExportVerfuegbar()).isFalse();
    }
}
