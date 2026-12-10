package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import io.cucumber.java.de.Dann;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class VollstaendigkeitBewertungSchritte {

    @Dann("gilt eine begründete Lücke bei erfüllten übrigen Prüfungen als vollständig")
    public void begruendungSchliesstLuecke() {
        var reihe = new Lueckenbericht.Reihe(null, null, null, 0, 1, List.of("2003-02"));
        var kategorie = new Lueckenbericht.Kategorie(Lueckenbericht.Regel.ERWARTET, "ART", "MONAT",
                null, 0, null, 1, List.of(reihe));
        var quelle = new Lueckenbericht.BerichtIntern(2003,
                List.of(new Lueckenbericht.KategorieIntern(kategorie, "regel", List.of("gruppe"))), 0);
        var stand = new VollstaendigkeitBestand.Stand(0, 0, true, 0);
        var schluessel = new VollstaendigkeitAuswertung.Schluessel("regel", 2003, "ART", "gruppe", "2003-02");
        var grund = new VollstaendigkeitAuswertung.Begruendung("Synthetischer Grund", "test", Instant.EPOCH);

        assertThat(VollstaendigkeitAuswertung.auswerten(quelle, stand, Map.of()).vollstaendig()).isFalse();
        assertThat(VollstaendigkeitAuswertung.auswerten(quelle, stand, Map.of(schluessel, grund)).vollstaendig())
                .isTrue();
    }
}
