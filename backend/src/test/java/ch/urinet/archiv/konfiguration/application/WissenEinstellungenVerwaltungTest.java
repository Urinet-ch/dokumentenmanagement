package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.KonfigurationQuelle;
import ch.urinet.archiv.konfiguration.domain.KonfigurationsVersion;
import ch.urinet.archiv.wissen.application.WissenEinstellungen;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

class WissenEinstellungenVerwaltungTest {

    private static final String STANDARD = "0 0 4 ? * SUN";

    @Test
    void lesenErgaenztUnvollstaendigenZeitplanMitKonfiguriertemStandard() {
        Konfiguration konfiguration = konfiguration(3,
                new Konfiguration.WissenEinstellungen(100, 200, 300,
                        new Konfiguration.LintZeitplan(DayOfWeek.MONDAY, null)));
        WissenEinstellungenVerwaltung verwaltung = verwaltung(konfiguration).verwaltung();

        assertThat(verwaltung.lesen()).isEqualTo(new WissenEinstellungenVerwaltung.Stand(3,
                new WissenEinstellungen.Werte(100, 200, "0 0 4 ? * MON", 300)));
    }

    @Test
    void aendernParstDenZeitplanUndErhaeltAndereKonfigurationseinstellungen() {
        Konfiguration vorher = konfiguration(7,
                new Konfiguration.WissenEinstellungen(100, 200, 300,
                        new Konfiguration.LintZeitplan(DayOfWeek.SUNDAY, 4)));
        TestObjekt test = verwaltung(vorher);

        test.verwaltung().aendern(7, () -> new WissenEinstellungenVerwaltung.Eingabe(
                new WissenEinstellungen.Werte(500, 600, "0 0 2 ? * MON", 700), List.of()), null,
                "synthetischer-akteur");

        Konfiguration.WissenEinstellungen erwartet = new Konfiguration.WissenEinstellungen(500, 600, 700,
                new Konfiguration.LintZeitplan(DayOfWeek.MONDAY, 2));
        assertThat(test.einstellungen().eingabe.ziel()).isEqualTo(vorher.einstellungen().mitWissen(erwartet));
        assertThat(test.einstellungen().eingabe.befunde()).isEmpty();
    }

    @Test
    void ungueltigerZeitplanWirdAlsBefundAnDieEinstellungspruefungWeitergegeben() {
        TestObjekt test = verwaltung(konfiguration(7,
                new Konfiguration.WissenEinstellungen(100, 200, 300, null)));

        test.verwaltung().aendern(7, () -> new WissenEinstellungenVerwaltung.Eingabe(
                new WissenEinstellungen.Werte(500, 600, "0 15 2 ? * MON", 700), List.of()), null,
                "synthetischer-akteur");

        assertThat(test.einstellungen().eingabe.befunde()).singleElement()
                .extracting(KonfigurationUngueltig.Befund::pfad, KonfigurationUngueltig.Befund::code)
                .containsExactly("einstellungen.wissen.lintZeitplan", "WERT_UNGUELTIG");
    }

    private static TestObjekt verwaltung(Konfiguration aktuelle) {
        KonfigurationVerwaltung konfiguration = new KonfigurationVerwaltung(null, null, null, null, null, null, null,
                null, null, null, null) {
            @Override
            public Konfiguration aktuell() {
                return aktuelle;
            }

            @Override
            public KonfigurationsVersion version(int nummer) {
                return new KonfigurationsVersion(nummer, Instant.parse("2026-01-01T00:00:00Z"),
                        "synthetischer-akteur", null, KonfigurationQuelle.APP, aktuelle, "a".repeat(64));
            }
        };
        EinstellungenProbe einstellungen = new EinstellungenProbe(aktuelle);
        return new TestObjekt(new WissenEinstellungenVerwaltung(konfiguration, einstellungen, STANDARD),
                einstellungen);
    }

    private static Konfiguration konfiguration(int version, Konfiguration.WissenEinstellungen wissen) {
        Konfiguration.Einstellungen einstellungen = new Konfiguration.Einstellungen("12-31", null, null, null, null,
                wissen);
        return new Konfiguration(version, einstellungen, List.of());
    }

    private record TestObjekt(WissenEinstellungenVerwaltung verwaltung, EinstellungenProbe einstellungen) {
    }

    private static final class EinstellungenProbe extends EinstellungenVerwaltung {
        private final Konfiguration aktuelle;
        private EinstellungenVerwaltung.Eingabe eingabe;

        private EinstellungenProbe(Konfiguration aktuelle) {
            super(null, null, null, null);
            this.aktuelle = aktuelle;
        }

        @Override
        public Ergebnis aendern(int erwarteteVersion, Function<Konfiguration.Einstellungen, Eingabe> eingabe,
                                BestaetigteEinstellungen bestaetigt, String akteur) {
            this.eingabe = eingabe.apply(aktuelle.einstellungen());
            return new Ergebnis(erwarteteVersion + 1, true, List.of());
        }
    }
}
