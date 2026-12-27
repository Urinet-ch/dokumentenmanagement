package ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.verarbeitung.application.Kennzahlen;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Stellt die {@link Kennzahlen} als Micrometer-Gauges bereit (Req 16.4, Spec 09 Req 18.15):
 * {@code archiv_auftraege{mandant,status}},
 * {@code archiv_dokumente{mandant,status}}, {@code archiv_eingangskorb{mandant}} und
 * {@code archiv_ki_beispiele{mandant}} sowie {@code archiv_oeffentliche_fragen_ohne_beleg{mandant}}. Die Werte erhebt
 * ein eigener Takt ({@code archiv.kennzahlen.intervall}), nicht
 * der Abruf von {@code /q/metrics}; ein neuer Mandant erhält seine Gauges beim nächsten Takt. Liefert ein Mandant
 * keinen Stand (Erhebung gescheitert oder nicht mehr aktiv), entfernt der Takt seine Gauges, statt den letzten Wert
 * stehen zu lassen (Review PR #91); im Monitoring fehlt die Reihe dann.
 * Scheitert nur das Zählen der KI-Beispiele, bleibt der übrige Stand erhalten und nur dessen Gauge fehlt bis zur
 * nächsten erfolgreichen Erhebung.
 * {@code /q/metrics} ist nur intern erreichbar (Traefik leitet nur {@code /q/health/live} weiter).
 */
@ApplicationScoped
public class MicrometerKennzahlen {

    private final Kennzahlen kennzahlen;
    private final MeterRegistry registry;
    private final Map<Schluessel, Eintrag> werte = new ConcurrentHashMap<>();

    private record Schluessel(String name, String mandant, String status) {
    }

    private record Eintrag(AtomicReference<Number> wert, Gauge gauge) {
    }

    public MicrometerKennzahlen(Kennzahlen kennzahlen, MeterRegistry registry) {
        this.kennzahlen = kennzahlen;
        this.registry = registry;
    }

    @Scheduled(identity = "kennzahlen", every = "${archiv.kennzahlen.intervall}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
            skipExecutionIf = VorMigrationUeberspringen.class)
    public void aktualisieren() {
        List<Kennzahlen.Stand> staende = kennzahlen.erheben();
        Set<String> erhoben = staende.stream().map(s -> s.mandant().wert()).collect(Collectors.toSet());
        werte.entrySet().removeIf(e -> {
            if (erhoben.contains(e.getKey().mandant())) {
                return false;
            }
            registry.remove(e.getValue().gauge());
            return true;
        });
        for (Kennzahlen.Stand stand : staende) {
            String mandant = stand.mandant().wert();
            stand.auftraege().forEach((status, anzahl) -> wert("archiv.auftraege", mandant, status).set(anzahl));
            stand.dokumente().forEach((status, anzahl) -> wert("archiv.dokumente", mandant, status).set(anzahl));
            wert("archiv.eingangskorb", mandant, null).set(stand.eingangskorb());
            if (stand.kiBeispiele().isPresent()) {
                wert("archiv.ki.beispiele", mandant, null).set(stand.kiBeispiele().getAsLong());
            } else {
                entfernen("archiv.ki.beispiele", mandant);
            }
            if (stand.oeffentlicheFragenOhneBeleg().isPresent()) {
                wert("archiv.oeffentliche.fragen.ohne.beleg", mandant, null)
                        .set(stand.oeffentlicheFragenOhneBeleg().getAsLong());
            } else {
                entfernen("archiv.oeffentliche.fragen.ohne.beleg", mandant);
            }
            if (stand.klassifizierung().isPresent()) {
                var k = stand.klassifizierung().get();
                wert("archiv.klassifizierung.lokal.vorschlaege", mandant, null).set(k.lokalVorschlaege());
                wert("archiv.klassifizierung.online.vorschlaege", mandant, null).set(k.onlineVorschlaege());
                wert("archiv.klassifizierung.online.nach.lokal", mandant, null).set(k.onlineNachLokal());
                wert("archiv.klassifizierung.online.nach.lokal.anteil", mandant, null)
                        .set(k.onlineNachLokalAnteil());
                wert("archiv.klassifizierung.gescheitert", mandant, null).set(k.gescheitert());
                wert("archiv.klassifizierung.wartend", mandant, null).set(k.wartend());
                wert("archiv.klassifizierung.aelteste.wartezeit.sekunden", mandant, null)
                        .set(k.aeltesteWartezeitSekunden());
                if (k.dauerSekunden().isPresent()) {
                    wert("archiv.klassifizierung.dauer.millisekunden", mandant, null)
                            .set(Math.round(k.dauerSekunden().getAsDouble() * 1_000));
                } else {
                    entfernen("archiv.klassifizierung.dauer.millisekunden", mandant);
                }
                if (k.tokensEingespart().isPresent()) {
                    wert("archiv.klassifizierung.tokens.eingespart", mandant, null)
                            .set(k.tokensEingespart().getAsLong());
                } else {
                    entfernen("archiv.klassifizierung.tokens.eingespart", mandant);
                }
            } else {
                entfernenKlassifizierungskennzahlen(mandant);
            }
        }
    }

    private void entfernenKlassifizierungskennzahlen(String mandant) {
        entfernen("archiv.klassifizierung.lokal.vorschlaege", mandant);
        entfernen("archiv.klassifizierung.online.vorschlaege", mandant);
        entfernen("archiv.klassifizierung.online.nach.lokal", mandant);
        entfernen("archiv.klassifizierung.online.nach.lokal.anteil", mandant);
        entfernen("archiv.klassifizierung.gescheitert", mandant);
        entfernen("archiv.klassifizierung.wartend", mandant);
        entfernen("archiv.klassifizierung.aelteste.wartezeit.sekunden", mandant);
        entfernen("archiv.klassifizierung.dauer.millisekunden", mandant);
        entfernen("archiv.klassifizierung.tokens.eingespart", mandant);
    }

    private void entfernen(String name, String mandant) {
        Eintrag eintrag = werte.remove(new Schluessel(name, mandant, null));
        if (eintrag != null) {
            registry.remove(eintrag.gauge());
        }
    }

    private AtomicReference<Number> wert(String name, String mandant, String status) {
        return werte.computeIfAbsent(new Schluessel(name, mandant, status), k -> {
            AtomicReference<Number> wert = new AtomicReference<>(0L);
            Gauge.Builder<AtomicReference<Number>> gauge = Gauge.builder(name, wert, v -> v.get().doubleValue())
                    .tag("mandant", mandant);
            if (status != null) {
                gauge.tag("status", status);
            }
            return new Eintrag(wert, gauge.register(registry));
        }).wert();
    }
}
