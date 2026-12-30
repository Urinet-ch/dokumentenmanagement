package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import java.util.List;

public final class VorschlagKommandoArgumenteProbe {
    private VorschlagKommandoArgumenteProbe() {
    }

    public static void main(String[] argumente) {
        VorschlagKommando kommando = new VorschlagKommando(null, null, null,
                "http://127.0.0.1:1234/v1", null, "synthetisch");
        int exit = kommando.ausfuehren(
                List.of("auswerten", "synthetisch", ".", "--modell", "modell"), System.out, System.err);
        System.out.println("Exit: " + exit);
    }
}
