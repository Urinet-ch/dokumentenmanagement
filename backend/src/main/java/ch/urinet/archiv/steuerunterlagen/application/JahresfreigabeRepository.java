package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/** Driven Port für die append-only Jahresfreigabe im Schema des aktuellen Mandanten. */
public interface JahresfreigabeRepository {

    Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId);

    /** Aktuelle, nicht widerrufene Jahre einer Treuhänder-ID im Mandantenschema. */
    default Set<Integer> freigegebeneJahre(MandantCode mandant, String treuhaenderId) {
        return Set.of();
    }

    void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit);

    void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit);
}
