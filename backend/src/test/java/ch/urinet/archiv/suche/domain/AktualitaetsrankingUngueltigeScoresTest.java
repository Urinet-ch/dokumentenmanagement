package ch.urinet.archiv.suche.domain;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AktualitaetsrankingUngueltigeScoresTest {

    private static final Clock UHR = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    private static final UUID ERSTER = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final UUID ZWEITER = UUID.fromString("00000000-0000-0000-0000-000000000012");
    private static final UUID DRITTER = UUID.fromString("00000000-0000-0000-0000-000000000013");
    private static final List<UUID> ZWEI_TREFFER = List.of(ERSTER, ZWEITER);
    private static final Aktualitaetsregel AKTIV = new Aktualitaetsregel(true, 0.05, 365);

    @Test
    void unterschiedlicheListenlaengenWerdenAbgelehnt() {
        assertAll(
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        ZWEI_TREFFER, List.of(0.7), Map.of(), AKTIV, UHR)),
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        List.of(ERSTER), List.of(0.7, 0.8), Map.of(), AKTIV, UHR)));
    }

    @Test
    void nichtEndlicheUndNullScoresWerdenBeiMehrerenTreffernAbgelehnt() {
        assertAll(
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        ZWEI_TREFFER, Arrays.asList(0.5, null), Map.of(), AKTIV, UHR)),
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        ZWEI_TREFFER, List.of(Double.NaN, 0.5), Map.of(), AKTIV, UHR)),
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        ZWEI_TREFFER, List.of(Double.POSITIVE_INFINITY, 0.5), Map.of(), AKTIV, UHR)),
                () -> assertThatIllegalArgumentException().isThrownBy(() -> Aktualitaetsranking.ordnen(
                        ZWEI_TREFFER, List.of(Double.NEGATIVE_INFINITY, 0.5), Map.of(), AKTIV, UHR)));
    }

    @Test
    void endlicheScoresLassenJedeTrefferIdGenauEinmalImErgebnis() {
        List<UUID> geordnet = Aktualitaetsranking.ordnen(
                List.of(ERSTER, ZWEITER, DRITTER), List.of(0.2, 0.8, 0.5), Map.of(), AKTIV, UHR);

        assertThat(geordnet)
                .hasSize(3)
                .containsExactlyInAnyOrder(ERSTER, ZWEITER, DRITTER)
                .doesNotHaveDuplicates();
    }

    @Test
    void deaktivierteRegelGibtTrefferAuchMitUngueltigenScoresUnveraendertZurueck() {
        List<UUID> geordnet = Aktualitaetsranking.ordnen(
                ZWEI_TREFFER, List.of(Double.NaN, Double.POSITIVE_INFINITY), Map.of(),
                Aktualitaetsregel.AUS, UHR);

        assertThat(geordnet).containsExactlyElementsOf(ZWEI_TREFFER);
    }

    @Test
    void einzelnerTrefferWirdAuchMitNullScoreUnveraendertZurueckgegeben() {
        List<UUID> geordnet = Aktualitaetsranking.ordnen(
                List.of(ERSTER), Arrays.asList((Double) null), Map.of(), AKTIV, UHR);

        assertThat(geordnet).containsExactly(ERSTER);
    }
}
