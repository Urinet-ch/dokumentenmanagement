package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.OptionalLong;

public interface Wissenszaehler {
    record Anzahl(long seiten, long versionen, OptionalLong dokumente) {
        public Anzahl(long seiten, long versionen) {
            this(seiten, versionen, OptionalLong.empty());
        }
    }

    Anzahl zaehlen(MandantCode mandant);
}
