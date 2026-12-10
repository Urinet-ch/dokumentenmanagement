package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.sicherheit.domain.Sichtregel;

/**
 * Bestandsprüfungen des Vollständigkeitsberichts im Schema des aktuellen Mandanten und in einer Transaktion.
 */
public interface VollstaendigkeitBestand {

    /**
     * Der Eingangskorb zählt nur sichtbare Dokumente. Bei eingeschränkter Sicht lässt sich aus null sichtbaren
     * Dokumenten nicht schliessen, dass der gesamte Eingangskorb leer ist.
     */
    record Stand(long quellenOffen, long eingangskorbSichtbar, boolean eingangskorbVollstaendigEinsehbar,
                 long stapelAngehalten) {
        public boolean geprueftUndErfuellt() {
            return quellenOffen == 0 && eingangskorbVollstaendigEinsehbar && eingangskorbSichtbar == 0
                    && stapelAngehalten == 0;
        }
    }

    Stand lesen(Sichtregel sicht);
}
