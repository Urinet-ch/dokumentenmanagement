package ch.urinet.archiv.integration;

import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

public final class FeedHorizontTesthilfe {

    private static final long WARTEZEIT_NANOS = Duration.ofSeconds(10).toNanos();
    private static final long POLLINTERVALL_MILLIS = 25;

    private FeedHorizontTesthilfe() {
    }

    public static void warten(AgroalDataSource datenbank, MandantCode mandant) throws SQLException {
        String sql = "select exists (select 1 from " + mandant.schema()
                + ".webseite_aenderung where xid >= pg_snapshot_xmin(pg_current_snapshot()))";
        long frist = System.nanoTime() + WARTEZEIT_NANOS;
        while (true) {
            boolean wartetAufHorizont;
            try (Connection verbindung = datenbank.getConnection();
                 Statement befehl = verbindung.createStatement();
                 ResultSet zeile = befehl.executeQuery(sql)) {
                zeile.next();
                wartetAufHorizont = zeile.getBoolean(1);
            }
            if (!wartetAufHorizont) {
                return;
            }
            if (System.nanoTime() >= frist) {
                throw new AssertionError("Der Feed-Horizont von Mandant «" + mandant.wert()
                        + "» wurde innert 10 Sekunden nicht frei; offene Transaktionen halten Änderungen zurück.");
            }
            try {
                Thread.sleep(POLLINTERVALL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Das Warten auf den Feed-Horizont wurde unterbrochen.", e);
            }
        }
    }
}
