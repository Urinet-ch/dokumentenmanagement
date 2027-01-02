package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.BestaetigungNoetig;
import ch.urinet.archiv.gemeinsam.domain.BestaetigungNoetig.Auswirkung;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EinstellungsAenderungsPruefungTest {
    private static final String SCHLUESSEL = "chat.aufbewahrungMonate";
    private static final List<Auswirkung> AUSWIRKUNGEN =
            List.of(new Auswirkung(SCHLUESSEL, "Testauswirkung", 1L));

    private int stepUps;

    private final EinstellungsAenderungsPruefung pruefung = new EinstellungsAenderungsPruefung(null,
            new EinstellungsAuswirkungBerechnen(null), () -> stepUps++, null, null);

    @Test
    void fehlendeAppBestaetigungBrichtVorStepUpAb() {
        assertThatThrownBy(() -> pruefung.bestaetigt(AUSWIRKUNGEN, Set.of(),
                EinstellungsAenderungsPruefung.Ursprung.APP))
                .isInstanceOf(BestaetigungNoetig.class);

        assertThat(stepUps).isZero();
    }

    @Test
    void bestaetigteAppAenderungFuehrtStepUpAus() {
        pruefung.bestaetigt(AUSWIRKUNGEN, Set.of(SCHLUESSEL), EinstellungsAenderungsPruefung.Ursprung.APP);

        assertThat(stepUps).isEqualTo(1);
    }

    @Test
    void fehlendeBetreiberbestaetigungWirdAbgelehnt() {
        assertThatThrownBy(() -> pruefung.bestaetigt(AUSWIRKUNGEN, Set.of(),
                EinstellungsAenderungsPruefung.Ursprung.BETREIBERKOMMANDO))
                .isInstanceOf(BestaetigungNoetig.class);

        assertThat(stepUps).isZero();
    }

    @Test
    void bestaetigtesBetreiberkommandoFuehrtKeinStepUpAus() {
        pruefung.bestaetigt(AUSWIRKUNGEN, Set.of(SCHLUESSEL),
                EinstellungsAenderungsPruefung.Ursprung.BETREIBERKOMMANDO);

        assertThat(stepUps).isZero();
    }

    @Test
    void leereAuswirkungenBrauchenBeiKeinemUrsprungBestaetigungOderStepUp() {
        for (var ursprung : EinstellungsAenderungsPruefung.Ursprung.values()) {
            pruefung.bestaetigt(List.of(), Set.of(), ursprung);
        }

        assertThat(stepUps).isZero();
    }
}
