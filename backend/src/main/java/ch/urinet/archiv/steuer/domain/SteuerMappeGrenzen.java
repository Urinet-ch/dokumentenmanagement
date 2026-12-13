package ch.urinet.archiv.steuer.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Konfigurierbare Betriebsgrenzen der PDF-Mappe (Spec 11, Req 6.4; OD-7 A). */
public record SteuerMappeGrenzen(int maxDokumente, long maxSeiten, long maxEingabedatei, long maxEingaben,
                                 long maxAusgabe) {
    public static final int STANDARD_DOKUMENTE = 200;
    public static final long STANDARD_SEITEN = 2_000;
    public static final long STANDARD_EINGABEDATEI = 100L * 1024 * 1024;
    public static final long STANDARD_EINGABEN = 500L * 1024 * 1024;
    public static final long STANDARD_AUSGABE = 500L * 1024 * 1024;
    public static final SteuerMappeGrenzen STANDARD = new SteuerMappeGrenzen(STANDARD_DOKUMENTE, STANDARD_SEITEN,
            STANDARD_EINGABEDATEI, STANDARD_EINGABEN, STANDARD_AUSGABE);

    public SteuerMappeGrenzen {
        if (maxDokumente < 1 || maxSeiten < 1 || maxEingabedatei < 1 || maxEingaben < 1 || maxAusgabe < 1) {
            throw new IllegalArgumentException("Die Grenzen der PDF-Mappe müssen grösser als 0 sein.");
        }
    }

    public void dokumente(long anzahl) {
        if (anzahl > maxDokumente) {
            throw new Ueberschritten(Grund.DOKUMENTE, maxDokumente);
        }
    }

    public void seiten(long anzahl) {
        if (anzahl > maxSeiten) {
            throw new Ueberschritten(Grund.SEITEN, maxSeiten);
        }
    }

    public void eingabedatei(long groesse) {
        if (groesse > maxEingabedatei) {
            throw new Ueberschritten(Grund.EINGABEDATEI, maxEingabedatei);
        }
    }

    public void eingaben(long groesse) {
        if (groesse > maxEingaben) {
            throw new Ueberschritten(Grund.EINGABEN, maxEingaben);
        }
    }

    public void ausgabe(long groesse) {
        if (groesse > maxAusgabe) {
            throw new Ueberschritten(Grund.AUSGABE, maxAusgabe);
        }
    }

    public enum Grund {
        DOKUMENTE("Die Mappe überschreitet die Dokumentgrenze von %d. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        SEITEN("Die Mappe überschreitet die Seitengrenze von %s. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        EINGABEDATEI("Eine PDF/A-Datei überschreitet die Grenze von %s MiB. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        EINGABEN("Die PDF/A-Eingaben überschreiten zusammen die Grenze von %s MiB. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        AUSGABE("Die fertige Mappe würde die Grenze von %s MiB überschreiten. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        PDF_A_FEHLT("Eine bestätigte Markierung hat keine archivierte PDF/A-Datei. Öffnen Sie die Dokumente in der Steuerübersicht und prüfen Sie die archivierten Dateien.");

        private final String meldung;

        Grund(String meldung) {
            this.meldung = meldung;
        }

        public String meldung() {
            return meldung(switch (this) {
                case DOKUMENTE -> STANDARD_DOKUMENTE;
                case SEITEN -> STANDARD_SEITEN;
                case EINGABEDATEI -> STANDARD_EINGABEDATEI;
                case EINGABEN -> STANDARD_EINGABEN;
                case AUSGABE -> STANDARD_AUSGABE;
                case PDF_A_FEHLT -> 0;
            });
        }

        private String meldung(long grenze) {
            return switch (this) {
                case DOKUMENTE -> meldung.formatted(grenze);
                case SEITEN -> meldung.formatted(grenze);
                case EINGABEDATEI, EINGABEN, AUSGABE -> meldung.formatted(
                        BigDecimal.valueOf(grenze).divide(BigDecimal.valueOf(1024L * 1024), 6, RoundingMode.UP)
                                .stripTrailingZeros().toPlainString());
                case PDF_A_FEHLT -> meldung;
            };
        }
    }

    public static final class Ueberschritten extends RuntimeException {
        private final Grund grund;

        public Ueberschritten(Grund grund) {
            super(grund.meldung(), null, false, false);
            this.grund = grund;
        }

        public Ueberschritten(Grund grund, long grenze) {
            super(grund.meldung(grenze), null, false, false);
            this.grund = grund;
        }

        public Grund grund() {
            return grund;
        }
    }
}
