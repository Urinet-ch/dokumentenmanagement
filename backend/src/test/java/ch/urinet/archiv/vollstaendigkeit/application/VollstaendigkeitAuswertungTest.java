package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VollstaendigkeitAuswertungTest {

    private static final VollstaendigkeitBestand.Stand ERFUELLT =
            new VollstaendigkeitBestand.Stand(0, 0, true, 0);
    private static final VollstaendigkeitAuswertung.Begruendung GRUND =
            new VollstaendigkeitAuswertung.Begruendung("Nicht angefallen", "testbenutzer", Instant.EPOCH);

    @Test
    void begruendungenGeltenNurFuerDiePassendeRegelArtGruppeUndLuecke() {
        var bericht = bericht(2, null, null,
                List.of(reihe(1, "2026-01"), reihe(1, "2026-01")), List.of("gruppe-a", "gruppe-b"));
        var schluessel = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe-a", "2026-01");

        var teilweise = VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT, Map.of(schluessel, GRUND));

        assertThat(teilweise.vollstaendig()).isFalse();
        assertThat(teilweise.luecken()).hasSize(2);
        assertThat(teilweise.luecken().getFirst().begruendung()).isEqualTo(GRUND);
        assertThat(teilweise.luecken().getLast().begruendung()).isNull();

        var andereGruppe = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, andereGruppe, GRUND)).vollstaendig()).isTrue();
        var andereArt = new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ANDERE_ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, andereArt, GRUND)).vollstaendig()).isFalse();
        var anderesJahr = new VollstaendigkeitAuswertung.Schluessel("regel", 2025, "ART", "gruppe-b", "2026-01");
        assertThat(VollstaendigkeitAuswertung.auswerten(bericht, ERFUELLT,
                Map.of(schluessel, GRUND, anderesJahr, GRUND)).vollstaendig()).isFalse();
    }

    @Test
    void abgeschnitteneReihenOderLueckenSindNieVollstaendig() {
        var grund = Map.of(new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "ART", "gruppe", "2026-01"), GRUND);
        var zeilenAbgeschnitten = bericht(2, null, null, List.of(reihe(1, "2026-01")), List.of("gruppe"));
        var lueckenAbgeschnitten = bericht(1, null, null, List.of(reihe(2, "2026-01")), List.of("gruppe"));

        assertThat(VollstaendigkeitAuswertung.auswerten(zeilenAbgeschnitten, ERFUELLT, grund).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(lueckenAbgeschnitten, ERFUELLT, grund).vollstaendig()).isFalse();
    }

    @Test
    void unbekannterBestandOderNichtPruefbareRegelVerhindertVollstaendigkeit() {
        var leer = bericht(0, null, null, List.of(), List.of());
        var eingeschraenkt = new VollstaendigkeitBestand.Stand(0, 0, false, 0);
        var quelleOffen = new VollstaendigkeitBestand.Stand(1, 0, true, 0);

        assertThat(VollstaendigkeitAuswertung.auswerten(leer, ERFUELLT, Map.of()).vollstaendig()).isTrue();
        assertThat(VollstaendigkeitAuswertung.auswerten(leer, eingeschraenkt, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(leer, quelleOffen, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                bericht(0, "Nicht prüfbar", null, List.of(), List.of()), ERFUELLT, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                bericht(0, null, 1L, List.of(), List.of()), ERFUELLT, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(
                new Lueckenbericht.BerichtIntern(2026, List.of(), 0), ERFUELLT, Map.of()).vollstaendig()).isFalse();
    }

    private static Lueckenbericht.Reihe reihe(long anzahl, String fehlend) {
        return new Lueckenbericht.Reihe(null, null, null, 0, anzahl, List.of(fehlend));
    }

    private static Lueckenbericht.BerichtIntern bericht(long reihenGesamt, String hinweis, Long ohneZuordnung,
                                                        List<Lueckenbericht.Reihe> reihen, List<String> gruppen) {
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, "ART", "MONAT",
                hinweis, 0, ohneZuordnung, reihenGesamt, reihen);
        return new Lueckenbericht.BerichtIntern(2026,
                List.of(new Lueckenbericht.KategorieIntern(kategorie, "regel", gruppen)), 0);
    }
}
