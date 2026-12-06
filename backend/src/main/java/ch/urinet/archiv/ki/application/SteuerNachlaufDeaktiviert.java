package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.gemeinsam.domain.WertefreieMeldung;

public final class SteuerNachlaufDeaktiviert extends RuntimeException implements WertefreieMeldung {

    public SteuerNachlaufDeaktiviert() {
        super("Steuerfunktion für den KI-Nachlauf deaktiviert", null, false, false);
    }
}
