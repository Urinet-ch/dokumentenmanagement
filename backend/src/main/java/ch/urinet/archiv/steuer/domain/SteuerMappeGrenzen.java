package ch.urinet.archiv.steuer.domain;

/** Verbindliche Betriebsgrenzen der PDF-Mappe (Spec 11, Req 6.4; OD-7 A). */
public final class SteuerMappeGrenzen {
    public static final int MAX_DOKUMENTE = 200;
    public static final long MAX_SEITEN = 2_000;
    public static final long MAX_EINGABEDATEI = 100L * 1024 * 1024;
    public static final long MAX_EINGABEN = 500L * 1024 * 1024;
    public static final long MAX_AUSGABE = 500L * 1024 * 1024;

    private SteuerMappeGrenzen() {
    }

    public static void dokumente(long anzahl) {
        if (anzahl > MAX_DOKUMENTE) {
            throw new Ueberschritten(Grund.DOKUMENTE);
        }
    }

    public static void seiten(long anzahl) {
        if (anzahl > MAX_SEITEN) {
            throw new Ueberschritten(Grund.SEITEN);
        }
    }

    public static void eingabedatei(long groesse) {
        if (groesse > MAX_EINGABEDATEI) {
            throw new Ueberschritten(Grund.EINGABEDATEI);
        }
    }

    public static void eingaben(long groesse) {
        if (groesse > MAX_EINGABEN) {
            throw new Ueberschritten(Grund.EINGABEN);
        }
    }

    public enum Grund {
        DOKUMENTE("Die Mappe überschreitet die Grenze von 200 Dokumenten. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        SEITEN("Die Mappe überschreitet die Grenze von 2'000 Seiten. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        EINGABEDATEI("Eine PDF/A-Datei überschreitet 100 MiB. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        EINGABEN("Die PDF/A-Eingaben überschreiten zusammen 500 MiB. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        AUSGABE("Die fertige Mappe würde 500 MiB überschreiten. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter."),
        PDF_A_FEHLT("Eine bestätigte Markierung hat keine archivierte PDF/A-Datei. Öffnen Sie die Dokumente in der Steuerübersicht und prüfen Sie die archivierten Dateien.");

        private final String meldung;

        Grund(String meldung) {
            this.meldung = meldung;
        }

        public String meldung() {
            return meldung;
        }
    }

    public static final class Ueberschritten extends RuntimeException {
        private final Grund grund;

        public Ueberschritten(Grund grund) {
            super(grund.meldung(), null, false, false);
            this.grund = grund;
        }

        public Grund grund() {
            return grund;
        }
    }
}
