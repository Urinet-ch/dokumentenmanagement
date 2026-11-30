package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.ki.application.chat.Lueckenbericht;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Führt den Lückenbericht mit dem aktuellen Bestand und aktiven Begründungen zusammen. */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class VollstaendigkeitBericht {

    private final Lueckenbericht.Intern luecken;
    private final VollstaendigkeitBestand bestand;
    private final VollstaendigkeitBegruendungen begruendungen;

    public VollstaendigkeitBericht(Lueckenbericht.Intern luecken, VollstaendigkeitBestand bestand,
                                   VollstaendigkeitBegruendungen begruendungen) {
        this.luecken = luecken;
        this.bestand = bestand;
        this.begruendungen = begruendungen;
    }

    public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
        Lueckenbericht.BerichtIntern quelle = luecken.erstellenIntern(mandant, jahr, sicht);
        VollstaendigkeitBestand.Stand stand = bestand.lesen(sicht);
        Map<VollstaendigkeitBegruendungen.Schluessel, VollstaendigkeitBegruendungen.Eintrag> aktiv =
                begruendungen.aktive(jahr).stream().collect(Collectors.toMap(
                        VollstaendigkeitBegruendungen.Eintrag::schluessel, Function.identity()));
        Map<VollstaendigkeitAuswertung.Schluessel, VollstaendigkeitAuswertung.Begruendung> zugeordnet =
                new HashMap<>();
        for (var luecke : VollstaendigkeitAuswertung.auswerten(quelle, stand, Map.of()).luecken()) {
            var eintrag = aktiv.get(VollstaendigkeitIdentitaet.luecke(luecke.schluessel()));
            if (eintrag != null) {
                zugeordnet.put(luecke.schluessel(), new VollstaendigkeitAuswertung.Begruendung(
                        eintrag.text(), eintrag.benutzer(), eintrag.zeit()));
            }
        }
        return VollstaendigkeitAuswertung.bericht(quelle, stand, zugeordnet, VollstaendigkeitIdentitaet::gruppe);
    }
}
