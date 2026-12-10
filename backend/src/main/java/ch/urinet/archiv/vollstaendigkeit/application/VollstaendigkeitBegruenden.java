package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/** Bearbeitet Begründungen in der Transaktion des aufrufenden Endpunkts. */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class VollstaendigkeitBegruenden {

    private final VollstaendigkeitBericht bericht;
    private final VollstaendigkeitBegruendungen begruendungen;

    public VollstaendigkeitBegruenden(VollstaendigkeitBericht bericht, VollstaendigkeitBegruendungen begruendungen) {
        this.bericht = bericht;
        this.begruendungen = begruendungen;
    }

    public void anlegen(MandantCode mandant, Sichtregel sicht, String regel, int jahr, String schluessel, String text) {
        if (text == null || text.isBlank()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        boolean vorhanden = bericht.erstellen(mandant, jahr, sicht).kategorien().stream()
                .filter(k -> k.regel().equals(regel))
                .flatMap(k -> k.luecken().stream()).anyMatch(l -> l.schluessel().equals(schluessel));
        if (!vorhanden) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        if (!begruendungen.anlegen(new VollstaendigkeitBegruendungen.Schluessel(regel, jahr, schluessel),
                text, sicht.benutzer())) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
    }

    public void zurueckziehen(String regel, int jahr, String schluessel) {
        if (!begruendungen.zurueckziehen(new VollstaendigkeitBegruendungen.Schluessel(regel, jahr, schluessel))) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }
}
