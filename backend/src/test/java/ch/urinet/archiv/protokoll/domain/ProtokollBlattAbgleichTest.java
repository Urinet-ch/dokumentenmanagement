package ch.urinet.archiv.protokoll.domain;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
class ProtokollBlattAbgleichTest {

    private static final String TABELLE = ProtokollHash.ZUGRIFF_PROTOKOLL;
    private static final String BLATT = "a".repeat(64);
    private static final String GEAENDERT = "b".repeat(64);

    @Test
    @Tag("req-15.5")
    void unveraenderterBestandErgibtKeineAbweichung() {
        assertThat(abgleichen(Map.of(1L, BLATT), Map.of(1L, BLATT), Set.of()))
                .isEmpty();
    }

    @Test
    @Tag("req-15.5")
    void geaenderteProtokollzeileErgibtAbweichung() {
        assertThat(abgleichen(Map.of(1L, BLATT), Map.of(1L, GEAENDERT), Set.of()))
                .extracting(ProtokollBlattAbgleich.Abweichung::art)
                .contains(ProtokollBlattAbgleich.Art.BLATT_ABWEICHEND,
                        ProtokollBlattAbgleich.Art.WURZEL_ABWEICHEND);
    }

    @Test
    @Tag("req-10.3")
    @Tag("req-15.5")
    void geloeschteProtokollzeileOhneVermerkErgibtAbweichung() {
        assertThat(abgleichen(Map.of(1L, BLATT), Map.of(), Set.of()))
                .extracting(ProtokollBlattAbgleich.Abweichung::art)
                .contains(ProtokollBlattAbgleich.Art.BLATT_FEHLT,
                        ProtokollBlattAbgleich.Art.WURZEL_ABWEICHEND);
    }

    @Test
    @Tag("req-10.3")
    @Tag("req-15.5")
    void geloeschteProtokollzeileMitVermerkBleibtImNachweis() {
        assertThat(abgleichen(Map.of(1L, BLATT), Map.of(),
                Set.of(new ProtokollBlattAbgleich.Zeile(TABELLE, 1)))).isEmpty();
    }

    @Test
    @Tag("req-15.5")
    void fehlendeWissenswurzelnImAltmanifestWerdenAlsLeereFensterGeprueft() {
        Map<String, ProtokollHash> wurzeln = Map.of(TABELLE, ProtokollHash.aus(new byte[0]),
                ProtokollHash.DOKUMENT_VERSION, ProtokollHash.aus(new byte[0]));
        Map<String, Map<Long, String>> neu = Map.of(
                ProtokollHash.WISSENS_LOG, Map.of(7L, BLATT),
                ProtokollHash.WISSENSSEITE_VERSION, Map.of(8L, GEAENDERT));

        assertThat(ProtokollBlattAbgleich.pruefen(wurzeln, Map.of(), neu, Set.of()))
                .extracting(ProtokollBlattAbgleich.Abweichung::tabelle)
                .contains(ProtokollHash.WISSENS_LOG, ProtokollHash.WISSENSSEITE_VERSION);
    }

    private static List<ProtokollBlattAbgleich.Abweichung> abgleichen(Map<Long, String> festgehalten,
                                                                      Map<Long, String> aktuell,
                                                                      Set<ProtokollBlattAbgleich.Zeile> vermerkt) {
        byte[] blatt = HexFormat.of().parseHex(BLATT);
        Map<String, ProtokollHash> wurzeln = Map.of(TABELLE, ProtokollHash.aus(blatt),
                ProtokollHash.DOKUMENT_VERSION, ProtokollHash.aus(new byte[0]));
        return ProtokollBlattAbgleich.pruefen(wurzeln, Map.of(TABELLE, festgehalten),
                Map.of(TABELLE, aktuell), vermerkt);
    }
}
