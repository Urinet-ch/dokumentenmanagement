package ch.urinet.archiv.gemeinsam.adapter.out.persistence;

import jakarta.persistence.EntityManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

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
