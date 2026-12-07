package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage.Zeile;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerExportTest {
    @Test
    void sichtfilterVerhindertJedeAbfrageFuerAndereRollen() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerExport export = new SteuerExport(new SteuerUebersicht((aktion, jahr) -> {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }, kategorien(true), new SteuerAbfrageStub(jahr -> {
            abgefragt.set(true);
            return List.of();
        }), null));
        assertThatThrownBy(() -> export.laden(2026, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThat(abgefragt).isFalse();
        AtomicReference<SteuerAktion> gepruefteAktion = new AtomicReference<>();
        SteuerExport sichtbarerExport = new SteuerExport(new SteuerUebersicht((aktion, jahr) -> {
            gepruefteAktion.set(aktion);
        },
                kategorien(true), new SteuerAbfrageStub(jahr -> {
                    abgefragt.set(true);
                    return List.of(zeile("A"), zeile("B"));
                }), null));
        assertThat(sichtbarerExport.laden(2026, "A")).hasSize(1)
                .singleElement().satisfies(exportZeile -> {
                    assertThat(exportZeile.teilbetrag()).isTrue();
                    assertThat(exportZeile.begruendung()).isEqualTo("Teilposition");
                    assertThat(exportZeile.betrag()).isEqualByComparingTo("12.34");
                    assertThat(exportZeile.kategorieSumme()).isEqualByComparingTo("12.34");
                    assertThat(exportZeile.jahresSumme()).isEqualByComparingTo("12.34");
                });
        assertThat(abgefragt).isTrue();
        assertThat(gepruefteAktion).hasValue(SteuerAktion.A33);
    }

    @Test
    void ausgeschalteteSteuerfunktionBleibtAuchFuerInhaberGesperrt() {
        SteuerExport export = new SteuerExport(new SteuerUebersicht((aktion, jahr) -> { },
                kategorien(false), new SteuerAbfrageStub(jahr -> {
                    throw new AssertionError("Abfrage darf nicht laufen");
                }), null));
        assertThatThrownBy(() -> export.laden(2026, null))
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
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of();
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

    private static Zeile zeile(String kategorie) {
        return new Zeile(UUID.randomUUID(), UUID.randomUUID(), 1, LocalDate.of(2026, 1, 1), "Partner",
                kategorie, kategorie, new BigDecimal("12.34"), "CHF", new BigDecimal("12.34"),
                new BigDecimal("12.34"), true, "Teilposition");
    }
}
