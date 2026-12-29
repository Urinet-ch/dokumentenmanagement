package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("spec-01")
class ManifestWiederherstellenTest {

    @Test
    @Tag("req-15.5")
    void nachtraeglicheWissenszeilenFehlenAuchBeiAltenWurzelnNichtUnbemerkt() {
        Map<String, ProtokollHash> alteWurzeln = Map.of(
                ProtokollHash.ZUGRIFF_PROTOKOLL, ProtokollHash.aus(new byte[0]),
                ProtokollHash.DOKUMENT_VERSION, ProtokollHash.aus(new byte[0]));

        for (String tabelle : new String[]{ProtokollHash.WISSENS_LOG, ProtokollHash.WISSENSSEITE_VERSION}) {
            Map<String, ProtokollHash> aktuelleWurzeln = Map.of(
                    tabelle, new ProtokollHash(1, "a".repeat(64)));

            assertThatThrownBy(() -> ManifestWiederherstellen.tabellenAbgleichen(
                    LocalDate.of(2026, 12, 27), alteWurzeln, aktuelleWurzeln))
                    .isInstanceOf(ManifestWiederherstellen.Abgelehnt.class)
                    .hasMessageContaining(tabelle)
                    .hasMessageContaining("Soll 0, Ist 1");
        }
    }
}
