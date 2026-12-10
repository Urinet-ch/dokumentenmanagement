package ch.urinet.archiv.gemeinsam.adapter.out.persistence;

import jakarta.persistence.EntityManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Verhindert JIT-Kompilierungskosten bei kurzen Sichtfilter-Abfragen; im Firmenfall mit 10'000 synthetischen
 * Dokumenten kostete sie beim Export 130 bis 150 ms bei 141 bis 165 ms Ausführungszeit. Die Einstellung gilt nur
 * lokal für die laufende Transaktion.
 */
public final class KurzeAbfrage {
    private KurzeAbfrage() {
    }

    public static void ohneJit(EntityManager em) {
        em.createNativeQuery("select set_config('jit', 'off', true)").getSingleResult();
    }

    public static void ohneJit(Connection verbindung) throws SQLException {
        try (Statement befehl = verbindung.createStatement()) {
            befehl.execute("set local jit = off");
        }
    }
}
