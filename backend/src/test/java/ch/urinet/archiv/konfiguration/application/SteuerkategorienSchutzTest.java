package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerAnwendungsbereich;
import ch.urinet.archiv.konfiguration.domain.SteuerKategorieStatus;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.konfiguration.domain.SteuerVertraulichkeit;
import ch.urinet.archiv.konfiguration.domain.SteuerkategorieEinstellung;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerkategorienSchutzTest {

    @Test
    @Tag("req-1.3")
    void entfernteKategorieMitMarkierungenBleibtAlsInaktivErhalten() {
        SteuerkategorieEinstellung kategorie = kategorie("MIT_MARKIERUNG", false,
                SteuerKategorieStatus.AKTIV);

        SteuerkategorienSchutz.Erhalten erhalten = SteuerkategorienSchutz.entfernteMitMarkierungenErhalten(
                List.of(kategorie), List.of(), Map.of(kategorie.code(), kategorie), Set.of(kategorie.code()));

        assertThat(erhalten.nichtNachvollziehbar()).isEmpty();
        assertThat(erhalten.kategorien()).singleElement()
                .satisfies(gespeichert -> {
                    assertThat(gespeichert.code()).isEqualTo(kategorie.code());
                    assertThat(gespeichert.status()).isEqualTo(SteuerKategorieStatus.INAKTIV);
                });
    }

    @Test
    @Tag("req-1.3")
    void historischGeschuetzterCodeKannNichtUngeschuetztNeuAngelegtWerden() {
        SteuerkategorieEinstellung geschuetzt = kategorie("GESCHUETZT", true,
                SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3);
        var historischeVersion = new KonfigurationVersionsRepository.SteuerkategorieHistorie(1, geschuetzt);
        Set<String> geschuetzteCodes = SteuerkategorienSchutz.historischGeschuetzteCodes(
                List.of(historischeVersion), SteuerKonfiguration.LEER);
        SteuerkategorieEinstellung ungeschuetzt = kategorie("GESCHUETZT", false, SteuerKategorieStatus.AKTIV);
        List<Konfiguration.Befund> befunde = new ArrayList<>();

        SteuerkategorienSchutz.schutzPruefen(befunde, geschuetzteCodes,
                new SteuerKonfiguration(SteuerMandantenart.FIRMA, false, List.of(ungeschuetzt)));

        assertThat(befunde).extracting(Konfiguration.Befund::code).containsExactly("SCHUTZBEDARF_UNZULAESSIG");
    }

    @Test
    @Tag("req-1.3")
    void aktuelleHistorischeKategorieDientDerWiederherstellungUndSchutzBleibtHistorisch() {
        SteuerkategorieEinstellung geschuetzt = kategorie("HISTORISCH_GESCHUETZT", true,
                SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3);
        SteuerkategorieEinstellung ungeschuetzt = kategorie("HISTORISCH_GESCHUETZT", false,
                SteuerKategorieStatus.INAKTIV);
        var historie = List.of(
                new KonfigurationVersionsRepository.SteuerkategorieHistorie(1, geschuetzt),
                new KonfigurationVersionsRepository.SteuerkategorieHistorie(2, ungeschuetzt));

        assertThat(SteuerkategorienSchutz.historischeKategorien(historie, SteuerKonfiguration.LEER))
                .containsEntry("HISTORISCH_GESCHUETZT", ungeschuetzt);
        assertThat(SteuerkategorienSchutz.historischGeschuetzteCodes(historie, SteuerKonfiguration.LEER))
                .contains("HISTORISCH_GESCHUETZT");
    }

    private static SteuerkategorieEinstellung kategorie(String code, boolean geschuetzt,
                                                         SteuerKategorieStatus status) {
        return new SteuerkategorieEinstellung(code, "Synthetische Kategorie", null,
                SteuerAnwendungsbereich.FIRMA, status,
                geschuetzt ? SteuerVertraulichkeit.PERSONAL : SteuerVertraulichkeit.NORMAL,
                geschuetzt, 1, List.of());
    }
}
