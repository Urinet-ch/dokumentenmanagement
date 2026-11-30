package ch.urinet.archiv.vollstaendigkeit.application;

import java.time.Instant;
import java.util.List;

/** Begründungen im Schema des aktuellen Mandanten und in der laufenden Transaktion. */
public interface VollstaendigkeitBegruendungen {

    record Schluessel(String regel, int geschaeftsjahr, String luecke) {
    }

    record Eintrag(Schluessel schluessel, String text, String benutzer, Instant zeit) {
    }

    List<Eintrag> aktive(int geschaeftsjahr);

    /** Gibt false zurück, wenn für diese Lücke bereits eine aktive Begründung besteht. */
    boolean anlegen(Schluessel schluessel, String text, String benutzer);

    /** Gibt false zurück, wenn für diese Lücke keine aktive Begründung besteht. */
    boolean zurueckziehen(Schluessel schluessel);
}
