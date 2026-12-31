package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcTokenWiderrufTest {

    @Inject TokenWiderruf tokenWiderruf;
    @Inject AgroalDataSource datenquelle;

    @Test
    void widerrufVergleichtAusstellungszeitUndCacheLaeuftAb() throws Exception {
        String benutzer = "token-widerruf-" + UUID.randomUUID();
        Instant ausgestellt = Instant.now().minusSeconds(10).truncatedTo(ChronoUnit.MICROS);
        Instant ab = Instant.now().truncatedTo(ChronoUnit.MICROS);
        assertThat(tokenWiderruf.widerrufen(benutzer, ausgestellt)).isFalse();
        try {
            try (Connection verbindung = datenquelle.getConnection();
                 PreparedStatement einfuegen = verbindung.prepareStatement(
                         "insert into public.token_widerruf (benutzer, ab) values (?, ?)")) {
                einfuegen.setString(1, benutzer);
                einfuegen.setObject(2, ab.atOffset(java.time.ZoneOffset.UTC));
                einfuegen.executeUpdate();
            }
            wartenBisWiderrufen(benutzer, ausgestellt);
            assertThat(tokenWiderruf.widerrufen(benutzer, ab)).isFalse();
            assertThat(tokenWiderruf.widerrufen(benutzer, ab.plusSeconds(1))).isFalse();
        } finally {
            loeschen(benutzer);
        }
    }

    @Test
    void setzenUpsertetMonotonUndAufraeumenEntferntNurAlteZeilen() throws Exception {
        String benutzer = "token-widerruf-" + UUID.randomUUID();
        Instant jetzt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        try {
            tokenWiderruf.setzen(benutzer, jetzt);
            tokenWiderruf.setzen(benutzer, jetzt.minusSeconds(30));
            assertThat(tokenWiderruf.widerrufen(benutzer, jetzt.minusSeconds(1))).isTrue();
            assertThat(tokenWiderruf.widerrufen(benutzer, jetzt)).isFalse();

            String alt = benutzer + "-alt";
            tokenWiderruf.setzen(alt, jetzt.minusSeconds(2 * 24 * 60 * 60));
            assertThat(tokenWiderruf.aufraeumen(jetzt.minusSeconds(24 * 60 * 60))).isEqualTo(1);
            assertThat(tokenWiderruf.widerrufen(alt, jetzt.minusSeconds(3 * 24 * 60 * 60))).isFalse();
        } finally {
            loeschen(benutzer);
            loeschen(benutzer + "-alt");
        }
    }

    @Test
    void gleichzeitigesSetzenBehältDasSpaetesteWiderrufsdatum() throws Exception {
        String benutzer = "token-widerruf-" + UUID.randomUUID();
        Instant basis = Instant.parse("2026-12-30T12:00:00Z");
        Instant spaeter = basis.plusSeconds(120);
        Instant frueher = basis.plusSeconds(60);
        try {
            tokenWiderruf.setzen(benutzer, basis);
            try (Connection sperre = datenquelle.getConnection()) {
                sperre.setAutoCommit(false);
                try (PreparedStatement zeileSperren = sperre.prepareStatement(
                        "select benutzer from public.token_widerruf where benutzer = ? for update")) {
                    zeileSperren.setString(1, benutzer);
                    zeileSperren.executeQuery().close();
                }
                try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
                    try {
                        CompletableFuture<Void> spaetererSchreibvorgang = CompletableFuture.runAsync(
                                () -> tokenWiderruf.setzen(benutzer, spaeter), threads);
                        assertThat(wartenAufUpsertWartende(1)).isTrue();
                        CompletableFuture<Void> fruehererSchreibvorgang = CompletableFuture.runAsync(
                                () -> tokenWiderruf.setzen(benutzer, frueher), threads);
                        assertThat(wartenAufUpsertWartende(2)).isTrue();
                        sperre.commit();
                        spaetererSchreibvorgang.get(10, TimeUnit.SECONDS);
                        fruehererSchreibvorgang.get(10, TimeUnit.SECONDS);
                    } finally {
                        if (!sperre.getAutoCommit()) {
                            sperre.rollback();
                            sperre.setAutoCommit(true);
                        }
                    }
                }
            }
            assertThat(widerrufBis(benutzer)).isEqualTo(spaeter);
        } finally {
            loeschen(benutzer);
        }
    }

    private boolean wartenAufUpsertWartende(int anzahl) throws Exception {
        long ende = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        do {
            try (Connection verbindung = datenquelle.getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement("""
                         select count(*) from pg_stat_activity
                         where pid <> pg_backend_pid() and state = 'active' and wait_event_type = 'Lock'
                           and query ilike '%insert into public.token_widerruf%'
                         """);
                 ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                if (zeile.getInt(1) >= anzahl) {
                    return true;
                }
            }
            TimeUnit.MILLISECONDS.sleep(20);
        } while (System.nanoTime() < ende);
        return false;
    }

    private Instant widerrufBis(String benutzer) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select ab from public.token_widerruf where benutzer = ?")) {
            abfrage.setString(1, benutzer);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getObject(1, java.time.OffsetDateTime.class).toInstant();
            }
        }
    }

    private void loeschen(String benutzer) throws Exception {
        try (Connection verbindung = datenquelle.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.token_widerruf where benutzer = ?")) {
            loeschen.setString(1, benutzer);
            loeschen.executeUpdate();
        }
    }

    private void wartenBisWiderrufen(String benutzer, Instant ausgestellt) throws InterruptedException {
        long ende = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < ende) {
            if (tokenWiderruf.widerrufen(benutzer, ausgestellt)) {
                return;
            }
            long verbleibend = ende - System.nanoTime();
            if (verbleibend > 0) {
                TimeUnit.NANOSECONDS.sleep(Math.min(TimeUnit.MILLISECONDS.toNanos(20), verbleibend));
            }
        }
        assertThat(tokenWiderruf.widerrufen(benutzer, ausgestellt)).isTrue();
    }
}
