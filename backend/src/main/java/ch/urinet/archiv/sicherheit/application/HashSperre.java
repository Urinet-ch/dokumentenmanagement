package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Begrenzt gleichzeitige Prüfungen und das Anlegen von API-Tokens. Wer innerhalb von
 * {@code archiv.api-token.wartezeit} keinen Platz erhält, bekommt {@code UEBERLASTET} (503).
 * Wartezeit 0 heisst: nicht warten. Ungültige Werte brechen den Start ab.
 */
@ApplicationScoped
public class HashSperre {

    /** Obergrenze für die Zahl gleichzeitiger Prüfungen. */
    public static final int MAX_PLAETZE = 16;

    private final Semaphore plaetze;
    private final Duration wartezeit;

    @Inject
    public HashSperre(@ConfigProperty(name = "archiv.api-token.parallele-pruefungen") int parallelePruefungen,
                      @ConfigProperty(name = "archiv.api-token.wartezeit") Duration wartezeit) {
        if (parallelePruefungen < 1 || parallelePruefungen > MAX_PLAETZE) {
            throw new IllegalArgumentException(
                    "archiv.api-token.parallele-pruefungen muss zwischen 1 und " + MAX_PLAETZE + " liegen");
        }
        if (wartezeit == null || wartezeit.isNegative()) {
            throw new IllegalArgumentException("archiv.api-token.wartezeit darf nicht negativ sein");
        }
        this.plaetze = new Semaphore(parallelePruefungen, true);
        this.wartezeit = wartezeit;
    }

    /** Führt die Rechnung aus, sobald ein Platz frei ist; sonst {@code UEBERLASTET}, ohne zu rechnen. */
    public <T> T ausfuehren(Supplier<T> rechnung) {
        try {
            if (!plaetze.tryAcquire(wartezeit.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new FachFehler(Fehlercode.UEBERLASTET);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FachFehler(Fehlercode.UEBERLASTET);
        }
        try {
            return rechnung.get();
        } finally {
            plaetze.release();
        }
    }
}
