package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.domain.Vorschlag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class KiVorschlagSpeichernTest {

    @Test
    void markiertAusdruecklichAngefordertenOnlineVorschlagAlsHerkunft() {
        Vorschlag vorschlag = new Vorschlag("QUITTUNG", null, null, null, null, null, null, null, null, null,
                null, null, null, "INTERN", List.of(), Map.of(), false, null);

        Map<String, Object> werte = KiVorschlagSpeichern.werte(vorschlag, Optional.empty(), true);

        assertThat(werte.get("herkunft")).isEqualTo(Map.of("vorschlag", "ONLINE"));
    }
}
