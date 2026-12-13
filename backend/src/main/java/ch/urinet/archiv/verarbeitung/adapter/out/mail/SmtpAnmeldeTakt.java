package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import ch.urinet.archiv.verarbeitung.application.SmtpAnmeldeProbe;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

@ApplicationScoped
class SmtpAnmeldeTakt {
    private static final Logger LOG = Logger.getLogger(SmtpAnmeldeTakt.class);
    private final SmtpAnmeldeProbe probe;
    private final MicrometerMailVersandKennzahl kennzahl;
    private final Config config;
    private final AtomicBoolean laeuft = new AtomicBoolean();

    SmtpAnmeldeTakt(SmtpAnmeldeProbe probe, MicrometerMailVersandKennzahl kennzahl, Config config) {
        this.probe = probe;
        this.kennzahl = kennzahl;
        this.config = config;
    }

    @Scheduled(identity = "smtp-anmeldepruefung", every = "6h", delayed = "6h",
            skipExecutionIf = VorMigrationUeberspringen.class)
    void starten() {
        if (!config.getOptionalValue("archiv.mail.anmeldepruefung-aktiv", Boolean.class).orElse(true)
                || config.getOptionalValue("archiv.stufe", String.class).orElse("B").strip().equalsIgnoreCase("P")
                || !UeberwachterMailer.konfiguriert(config) || !laeuft.compareAndSet(false, true)) {
            return;
        }
        Thread.ofVirtual().name("smtp-anmeldepruefung").start(() -> {
            try {
                pruefen(Duration.ofSeconds(10));
            } finally {
                laeuft.set(false);
            }
        });
    }

    void pruefen(Duration zeitgrenze) {
        FutureTask<Void> aufgabe = new FutureTask<>(() -> {
            probe.pruefen();
            return null;
        });
        Thread.ofVirtual().name("smtp-anmeldung").start(aufgabe);
        SmtpErgebnis ergebnis;
        try {
            aufgabe.get(zeitgrenze.toMillis(), TimeUnit.MILLISECONDS);
            ergebnis = SmtpErgebnis.ERFOLG;
        } catch (TimeoutException fehler) {
            aufgabe.cancel(true);
            ergebnis = SmtpErgebnis.ZEITGRENZE;
        } catch (InterruptedException fehler) {
            aufgabe.cancel(true);
            Thread.currentThread().interrupt();
            ergebnis = SmtpErgebnis.VERBINDUNG;
        } catch (ExecutionException fehler) {
            ergebnis = SmtpErgebnis.aus(fehler);
        }
        switch (ergebnis) {
            case ERFOLG -> kennzahl.erfolg();
            case ANMELDUNG -> kennzahl.anmeldungsfehler();
            case VERBINDUNG, ZEITGRENZE -> kennzahl.unbekannt();
        }
        if (ergebnis != SmtpErgebnis.ERFOLG) {
            LOG.warnf("SMTP-Anmeldetest: Kategorie %s", ergebnis);
        }
    }
}
