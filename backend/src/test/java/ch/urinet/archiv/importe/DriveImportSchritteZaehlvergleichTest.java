package ch.urinet.archiv.importe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DriveImportSchritteZaehlvergleichTest {

    @Test
    void vergleichtImTrockenlaufDublettenUndUebersprungenEinzeln() {
        String bericht = """
                Schlussbericht (Trockenlauf: nichts übertragen)
                Gefunden: 4
                Würde übertragen: 1
                Schon vorhanden: 1
                Übersprungen: 2
                Abgelehnt: 0
                Kontrolle: 4 = 1 + 1 + 2 + 0 (geht auf)
                Serverzähler: gefunden 4, neu 1, Dublette nach Prüfsumme 1, übersprungen 2, Fehler 0
                """;
        assertThatCode(() -> DriveImportSchritte.quelllaufZaehlvergleichPruefen(bericht))
                .doesNotThrowAnyException();

        String vertauschteZaehlwerte = bericht.replace(
                "Dublette nach Prüfsumme 1, übersprungen 2",
                "Dublette nach Prüfsumme 0, übersprungen 3");
        assertThatThrownBy(() -> DriveImportSchritte.quelllaufZaehlvergleichPruefen(vertauschteZaehlwerte))
                .isInstanceOf(AssertionError.class);
    }
}
