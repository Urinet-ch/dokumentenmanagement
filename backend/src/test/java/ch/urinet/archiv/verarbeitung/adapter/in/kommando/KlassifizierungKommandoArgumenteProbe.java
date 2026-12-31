package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

public final class KlassifizierungKommandoArgumenteProbe {
    private KlassifizierungKommandoArgumenteProbe() {
    }

    public static void main(String[] argumente) {
        var kommando = new KlassifizierungKommando(null, null, null, "http://127.0.0.1:1234/v1",
                Duration.ofSeconds(1), Duration.ofSeconds(1), 20, false, Duration.ofMinutes(1), Path.of("."),
                null, null);
        int exit = kommando.ausfuehren(
                new KlassifizierungKommando.Aufruf(new MandantCode("synthetisch"), URI.create("http://127.0.0.1:8080"),
                        null, true, true),
                List.of("werkzeug"), System.out, System.err);
        System.out.println("Exit: " + exit);
    }
}
