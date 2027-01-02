package ch.urinet.archiv.importe.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ZeilenPruefungVorrangTest {

    private static final int SPALTEN = 3;
    private static final int FELD_GRENZE = 10;
    private static final Zuordnung ZUORDNUNG = new Zuordnung(null,
            Map.of(ImportFeld.NAME, 0, ImportFeld.GELOESCHT, 1));

    @Test
    void strukturfehlerHabenVorrangVorLoeschmarkierung() {
        List<String> falscheSpaltenzahl = List.of("vertraulicher Inhalt", "true");
        ZeilenPruefung.Befund spaltenzahl = pruefen(falscheSpaltenzahl);

        assertThat(spaltenzahl.ergebnis()).isEqualTo(ZeilenPruefung.Ergebnis.FEHLER);
        assertThat(spaltenzahl.werteVerwerfen()).isFalse();
        assertThat(spaltenzahl.meldung()).doesNotContain("vertraulicher Inhalt");

        ZeilenPruefung.Befund feldlaenge = pruefen(List.of("Kontakt", "true", "vertraulicher Feldinhalt"));

        assertThat(feldlaenge.ergebnis()).isEqualTo(ZeilenPruefung.Ergebnis.FEHLER);
        assertThat(feldlaenge.werteVerwerfen()).isTrue();
        assertThat(feldlaenge.meldung()).doesNotContain("vertraulicher Feldinhalt");
    }

    @Test
    void gueltigeStrukturPrueftLoeschmarkierungVorPflichtfeld() {
        ZeilenPruefung.Befund geloescht = pruefen(List.of("Kontakt", "true", ""));

        assertThat(geloescht).isEqualTo(ZeilenPruefung.Befund.UEBERSPRUNGEN);
        assertThat(geloescht.werteVerwerfen()).isFalse();

        ZeilenPruefung.Befund ohnePflichtfeld = pruefen(List.of("", "false", ""));

        assertThat(ohnePflichtfeld.ergebnis()).isEqualTo(ZeilenPruefung.Ergebnis.FEHLER);
        assertThat(ohnePflichtfeld.meldung()).isEqualTo("Name fehlt");
        assertThat(ohnePflichtfeld.werteVerwerfen()).isFalse();
    }

    private static ZeilenPruefung.Befund pruefen(List<String> werte) {
        return ZeilenPruefung.pruefen(ImportArt.KONTAKT, ZUORDNUNG, werte, SPALTEN, FELD_GRENZE);
    }
}
