package ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.concurrent.atomic.AtomicInteger;

/** SMTP-Passwort gesetzt oder nicht; erfasst ausschliesslich den Zustand, keine Zugangsdaten. */
@ApplicationScoped
public class MicrometerMailVersandKennzahl {

    public static final String NAME = "mail_versand_konfiguriert";

    private final AtomicInteger wert = new AtomicInteger();

    public MicrometerMailVersandKennzahl(MeterRegistry registry) {
        Gauge.builder(NAME, wert, AtomicInteger::get)
                .description("Ob das Mail-Passwort gesetzt ist (1) oder fehlt (0)")
                .register(registry);
    }

    public void setzen(boolean konfiguriert) {
        wert.set(konfiguriert ? 1 : 0);
    }
}
