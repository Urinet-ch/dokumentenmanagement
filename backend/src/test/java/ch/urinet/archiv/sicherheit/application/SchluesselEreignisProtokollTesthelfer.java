package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;

public final class SchluesselEreignisProtokollTesthelfer {

    private SchluesselEreignisProtokollTesthelfer() {
    }

    public static SchluesselEreignisProtokoll mitProtokoll(ZugriffProtokoll protokoll) {
        return new SchluesselEreignisProtokoll(protokoll, new SchluesselEreignisSchreiber(protokoll));
    }
}
