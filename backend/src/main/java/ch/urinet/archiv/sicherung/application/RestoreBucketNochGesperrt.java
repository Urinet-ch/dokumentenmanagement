package ch.urinet.archiv.sicherung.application;

import java.time.Instant;
import java.util.Objects;

/** Verbleibende Versionen mit noch laufender Aufbewahrungsfrist. */
public class RestoreBucketNochGesperrt extends IllegalStateException {
    private final int anzahl;
    private final Instant bis;

    public RestoreBucketNochGesperrt(int anzahl, Instant bis) {
        super("Probe-Bucket enthält noch gesperrte Versionen");
        if (anzahl <= 0) {
            throw new IllegalArgumentException("Anzahl muss positiv sein");
        }
        this.anzahl = anzahl;
        this.bis = Objects.requireNonNull(bis, "bis");
    }

    public int anzahl() {
        return anzahl;
    }

    public Instant bis() {
        return bis;
    }
}
