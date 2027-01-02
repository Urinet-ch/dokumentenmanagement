package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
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

class SteuerUebersichtTest {
    @Test
    void verweigertOhneVollstaendigeSichtVorDerSummenabfrage() {
        AtomicBoolean abgefragt = new AtomicBoolean();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> {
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
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(false),
                new SteuerAbfrageStub(jahr -> {
            abgefragt.set(true);
            return List.of();
        }), null);
        assertThatThrownBy(() -> service.seite(2026, 0)).isInstanceOf(FachFehler.class);
        assertThat(abgefragt).isFalse();
    }

    @Test
    void ungueltigeSeitenWerdenVorDerAbfrageAbgelehnt() {
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> { throw new AssertionError("Abfrage darf nicht laufen"); }), null);
        int letzteSeite = (Integer.MAX_VALUE - SteuerUebersicht.SEITENGROESSE)
                / SteuerUebersicht.SEITENGROESSE;
        for (int seite : List.of(-1, letzteSeite + 1, Integer.MAX_VALUE)) {
            assertThatThrownBy(() -> service.seite(2026, seite))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    @Test
    void letzteGueltigeSeiteUebergibtUeberlaufsicherenOffsetUndLimit() {
        int letzteSeite = (Integer.MAX_VALUE - SteuerUebersicht.SEITENGROESSE)
                / SteuerUebersicht.SEITENGROESSE;
        AtomicReference<List<Integer>> angefragteParameter = new AtomicReference<>();
        SteuerUebersichtAbfrage abfrage = new SteuerUebersichtAbfrage() {
            @Override
            public List<SteuerUebersichtAbfrage.Zeile> laden(int jahr, String kategorie, int offset, int limit) {
                throw new AssertionError("Exportabfrage darf nicht laufen");
            }

            @Override
            public List<SteuerUebersichtAbfrage.Zeile> auswahl(int jahr, List<UUID> markierungen) {
                throw new AssertionError("Auswahlabfrage darf nicht laufen");
            }

            @Override
            public SteuerUebersichtAbfrage.Seite seite(int jahr, int offset, int limit) {
                angefragteParameter.set(List.of(jahr, offset, limit));
                return new SteuerUebersichtAbfrage.Seite(List.of(), List.of());
            }
        };
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true), abfrage, null);

        var ergebnis = service.seite(2026, letzteSeite);

        assertThat(ergebnis.seite()).isEqualTo(letzteSeite);
        assertThat(angefragteParameter).hasValue(List.of(2026, letzteSeite * SteuerUebersicht.SEITENGROESSE,
                SteuerUebersicht.SEITENGROESSE + 1));
    }

    @Test
    void jahresgrenzenSindInklusivUndUngueltigeJahreErreichenKeinePorts() {
        List<Integer> abgefragteJahre = new java.util.ArrayList<>();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> {
            if (jahr < 1 || jahr > 9999) {
                throw new AssertionError("Sichtfilter darf fuer ein ungueltiges Jahr nicht laufen");
            }
        }, kategorien(true), new SteuerAbfrageStub(jahr -> {
            if (jahr < 1 || jahr > 9999) {
                throw new AssertionError("Abfrage darf fuer ein ungueltiges Jahr nicht laufen");
            }
            abgefragteJahre.add(jahr);
            return List.of();
        }), null);

        for (int jahr : List.of(0, 10_000)) {
            assertThatThrownBy(() -> service.seite(jahr, 0))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
            assertThatThrownBy(() -> service.exportieren(jahr, null))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }

        service.seite(1, 0);
        service.exportieren(9999, null);

        assertThat(abgefragteJahre).containsExactly(1, 9999);
    }

    @Test
    void ersteSeiteEnthaeltHundertZeilenUndErkenntWeitereErgebnisse() {
        List<SteuerUebersichtAbfrage.Zeile> daten = java.util.stream.IntStream.range(0, 101)
                .mapToObj(index -> zeile(UUID.randomUUID(), UUID.randomUUID(), 1))
                .toList();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> daten), null);

        var seite = service.seite(2026, 0);

        assertThat(seite.zeilen()).hasSize(SteuerUebersicht.SEITENGROESSE);
        assertThat(seite.weitere()).isTrue();
    }

    @Test
    void genauHundertZeilenMeldenKeineWeitereSeite() {
        List<SteuerUebersichtAbfrage.Zeile> daten = java.util.stream.IntStream.range(0, 100)
                .mapToObj(index -> zeile(UUID.randomUUID(), UUID.randomUUID(), 1))
                .toList();
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> daten), null);

        assertThat(service.seite(2026, 0).weitere()).isFalse();
    }

    @Test
    void exportGrenzeErlaubtGenauFuenftausendZeilenUndLehntDieNaechsteAb() {
        List<SteuerUebersichtAbfrage.Zeile> grenzmenge = java.util.stream.IntStream.range(0, 5_000)
                .mapToObj(index -> zeile(UUID.randomUUID(), UUID.randomUUID(), 1))
                .toList();
        SteuerUebersicht bisGrenze = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> grenzmenge), null);
        assertThat(bisGrenze.exportieren(2026, null)).hasSize(5_000);

        List<SteuerUebersichtAbfrage.Zeile> ueberGrenze = java.util.stream.IntStream.range(0, 5_001)
                .mapToObj(index -> zeile(UUID.randomUUID(), UUID.randomUUID(), 1))
                .toList();
        SteuerUebersicht darueber = new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> ueberGrenze), null);
        assertThatThrownBy(() -> darueber.exportieren(2026, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS));
    }

    @Test
    void mehrfachaenderungPrueftAuchDasAenderungsrechtFuerDasAusgangsjahr() {
        SteuerUebersicht service = new SteuerUebersicht((aktion, jahr) -> {
            if (aktion == SteuerAktion.A30 && jahr == 2026) {
                throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
            }
        }, kategorien(true), new SteuerAbfrageStub(jahr -> {
            throw new AssertionError("Abfrage darf nicht laufen");
        }), null);
        var auswahl = List.of(new SteuerUebersicht.Auswahl(UUID.randomUUID(), UUID.randomUUID(), 1));
        assertThatThrownBy(() -> service.gemeinsamAendern(2026, auswahl, null, "KATEGORIE", "Grund", "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
    }

    @Test
    void nichtSichtbareMehrfachauswahlIstNichtGefunden() {
        UUID dokument = UUID.randomUUID();
        UUID markierung = UUID.randomUUID();
        UUID fremdesDokument = UUID.randomUUID();
        UUID fremdeMarkierung = UUID.randomUUID();
        SteuerUebersicht service = abfrageMit(zeile(markierung, dokument, 2));

        assertThatThrownBy(() -> service.gemeinsamAendern(2026,
                List.of(new SteuerUebersicht.Auswahl(fremdesDokument, fremdeMarkierung, 2)),
                2027, null, "Korrektur", "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
    }

    @Test
    void sichtbareMehrfachauswahlMitVeraltetemStandBleibtVersionskonflikt() {
        UUID dokument = UUID.randomUUID();
        UUID markierung = UUID.randomUUID();
        SteuerUebersicht service = abfrageMit(zeile(markierung, dokument, 2));

        assertThatThrownBy(() -> service.gemeinsamAendern(2026,
                List.of(new SteuerUebersicht.Auswahl(dokument, markierung, 1)),
                2027, null, "Korrektur", "inhaber"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_KONFLIKT));
    }

    private static SteuerUebersicht abfrageMit(SteuerUebersichtAbfrage.Zeile zeile) {
        return new SteuerUebersicht((aktion, jahr) -> { }, kategorien(true),
                new SteuerAbfrageStub(jahr -> List.of(zeile)), null);
    }

    private static SteuerUebersichtAbfrage.Zeile zeile(UUID markierung, UUID dokument, int version) {
        BigDecimal betrag = new BigDecimal("12.34");
        return new SteuerUebersichtAbfrage.Zeile(markierung, dokument, version, LocalDate.of(2026, 12, 31),
                "Partner", "FIRMA_A", "Firma A", betrag, "CHF", betrag, betrag, true, "Korrektur");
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
}
