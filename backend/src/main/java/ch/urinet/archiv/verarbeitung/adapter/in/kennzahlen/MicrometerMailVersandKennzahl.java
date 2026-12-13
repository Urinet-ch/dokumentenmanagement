package ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** SMTP-Passwort gesetzt oder nicht; erfasst ausschliesslich den Zustand, keine Zugangsdaten. */
@ApplicationScoped
public class MicrometerMailVersandKennzahl {

    public static final String NAME = "mail_versand_konfiguriert";
    public static final String ANMELDUNG = "mail_versand_anmeldung_ok";
    public static final String LETZTER_ERFOLG = "mail_versand_letzter_erfolg_sekunden";

    private final AtomicInteger wert = new AtomicInteger();
    private final AtomicInteger anmeldung = new AtomicInteger();
    private final AtomicLong letzterErfolg = new AtomicLong();
    private final MeterRegistry registry;
    private Gauge anmeldungGauge;
    private Gauge erfolgGauge;

    public MicrometerMailVersandKennzahl(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder(NAME, wert, AtomicInteger::get)
                .description("Ob das Mail-Passwort gesetzt ist (1) oder fehlt (0)")
                .register(registry);
    }

    public void setzen(boolean konfiguriert) {
        wert.set(konfiguriert ? 1 : 0);
    }

    public synchronized void erfolg() {
        anmeldung.set(1);
        letzterErfolg.set(Instant.now().getEpochSecond());
        anmeldungRegistrieren();
        if (erfolgGauge == null) {
            erfolgGauge = Gauge.builder(LETZTER_ERFOLG, letzterErfolg, AtomicLong::get)
                    .description("Zeitpunkt der letzten erfolgreichen SMTP-Anmeldung als Unix-Zeit")
                    .register(registry);
        }
    }

    public synchronized void anmeldungsfehler() {
        anmeldung.set(0);
        anmeldungRegistrieren();
    }

    public synchronized void unbekannt() {
        if (anmeldungGauge != null) {
            registry.remove(anmeldungGauge);
            anmeldungGauge = null;
        }
    }

    private void anmeldungRegistrieren() {
        if (anmeldungGauge == null) {
            anmeldungGauge = Gauge.builder(ANMELDUNG, anmeldung, AtomicInteger::get)
                    .description("Ergebnis der letzten SMTP-Anmeldung")
                    .register(registry);
        }
    }
}
