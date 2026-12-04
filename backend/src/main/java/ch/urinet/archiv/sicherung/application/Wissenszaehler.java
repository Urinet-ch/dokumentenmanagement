package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

public interface Wissenszaehler {
    record Anzahl(long seiten, long versionen) {
    }

    Anzahl zaehlen(MandantCode mandant);
}
