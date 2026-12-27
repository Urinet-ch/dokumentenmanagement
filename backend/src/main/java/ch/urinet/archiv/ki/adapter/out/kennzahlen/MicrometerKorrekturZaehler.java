package ch.urinet.archiv.ki.adapter.out.kennzahlen;

import ch.urinet.archiv.ki.application.KorrekturZaehlerPort;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kennzahl Korrekturquote je Herkunft, Feld und Mandant (Req 7.7, 16.4; Spec 09 Req 18.15): bestehende Online-Reihen
 * {@code archiv_ki_feld_*} sowie die expliziten Reihen {@code archiv_ki_online_feld_*} und
 * {@code archiv_ki_lokal_feld_*}, alle mit den Tags {@code feld} und {@code mandant}. Beim ersten Zählen eines
 * Mandanten entstehen die Reihen für alle Felder des festen Katalogs {@link Feld} mit 0, damit das Monitoring keine
 * Reihe erst mit dem ersten Treffer sieht ({@code increase} verliert sonst den ersten Schritt); die Kardinalität ist
 * begrenzt auf Herkunft × Felder × Mandanten. Die Quote über 90 Tage rechnet das Monitoring aus den Zählern
 * ({@code increase(…[90d])}); die Gauge zeigt nur den Stand seit dem Start. Keine Inhalte, nur Feldnamen.
 */
@ApplicationScoped
public class MicrometerKorrekturZaehler implements KorrekturZaehlerPort {

    static final String BESTAETIGT = "archiv.ki.feld.bestaetigt";
    static final String KORRIGIERT = "archiv.ki.feld.korrigiert";
    static final String QUOTE = "archiv.ki.feld.korrekturquote";
    static final String ONLINE_BESTAETIGT = "archiv.ki.online.feld.bestaetigt";
    static final String ONLINE_KORRIGIERT = "archiv.ki.online.feld.korrigiert";
    static final String ONLINE_QUOTE = "archiv.ki.online.feld.korrekturquote";

    private final MeterRegistry registry;
    private final Set<String> angelegt = ConcurrentHashMap.newKeySet();

    public MicrometerKorrekturZaehler(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void zaehlen(MandantCode mandant, Set<Feld> bestaetigt, Set<Feld> korrigiert) {
        anlegen(mandant);
        anlegenOnline(mandant);
        bestaetigt.forEach(feld -> zaehler(BESTAETIGT, feld, mandant).increment());
        korrigiert.forEach(feld -> zaehler(KORRIGIERT, feld, mandant).increment());
        bestaetigt.forEach(feld -> zaehler(ONLINE_BESTAETIGT, feld, mandant).increment());
        korrigiert.forEach(feld -> zaehler(ONLINE_KORRIGIERT, feld, mandant).increment());
    }

    @Override
    public void zaehlenLokal(MandantCode mandant, Set<Feld> bestaetigt, Set<Feld> korrigiert) {
        String bestaetigtName = "archiv.ki.lokal.feld.bestaetigt";
        String korrigiertName = "archiv.ki.lokal.feld.korrigiert";
        if (angelegt.add("lokal:" + mandant.wert())) {
            for (Feld feld : Feld.values()) {
                Counter b = zaehler(bestaetigtName, feld, mandant);
                Counter k = zaehler(korrigiertName, feld, mandant);
                Gauge.builder("archiv.ki.lokal.feld.korrekturquote", () -> b.count() == 0 ? 0.0 : k.count() / b.count())
                        .tag("feld", feld.schluessel()).tag("mandant", mandant.wert()).register(registry);
            }
        }
        bestaetigt.forEach(feld -> zaehler(bestaetigtName, feld, mandant).increment());
        korrigiert.forEach(feld -> zaehler(korrigiertName, feld, mandant).increment());
    }

    private void anlegen(MandantCode mandant) {
        if (!angelegt.add(mandant.wert())) {
            return;
        }
        for (Feld feld : Feld.values()) {
            Counter bestaetigt = zaehler(BESTAETIGT, feld, mandant);
            Counter korrigiert = zaehler(KORRIGIERT, feld, mandant);
            Gauge.builder(QUOTE, () -> bestaetigt.count() == 0 ? 0.0 : korrigiert.count() / bestaetigt.count())
                    .tag("feld", feld.schluessel()).tag("mandant", mandant.wert()).register(registry);
        }
    }

    private void anlegenOnline(MandantCode mandant) {
        if (!angelegt.add("online:" + mandant.wert())) {
            return;
        }
        for (Feld feld : Feld.values()) {
            Counter bestaetigt = zaehler(ONLINE_BESTAETIGT, feld, mandant);
            Counter korrigiert = zaehler(ONLINE_KORRIGIERT, feld, mandant);
            Gauge.builder(ONLINE_QUOTE, () -> bestaetigt.count() == 0 ? 0.0 : korrigiert.count() / bestaetigt.count())
                    .tag("feld", feld.schluessel()).tag("mandant", mandant.wert()).register(registry);
        }
    }

    private Counter zaehler(String name, Feld feld, MandantCode mandant) {
        return registry.counter(name, "feld", feld.schluessel(), "mandant", mandant.wert());
    }
}
