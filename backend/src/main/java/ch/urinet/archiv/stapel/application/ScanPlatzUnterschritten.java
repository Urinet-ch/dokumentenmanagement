package ch.urinet.archiv.stapel.application;

import java.io.IOException;

public final class ScanPlatzUnterschritten extends IOException {
    private static final long serialVersionUID = 1L;

    public ScanPlatzUnterschritten() {
        super("Scan-Eingang pausiert: freier Platz unter der Mindestgrenze");
    }
}
