package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.AuftragStand;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Letzter Fehlschlag je Mandant und Typ (Req 15.8, 16.5; Review PR #114): Neuere Aufträge in OFFEN, LAEUFT oder
 * FERTIG verdecken ihn nicht, ein Fehlschlag eines anderen Mandanten oder Typs zählt nicht.
 */
@QuarkusTest
class JdbcAuftragStandTest {

    /** Ohne Handler; der Poller läuft im Test nicht, und die Zeilen werden nach jedem Test gelöscht. */
    private static final AuftragTyp TYP = new AuftragTyp("TEST_STAND");
    private static final AuftragTyp ANDERER = new AuftragTyp("TEST_STAND_ANDERER");
    private static final AuftragTyp KONKURRENZ = new AuftragTyp("TEST_HOLEN");
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");

    @Inject
    AgroalDataSource datenbank;

    @Inject
    AuftragTestHilfe hilfe;

    @Inject
    AuftragStand stand;

    @Inject
    AuftragSchlange schlange;

    @BeforeEach
    void vorbereiten() throws SQLException {
        hilfe.vorbereiten();
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        hilfe.ausfuehren("delete from public.auftrag where typ like 'TEST\\_STAND%'");
    }

    @Test
    void ohneFehlschlagLeer() throws SQLException {
        auftrag(URINET, TYP, "FERTIG", Instant.now());
        auftrag(URINET, TYP, "OFFEN", null);
        assertThat(stand.letzterFehler(URINET, TYP)).isEmpty();
    }

    @Test
    void neuereAuftraegeVerdeckenDenFehlschlagNicht() throws SQLException {
        Instant frueher = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        Instant fehler = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        auftrag(URINET, TYP, "FEHLER", frueher);
        auftrag(URINET, TYP, "FEHLER", fehler);
        auftrag(URINET, TYP, "FERTIG", Instant.now());
        auftrag(URINET, TYP, "LAEUFT", null);
        auftrag(URINET, TYP, "OFFEN", null);
        assertThat(stand.letzterFehler(URINET, TYP)).contains(fehler);
    }

    @Test
    void andererMandantUndAndererTypZaehlenNicht() throws SQLException {
        auftrag(VHF, TYP, "FEHLER", Instant.now());
        auftrag(URINET, ANDERER, "FEHLER", Instant.now());
        assertThat(stand.letzterFehler(URINET, TYP)).isEmpty();
        assertThat(stand.letzterFehler(VHF, TYP)).isPresent();
        assertThat(stand.letzterFehler(VHF, ANDERER)).isEmpty();
    }

    @Test
    void juengsterZaehltNurDenNeuestenAuftrag() throws SQLException {
        assertThat(stand.juengster(URINET, TYP)).isEmpty();
        Instant fehler = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
        auftrag(URINET, TYP, "FEHLER", fehler);
        assertThat(stand.juengster(URINET, TYP)).hasValueSatisfying(j -> {
            assertThat(j.gescheitert()).isTrue();
            assertThat(j.beendet()).contains(fehler);
        });
        auftrag(URINET, TYP, "FERTIG", Instant.now());
        assertThat(stand.juengster(URINET, TYP)).hasValueSatisfying(j -> assertThat(j.gescheitert()).isFalse());
        auftrag(URINET, TYP, "LAEUFT", null);
        assertThat(stand.juengster(URINET, TYP)).hasValueSatisfying(j -> assertThat(j.offenOderLaeuft()).isTrue());
        assertThat(stand.juengster(VHF, TYP)).isEmpty();
    }

    @Test
    void zweiWorkerUeberspringenGesperrtenAuftragUndHolenDenFreienNurEinmal() throws Exception {
        long gesperrt = hilfe.rohEinreihen(URINET.wert(), KONKURRENZ, "{}");
        long frei = hilfe.rohEinreihen(URINET.wert(), KONKURRENZ, "{}");
        try {
            try (Connection verbindung = datenbank.getConnection()) {
                verbindung.setAutoCommit(false);
                try (PreparedStatement sperren = verbindung.prepareStatement(
                        "select id from public.auftrag where id = ? for update")) {
                    sperren.setLong(1, gesperrt);
                    try (var zeile = sperren.executeQuery()) {
                        assertThat(zeile.next()).isTrue();
                    }
                }
                try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
                    CountDownLatch bereit = new CountDownLatch(2);
                    CountDownLatch starten = new CountDownLatch(1);
                    try {
                        CompletableFuture<List<Auftrag>> erster = CompletableFuture.supplyAsync(
                                () -> holenNachStart(bereit, starten), threads);
                        CompletableFuture<List<Auftrag>> zweiter = CompletableFuture.supplyAsync(
                                () -> holenNachStart(bereit, starten), threads);
                        assertThat(bereit.await(10, TimeUnit.SECONDS)).isTrue();
                        starten.countDown();
                        List<Long> geholt = java.util.stream.Stream.concat(
                                        erster.get(5, TimeUnit.SECONDS).stream(),
                                        zweiter.get(5, TimeUnit.SECONDS).stream())
                                .map(Auftrag::id).toList();
                        assertThat(geholt).containsExactly(frei);
                        assertThat(hilfe.zeile(gesperrt).status()).isEqualTo("OFFEN");
                        assertThat(hilfe.zeile(frei).status()).isEqualTo("LAEUFT");
                    } finally {
                        starten.countDown();
                        verbindung.rollback();
                        verbindung.setAutoCommit(true);
                    }
                }
            }
            assertThat(schlange.holen(Set.of(KONKURRENZ), 1)).extracting(Auftrag::id).containsExactly(gesperrt);
        } finally {
            hilfe.ausfuehren("delete from public.auftrag where id in (" + gesperrt + ", " + frei + ")");
        }
    }

    private List<Auftrag> holenNachStart(CountDownLatch bereit, CountDownLatch starten) {
        bereit.countDown();
        try {
            if (!starten.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Zweiter Worker wurde nicht gestartet");
            }
            return schlange.holen(Set.of(KONKURRENZ), 1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Gleichzeitiges Holen unterbrochen", e);
        }
    }

    private void auftrag(MandantCode mandant, AuftragTyp typ, String status, Instant beendet) throws SQLException {
        long id = hilfe.rohEinreihen(mandant.wert(), typ, "{}");
        hilfe.aendern(id, "status = '" + status + "', nachbearbeitet = now()"
                + (beendet == null ? "" : ", beendet = timestamptz '" + beendet + "'"));
    }
}
