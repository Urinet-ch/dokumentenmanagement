package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterPlatzhalter;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerExportTest {
    @Test
    void sichtfilterVerhindertJedeAbfrageFuerAndereRollen() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerExport export = new SteuerExport(new SteuerSichtfilterPlatzhalter(), kategorien(true), (jahr, kat) -> {
            abgefragt.set(true);
            return List.of();
        });
        assertThatThrownBy(() -> export.laden(2026, null, Set.of("treuhaender")))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThat(abgefragt).isFalse();
        export.laden(2026, "A", Set.of("inhaber"));
        assertThat(abgefragt).isTrue();
    }

    @Test
    void ausgeschalteteSteuerfunktionBleibtAuchFuerInhaberGesperrt() {
        SteuerExport export = new SteuerExport(new SteuerSichtfilterPlatzhalter(), kategorien(false),
                (jahr, kat) -> { throw new AssertionError("Abfrage darf nicht laufen"); });
        assertThatThrownBy(() -> export.laden(2026, null, Set.of("inhaber")))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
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
        };
    }
}
