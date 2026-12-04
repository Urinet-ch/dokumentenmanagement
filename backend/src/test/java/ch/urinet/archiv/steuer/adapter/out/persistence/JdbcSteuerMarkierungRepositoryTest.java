package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class JdbcSteuerMarkierungRepositoryTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");
    private static final Instant ZEIT = Instant.parse("2026-12-04T09:00:00Z");
    private UUID dokumentId;
    private UUID markierungId;

    @Inject
    JdbcSteuerMarkierungRepository repository;

    @Inject
    JdbcSteuerDokumente dokumente;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    EntityManager entityManager;

    private ExecutorService worker;

    @BeforeEach
    void mandantenBereitstellen() throws SQLException {
        dokumentId = UUID.randomUUID();
        markierungId = UUID.randomUUID();
        worker = Executors.newSingleThreadExecutor();
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            if (!vorhanden(code)) {
                provisionierung.anlegen(code.wert(), null, null);
            }
        }
        for (MandantCode code : List.of(URINET, ZWEITER)) {
            im(code, () -> {
                entityManager.createNativeQuery("""
                                insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr)
                                values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, 2026)
                                """)
                        .setParameter("id", dokumentId)
                        .setParameter("datum", LocalDate.of(2026, 12, 4))
                        .executeUpdate();
                return null;
            });
        }
        im(URINET, () -> {
            repository.anlegen(markierung("Privat A"));
            return null;
        });
        im(ZWEITER, () -> {
            repository.anlegen(markierung("Privat B"));
            return null;
        });
    }

    @AfterEach
    void workerBeenden() {
        worker.shutdown();
    }

    @Test
    void aktuelleVersionUndAppendOnlyHistorieSindMandantengetrennt() {
        SteuerMarkierung bestaetigt = markierung("Privat A")
                .statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1));
        assertThat(im(URINET, () -> repository.versionAnhaengen(bestaetigt, 1))).isTrue();

        assertThat(im(URINET, () -> repository.aktuelle(markierungId, false))).contains(bestaetigt);
        assertThat(im(URINET, () -> repository.historie(markierungId)))
                .extracting(SteuerMarkierung::status)
                .containsExactly(SteuerMarkierungStatus.VORGESCHLAGEN, SteuerMarkierungStatus.BESTAETIGT);
        assertThat(im(URINET, () -> repository.fuerDokument(dokumentId)))
                .singleElement().extracting(SteuerMarkierung::kategorie).extracting(SteuerKategorie::name)
                .isEqualTo("Privat A");
        assertThat(im(ZWEITER, () -> repository.fuerDokument(dokumentId)))
                .singleElement().extracting(SteuerMarkierung::kategorie).extracting(SteuerKategorie::name)
                .isEqualTo("Privat B");
    }

    @Test
    void dokumentbestaetigungWirdImRichtigenMandantenUndInDerLaufendenTransaktionGelesen() {
        im(URINET, () -> {
            assertThat(dokumente.laden(dokumentId, true)).get()
                    .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                    .isEqualTo(false);
            entityManager.createNativeQuery("update dokument set bestaetigt = now() where id = :id")
                    .setParameter("id", dokumentId).executeUpdate();
            assertThat(dokumente.laden(dokumentId, true)).get()
                    .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                    .isEqualTo(true);
            return null;
        });
        assertThat(im(ZWEITER, () -> dokumente.laden(dokumentId, true))).get()
                .extracting(ch.urinet.archiv.steuer.application.SteuerDokumente.Stand::bestaetigt)
                .isEqualTo(false);
    }

    @Test
    @Tag("req-10.2")
    @Tag("req-11.3")
    void updateDeleteUndTruncateWerdenDurchDatenbankAbgelehnt() throws SQLException {
        String schema = URINET.schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> {
                try (PreparedStatement aendern = verbindung.prepareStatement(
                        "update " + schema + ".steuer_markierung set erstellt_von = 'test' where id = ?")) {
                    aendern.setObject(1, markierungId);
                    aendern.executeUpdate();
                }
            }).isInstanceOf(SQLException.class);
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> {
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + schema + ".steuer_markierung_version where markierung_id = ?")) {
                    loeschen.setObject(1, markierungId);
                    loeschen.executeUpdate();
                }
            }).isInstanceOf(SQLException.class);
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            assertThatThrownBy(() -> verbindung.createStatement()
                    .execute("truncate " + schema + ".steuer_markierung_version"))
                    .isInstanceOf(SQLException.class);
        }
        assertThat(im(URINET, () -> repository.historie(markierungId))).hasSize(1);
    }

    private <T> T im(MandantCode code, Supplier<T> arbeit) {
        try {
            return CompletableFuture.supplyAsync(() -> kontext.mit(code,
                    () -> QuarkusTransaction.requiringNew().call(arbeit::get)), worker)
                    .get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException laufzeit
                    ? laufzeit : new IllegalStateException(e.getCause());
        } catch (InterruptedException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean vorhanden(MandantCode code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code.wert());
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                return ergebnis.next();
            }
        }
    }

    private SteuerMarkierung markierung(String name) {
        return SteuerMarkierung.neu(markierungId, dokumentId, 2026,
                new SteuerKategorie("PRIVAT_A", name, SteuerBereich.PRIVAT, "v1"),
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT);
    }
}
