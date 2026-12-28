package ch.urinet.archiv.gemeinsam.application;

import java.util.Arrays;
import java.util.List;

/** Gemeinsame Erkennung der eng begrenzten Werkzeug-Ausnahme. */
public final class WerkzeugBetriebsart {

    private WerkzeugBetriebsart() {
    }

    public static boolean istWerkzeugKommando(List<String> profile, List<String> rollen) {
        return profile.equals(List.of("werkzeug")) && rollen.equals(List.of("kommando"));
    }

    public static List<String> profile(String profilwert) {
        if (profilwert == null || profilwert.isBlank()) {
            return List.of();
        }
        return Arrays.stream(profilwert.split(",")).map(String::trim).filter(wert -> !wert.isEmpty()).toList();
    }
}
