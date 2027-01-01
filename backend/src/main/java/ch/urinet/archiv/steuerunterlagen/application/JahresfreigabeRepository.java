package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Driven Port für die append-only Jahresfreigabe im Schema des aktuellen Mandanten. */
public interface JahresfreigabeRepository {

    Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId);

    List<Jahresfreigabe> aktiveFreigaben(MandantCode mandant);

    void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit);

    void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit);
}
