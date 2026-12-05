package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerUebersichtTest {
    @Test
    void verweigertOhneVollstaendigeSichtVorDerSummenabfrage() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }, kategorien(true), jahr -> {
            abgefragt.set(true);
            return List.of();
        }, null);
        assertThatThrownBy(() -> service.laden(2026)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
    }

    @Test
    void deaktivierteFunktionGibtKeineSummenFrei() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(false), jahr -> {
            abgefragt.set(true);
            return List.of();
        }, null);
        assertThatThrownBy(() -> service.laden(2026)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
    }

    private static SteuerkategorienAbfrage kategorien(boolean aktiv) {
        return new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return aktiv;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
    }
}
