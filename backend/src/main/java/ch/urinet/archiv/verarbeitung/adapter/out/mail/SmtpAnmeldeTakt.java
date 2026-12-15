package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen.MicrometerMailVersandKennzahl;
import ch.urinet.archiv.verarbeitung.application.SmtpAnmeldeProbe;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@ApplicationScoped
class SmtpAnmeldeTakt {
    private static final Logger LOG = Logger.getLogger(SmtpAnmeldeTakt.class);
    private final SmtpAnmeldeProbe probe;
    private final MicrometerMailVersandKennzahl kennzahl;
    private final Config config;
    private Thread lauf;
    private boolean gestoppt;

    SmtpAnmeldeTakt(SmtpAnmeldeProbe probe, MicrometerMailVersandKennzahl kennzahl, Config config) {
        this.probe = probe;
        this.kennzahl = kennzahl;
        this.config = config;
    }

    @Scheduled(identity = "smtp-anmeldepruefung", every = "6h", delayed = "6h",
            skipExecutionIf = VorMigrationUeberspringen.class)
    void starten() {
        starten(Duration.ofSeconds(10));
    }

    synchronized Thread starten(Duration zeitgrenze) {
        if (gestoppt || lauf != null
                || Arrays.stream(config.getValue("archiv.rolle", String.class).split(","))
                        .map(String::strip).anyMatch("kommando"::equals)
                || !config.getOptionalValue("archiv.mail.anmeldepruefung-aktiv", Boolean.class).orElse(true)
                || config.getOptionalValue("archiv.stufe", String.class).orElse("B").strip().equalsIgnoreCase("P")
                || !UeberwachterMailer.konfiguriert(config)) {
            return null;
        }
        SmtpAnmeldeProbe.Pruefung pruefung;
        try {
            pruefung = probe.vorbereiten();
        } catch (NoSuchElementException | IllegalArgumentException fehler) {
            melden(SmtpErgebnis.VERBINDUNG);
            return null;
        }
        // Der Netzwerkaufruf darf auch dann keine CDI-Bean brauchen, wenn er den Stopp überdauert.
        FutureTask<Void> aufgabe = new FutureTask<>(() -> {
            pruefung.pruefen();
            return null;
        });
        lauf = Thread.ofVirtual().name("smtp-anmeldepruefung").start(() -> {
            try {
                pruefen(aufgabe, zeitgrenze);
            } finally {
                synchronized (this) {
                    lauf = null;
                }
            }
        });
        return lauf;
    }

    synchronized void beimStopp(@Observes ShutdownEvent stopp) {
        gestoppt = true;
        if (lauf != null) {
            lauf.interrupt();
        }
    }

    private void pruefen(FutureTask<Void> aufgabe, Duration zeitgrenze) {
        synchronized (this) {
            if (gestoppt) {
                return;
            }
            Thread.ofVirtual().name("smtp-anmeldung").start(aufgabe);
        }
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
            return;
        } catch (ExecutionException fehler) {
            ergebnis = SmtpErgebnis.aus(fehler);
        }
        synchronized (this) {
            if (!gestoppt) {
                melden(ergebnis);
            }
        }
    }

    private void melden(SmtpErgebnis ergebnis) {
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
