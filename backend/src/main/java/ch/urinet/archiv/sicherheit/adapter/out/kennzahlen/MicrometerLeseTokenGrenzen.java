package ch.urinet.archiv.sicherheit.adapter.out.kennzahlen;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.sicherheit.application.LeseTokenGrenzenKennzahl;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.EnumMap;
import java.util.Map;

/**
 * Kennzahl {@code archiv_lese_token_grenze_abgelehnt_total} mit dem Tag {@code grund} aus der festen Liste
 * {@code ANFRAGEN}, {@code SUCHE}, {@code LAEUFT} (alle von Beginn an mit 0 angelegt) und
 * {@code archiv_lese_token_grenze_ausgefallen_total} (Prüfung ausgefallen, Anfrage durchgelassen). Nie Token-ID, Halter
 * oder Mandant als Tag (Kardinalität fest; Spec 15, Req 2.4: kein Token in Metriken). Die getrennte Kennzahl
 * {@code archiv_lese_token_verweigerungsgrenze_abgelehnt_total} hat keine Tags.
 */
@ApplicationScoped
@Startup
public class MicrometerLeseTokenGrenzen implements LeseTokenGrenzenKennzahl {

    static final String ABGELEHNT = "archiv.lese.token.grenze.abgelehnt";
    static final String AUSGEFALLEN = "archiv.lese.token.grenze.ausgefallen";

    private final Map<ZuVieleAnfragen.Grund, Counter> abgelehnt = new EnumMap<>(ZuVieleAnfragen.Grund.class);
    private final Counter ausgefallen;
    private final Counter verweigerungAbgelehnt;

    public MicrometerLeseTokenGrenzen(MeterRegistry registry) {
        for (ZuVieleAnfragen.Grund g : new ZuVieleAnfragen.Grund[] {ZuVieleAnfragen.Grund.ANFRAGEN,
                ZuVieleAnfragen.Grund.SUCHE, ZuVieleAnfragen.Grund.LAEUFT}) {
            abgelehnt.put(g, Counter.builder(ABGELEHNT).tag("grund", g.name()).register(registry));
        }
        ausgefallen = Counter.builder(AUSGEFALLEN).register(registry);
        verweigerungAbgelehnt = Counter.builder("archiv.lese.token.verweigerungsgrenze.abgelehnt").register(registry);
    }

    @Override
    public void verweigerungAbgelehnt() {
        verweigerungAbgelehnt.increment();
    }

    @Override
    public void abgelehnt(ZuVieleAnfragen.Grund grund) {
        Counter zaehler = abgelehnt.get(grund);
        if (zaehler != null) {
            zaehler.increment();
        }
    }

    @Override
    public void ausgefallen() {
        ausgefallen.increment();
    }
}
