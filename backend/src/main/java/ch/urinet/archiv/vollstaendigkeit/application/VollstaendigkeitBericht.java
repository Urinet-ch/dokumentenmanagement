package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Führt den Lückenbericht mit dem aktuellen Bestand und aktiven Begründungen zusammen. */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class VollstaendigkeitBericht {

    public record Gesamt(VollstaendigkeitBerichtDaten bericht, Lueckenbericht.Bericht lueckenbericht) {
    }

    private final Lueckenbericht.Intern luecken;
    private final VollstaendigkeitBestand bestand;
    private final VollstaendigkeitBegruendungen begruendungen;
    private final VollstaendigkeitIdentitaetsschluessel identitaetsschluessel;
    private final VollstaendigkeitIdentitaetPort identitaet;

    public VollstaendigkeitBericht(Lueckenbericht.Intern luecken, VollstaendigkeitBestand bestand,
                                   VollstaendigkeitBegruendungen begruendungen,
                                   VollstaendigkeitIdentitaetsschluessel identitaetsschluessel,
                                   VollstaendigkeitIdentitaetPort identitaet) {
        this.luecken = luecken;
        this.bestand = bestand;
        this.begruendungen = begruendungen;
        this.identitaetsschluessel = identitaetsschluessel;
        this.identitaet = identitaet;
    }

    public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
        Lueckenbericht.BerichtIntern quelle = luecken.erstellenIntern(mandant, jahr, sicht);
        return auswerten(quelle, jahr, sicht, identitaetsschluessel.lesenOderErstellen());
    }

    /** Beide Sichten beruhen auf derselben Abfrage; die ältere Chat-Sicht enthält nur Gruppenkennungen. */
    public Gesamt mitLueckenbericht(MandantCode mandant, int jahr, Sichtregel sicht) {
        Lueckenbericht.BerichtIntern quelle = luecken.erstellenIntern(mandant, jahr, sicht);
        byte[] geheimnis = identitaetsschluessel.lesenOderErstellen();
        var kategorien = new ArrayList<Lueckenbericht.Kategorie>();
        for (var intern : quelle.kategorien()) {
            var kategorie = intern.kategorie();
            var reihen = new ArrayList<Lueckenbericht.Reihe>();
            for (int i = 0; i < kategorie.reihen().size(); i++) {
                var reihe = kategorie.reihen().get(i);
                String schluessel = intern.gruppenSchluessel().get(i);
                String gruppe = schluessel.isEmpty() ? null : identitaet.gruppe(geheimnis,
                        intern.regelCode(), kategorie.art(), schluessel)
                        .toString();
                reihen.add(new Lueckenbericht.Reihe(gruppe, reihe.ab(), reihe.hoechste(), reihe.vorhanden(),
                        reihe.anzahlFehlend(), reihe.fehlend()));
            }
            kategorien.add(new Lueckenbericht.Kategorie(kategorie.regel(), kategorie.art(), kategorie.je(),
                    kategorie.hinweis(), kategorie.belege(), kategorie.ohneZuordnung(), kategorie.reihenGesamt(), reihen));
        }
        return new Gesamt(auswerten(quelle, jahr, sicht, geheimnis),
                new Lueckenbericht.Bericht(jahr, kategorien, quelle.belege()));
    }

    private VollstaendigkeitBerichtDaten auswerten(Lueckenbericht.BerichtIntern quelle, int jahr, Sichtregel sicht,
                                                   byte[] geheimnis) {
        VollstaendigkeitBestand.Stand stand = bestand.lesen(sicht);
        Map<VollstaendigkeitBegruendungen.Schluessel, VollstaendigkeitBegruendungen.Eintrag> aktiv =
                begruendungen.aktive(jahr).stream().collect(Collectors.toMap(
                        VollstaendigkeitBegruendungen.Eintrag::schluessel, Function.identity()));
        Map<VollstaendigkeitAuswertung.Schluessel, VollstaendigkeitAuswertung.Begruendung> zugeordnet =
                new HashMap<>();
        for (var luecke : VollstaendigkeitAuswertung.auswerten(quelle, stand, Map.of()).luecken()) {
            var eintrag = aktiv.get(lueckenSchluessel(geheimnis, luecke.schluessel()));
            if (eintrag != null) {
                zugeordnet.put(luecke.schluessel(), new VollstaendigkeitAuswertung.Begruendung(
                        eintrag.text(), eintrag.benutzer(), eintrag.zeit()));
            }
        }
        return VollstaendigkeitAuswertung.bericht(quelle, stand, zugeordnet,
                gruppe -> identitaet.gruppe(geheimnis, gruppe.regel(), gruppe.art(), gruppe.schluessel()),
                schluessel -> lueckenSchluessel(geheimnis, schluessel).luecke());
    }

    private VollstaendigkeitBegruendungen.Schluessel lueckenSchluessel(
            byte[] geheimnis, VollstaendigkeitAuswertung.Schluessel schluessel) {
        return identitaet.luecke(geheimnis, schluessel.regel(), schluessel.geschaeftsjahr(),
                schluessel.art(), schluessel.gruppe(), schluessel.fehlend());
    }
}
