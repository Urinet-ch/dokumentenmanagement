package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.nio.file.Path;
import java.util.List;

public final class VorschlagKommandoArgumenteProbe {
    private VorschlagKommandoArgumenteProbe() {
    }

    public static void main(String[] argumente) {
        VorschlagKommando kommando = new VorschlagKommando(null, null, null,
                "http://127.0.0.1:1234/v1", null, "synthetisch");
        int exit = kommando.ausfuehren(new VorschlagKommando.Aufruf(
                new MandantCode("synthetisch"), Path.of("."), "modell"),
                List.of("lokal"), System.out, System.err);
        System.out.println("Exit: " + exit);
    }
}
