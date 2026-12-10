package ch.urinet.archiv.konfiguration.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SteuerKonfigurationTest {

    @Test
    void steuerfunktionBenoetigtEineFreigegebeneAktiveKategorie() {
        var aktiv = kategorie("AUFWAND", SteuerAnwendungsbereich.FIRMA, SteuerKategorieStatus.AKTIV,
                SteuerVertraulichkeit.NORMAL, false);
        var gesperrt = kategorie("LOHN", SteuerAnwendungsbereich.FIRMA,
                SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3, SteuerVertraulichkeit.PERSONAL, true);

        assertThat(new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of(aktiv))
                .funktionVerfuegbar()).isTrue();
        assertThat(new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of(gesperrt))
                .funktionVerfuegbar()).isFalse();
        assertThat(new SteuerKonfiguration(SteuerMandantenart.FIRMA, false, List.of(aktiv))
                .funktionVerfuegbar()).isFalse();
    }

    @Test
    void prueftPrivateKategorienMindestschutzUndGesperrteKategorien() {
        var privatInFirma = kategorie("PRIVAT", SteuerAnwendungsbereich.PRIVAT,
                SteuerKategorieStatus.AKTIV, SteuerVertraulichkeit.NORMAL, false);
        var ohneVertraulichkeit = new SteuerkategorieEinstellung("OHNE_SCHUTZ", "Ohne Schutz", "",
                SteuerAnwendungsbereich.FIRMA, SteuerKategorieStatus.AKTIV, null, false, 20, List.of());
        var entsperrt = kategorie("LOHN", SteuerAnwendungsbereich.FIRMA,
                SteuerKategorieStatus.AKTIV, SteuerVertraulichkeit.PERSONAL, true);
        var unnoetigGesperrt = kategorie("GESPERRT", SteuerAnwendungsbereich.FIRMA,
                SteuerKategorieStatus.GESPERRT_SCHUTZ_33_3, SteuerVertraulichkeit.NORMAL, false);

        assertThat(pruefen(privatInFirma)).extracting(Konfiguration.Befund::code)
                .contains("PRIVATE_KATEGORIE_UNZULAESSIG");
        assertThat(pruefen(ohneVertraulichkeit)).extracting(Konfiguration.Befund::pfad)
                .contains("steuer.kategorien.OHNE_SCHUTZ.mindestVertraulichkeit");
        assertThat(pruefen(entsperrt)).extracting(Konfiguration.Befund::code)
                .contains("STEUERKATEGORIE_GESPERRT");
        assertThat(pruefen(unnoetigGesperrt)).extracting(Konfiguration.Befund::code)
                .contains("WERT_UNGUELTIG");
    }

    @Test
    void abweichendeSteuerkategorienWerdenInDerKonfigurationshistorieErfasst() {
        var kategorie = kategorie("AUFWAND", SteuerAnwendungsbereich.FIRMA, SteuerKategorieStatus.AKTIV,
                SteuerVertraulichkeit.NORMAL, false);
        var vorher = konfiguration(new SteuerKonfiguration(SteuerMandantenart.FIRMA, false, List.of(kategorie)));
        var nachher = konfiguration(new SteuerKonfiguration(SteuerMandantenart.FIRMA, true,
                List.of(new SteuerkategorieEinstellung("AUFWAND", "Betriebsaufwand", "", SteuerAnwendungsbereich.FIRMA,
                        SteuerKategorieStatus.AKTIV, SteuerVertraulichkeit.INTERN, false, 10, List.of()))));

        assertThat(vorher.aenderungen(nachher)).extracting(Konfiguration.Aenderung::pfad)
                .contains("steuer.funktionAktiv", "steuer.kategorien");
    }

    private static List<Konfiguration.Befund> pruefen(SteuerkategorieEinstellung kategorie) {
        return konfiguration(new SteuerKonfiguration(SteuerMandantenart.FIRMA, false, List.of(kategorie))).pruefen();
    }

    private static Konfiguration konfiguration(SteuerKonfiguration steuer) {
        return new Konfiguration(1, new Konfiguration.Einstellungen("12-31", null), List.of(), List.of(), List.of(),
                new Konfiguration.KiTexte("", "", false), List.of(), steuer);
    }

    private static SteuerkategorieEinstellung kategorie(String code, SteuerAnwendungsbereich bereich,
                                                          SteuerKategorieStatus status,
                                                          SteuerVertraulichkeit vertraulichkeit,
                                                          boolean schuetzenswert) {
        return new SteuerkategorieEinstellung(code, code, "", bereich, status, vertraulichkeit,
                schuetzenswert, 10, List.of());
    }
}
