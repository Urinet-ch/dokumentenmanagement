package ch.urinet.archiv.integration.adapter.out.persistence;

import io.quarkus.arc.Arc;
import jakarta.enterprise.context.RequestScoped;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

@RequestScoped
public class ListenAbfragenMessung {

    private static final ThreadLocal<AtomicLong> DIREKTE_ABFRAGE = new ThreadLocal<>();

    private String id;
    private final AtomicLong anzahl = new AtomicLong();

    public void aktivieren(String messungId) {
        id = Objects.requireNonNull(messungId);
        anzahl.set(0);
    }

    public void zaehlen(String sql) {
        if (id != null && !sql.contains("token_widerruf")) {
            anzahl.incrementAndGet();
        }
    }

    public long abfragen(String messungId) {
        if (!Objects.equals(id, messungId)) {
            throw new IllegalStateException("Die SQL-Messung gehört nicht zur Anfrage");
        }
        return anzahl.get();
    }

    static void zaehlenInAktiverAnfrage(String sql) {
        if (sql.contains("token_widerruf")) {
            return;
        }
        AtomicLong direkteAbfrage = DIREKTE_ABFRAGE.get();
        if (direkteAbfrage != null) {
            direkteAbfrage.incrementAndGet();
            return;
        }
        if (Arc.container().requestContext().isActive()) {
            Arc.container().instance(ListenAbfragenMessung.class).get().zaehlen(sql);
        }
    }

    static void direkteAbfrageStarten() {
        if (DIREKTE_ABFRAGE.get() != null) {
            throw new IllegalStateException("Eine direkte SQL-Messung läuft bereits");
        }
        DIREKTE_ABFRAGE.set(new AtomicLong());
    }

    static long direkteAbfrageAnzahl() {
        AtomicLong direkteAbfrage = DIREKTE_ABFRAGE.get();
        if (direkteAbfrage == null) {
            throw new IllegalStateException("Es läuft keine direkte SQL-Messung");
        }
        return direkteAbfrage.get();
    }

    static void direkteAbfrageBeenden() {
        DIREKTE_ABFRAGE.remove();
    }
}
