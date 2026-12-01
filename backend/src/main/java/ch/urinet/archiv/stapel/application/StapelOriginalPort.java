package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.io.IOException;
import java.nio.file.Path;

/** Liest und prüft das unveränderte Stapel-Original in eine Arbeitsdatei. */
public interface StapelOriginalPort {
    void nachArbeitsdateiKopieren(MandantCode mandant, StapelTrennungSpeicher.Stapel stapel, Path ziel)
            throws IOException;
}
