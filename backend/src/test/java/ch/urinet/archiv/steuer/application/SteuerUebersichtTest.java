package ch.urinet.archiv.steuer.application;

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
        SteuerUebersicht service = new SteuerUebersicht(jahr -> {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }, kategorien(true), new SteuerAbfrageStub(jahr -> {
            abgefragt.set(true);
            return List.of();
        }), null);
        assertThatThrownBy(() -> service.seite(2026, 0)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
    }

    @Test
    void deaktivierteFunktionGibtKeineSummenFrei() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerUebersicht service = new SteuerUebersicht(jahr -> { }, kategorien(false), new SteuerAbfrageStub(jahr -> {
            abgefragt.set(true);
            return List.of();
        }), null);
        assertThatThrownBy(() -> service.seite(2026, 0)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
    }

    @Test
    void ungueltigeSeitenWerdenVorDerAbfrageAbgelehnt() {
        SteuerUebersicht service = new SteuerUebersicht(jahr -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> { throw new AssertionError("Abfrage darf nicht laufen"); }), null);
        for (int seite : List.of(-1, Integer.MAX_VALUE)) {
            assertThatThrownBy(() -> service.seite(2026, seite))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    private static SteuerkategorienAbfrage kategorien(boolean aktiv) {
        return new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return aktiv;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of();
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.empty();
            }
        };
    }
}
