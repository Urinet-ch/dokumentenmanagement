package ch.urinet.archiv.konfiguration.adapter.out.configuration;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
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

class SteuerSichtkategorienKonfigurationTest {
    @Test
    void liestMindeststufeAuchFuerHistorischeKategorienUndVerweigertGesperrte() {
        var steuer = new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of(
                kategorie("AKTIV", SteuerKategorieStatus.AKTIV, SteuerVertraulichkeit.PERSONAL),
                kategorie("ALT", SteuerKategorieStatus.INAKTIV, SteuerVertraulichkeit.INTERN),
                kategorie("GESPERRT", SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3, SteuerVertraulichkeit.PERSONAL)));
        var konfiguration = new Konfiguration(1, null, List.of(), List.of(), List.of(), null, List.of(), steuer);
        var adapter = new SteuerSichtkategorienKonfiguration(() -> konfiguration);

        assertThat(adapter.finden("AKTIV")).get().extracting(k -> k.mindestVertraulichkeit())
                .isEqualTo(Vertraulichkeit.PERSONAL);
        assertThat(adapter.finden("ALT")).get().extracting(k -> k.mindestVertraulichkeit())
                .isEqualTo(Vertraulichkeit.INTERN);
        assertThat(adapter.finden("GESPERRT")).isEmpty();
        assertThat(adapter.finden("UNBEKANNT")).isEmpty();
    }

    private static SteuerkategorieEinstellung kategorie(String code, SteuerKategorieStatus status,
                                                        SteuerVertraulichkeit stufe) {
        return new SteuerkategorieEinstellung(code, code, null, SteuerAnwendungsbereich.FIRMA, status, stufe,
                status == SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3, 0, List.of());
    }
}
