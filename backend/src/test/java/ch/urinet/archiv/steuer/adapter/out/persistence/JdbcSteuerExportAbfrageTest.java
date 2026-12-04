package ch.urinet.archiv.steuer.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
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
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcSteuerExportAbfrageTest {
    private static final MandantCode ERSTER = new MandantCode("urinet");
    private static final MandantCode ZWEITER = new MandantCode("vhf-gsk");
    private static final Instant ZEIT = Instant.parse("2026-01-01T00:00:00Z");

    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject EntityManager em;
    @Inject JdbcSteuerMarkierungRepository markierungen;
    @Inject JdbcSteuerExportAbfrage abfrage;

    @Test
    void aktuelleBestaetigteWerteArchivierterDokumenteSindMandantenUndKategorieGetrennt() throws Exception {
        for (MandantCode code : List.of(ERSTER, ZWEITER)) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement sql = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
                sql.setString(1, code.wert());
                try (ResultSet result = sql.executeQuery()) {
                    if (!result.next()) {
                        provisionierung.anlegen(code.wert(), null, null);
                    }
                }
            }
        }
        UUID dokument = UUID.randomUUID();
        UUID nichtArchiviert = UUID.randomUUID();
        String codeA = "A_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
        String codeB = "B_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT);
        im(ERSTER, () -> {
            dokument(dokument, "ARCHIVIERT");
            dokument(nichtArchiviert, "EINGANGSKORB");
            markieren(dokument, codeA, "12.34", true, SteuerMarkierungStatus.BESTAETIGT, false);
            markieren(dokument, codeA, "0.01", true, SteuerMarkierungStatus.BESTAETIGT, false);
            markieren(dokument, codeB, "9.99", false, SteuerMarkierungStatus.BESTAETIGT, false);
            markieren(dokument, codeA, "100.00", false, SteuerMarkierungStatus.VORGESCHLAGEN, false);
            markieren(dokument, codeA, "200.00", false, SteuerMarkierungStatus.ABGELEHNT, false);
            markieren(dokument, codeA, "300.00", false, SteuerMarkierungStatus.BESTAETIGT, true);
            markieren(nichtArchiviert, codeA, "400.00",
                    false, SteuerMarkierungStatus.BESTAETIGT, false);
            return null;
        });
        im(ZWEITER, () -> {
            dokument(dokument, "ARCHIVIERT");
            markieren(dokument, codeA, "42.00", false, SteuerMarkierungStatus.BESTAETIGT, false);
            return null;
        });

        List<SteuerExportZeile> erster = im(ERSTER, () -> abfrage.laden(2026, codeA));
        assertThat(erster).hasSize(2).extracting(SteuerExportZeile::betrag)
                .containsExactlyInAnyOrder(new BigDecimal("12.34"), new BigDecimal("0.01"));
        assertThat(erster).allSatisfy(z -> {
            assertThat(z.teilbetrag()).isTrue();
            assertThat(z.begruendung()).isEqualTo("Synthetische Teilposition");
            assertThat(z.partner()).isEqualTo("Testpartner");
        });
        assertThat(im(ERSTER, () -> abfrage.laden(2026, null))).filteredOn(z -> z.dokumentId().equals(dokument))
                .hasSize(3);
        assertThat(im(ERSTER, () -> abfrage.laden(2025, codeA))).isEmpty();
        assertThat(im(ZWEITER, () -> abfrage.laden(2026, codeA)))
                .extracting(SteuerExportZeile::betrag).containsExactly(new BigDecimal("42.00"));
    }

    private void dokument(UUID id, String status) {
        em.createNativeQuery("""
                insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, partner_name)
                values (:id, 'GENERATOR', 'test', :status, :datum, 2026, 'Testpartner')
                """).setParameter("id", id).setParameter("status", status)
                .setParameter("datum", LocalDate.of(2026, 1, 1)).executeUpdate();
    }

    private void markieren(UUID dokument, String code, String betrag, boolean teilbetrag,
                           SteuerMarkierungStatus status, boolean geaendert) {
        SteuerMarkierung neu = SteuerMarkierung.neu(UUID.randomUUID(), dokument, 2026,
                new SteuerKategorie(code, "Kategorie " + code, SteuerBereich.PRIVAT, "test"),
                new BigDecimal(betrag), "CHF", SteuerBetragQuelle.DOKUMENT, teilbetrag,
                teilbetrag ? "Synthetische Teilposition" : null, "test", ZEIT);
        markierungen.anlegen(neu);
        if (status != SteuerMarkierungStatus.VORGESCHLAGEN) {
            SteuerMarkierung aktuell = neu.statusSetzen(status, "test", ZEIT.plusSeconds(1));
            markierungen.versionAnhaengen(aktuell, 1);
            if (geaendert) {
                markierungen.versionAnhaengen(aktuell.aendern(2026, aktuell.kategorie(), aktuell.betrag(), "CHF",
                        SteuerBetragQuelle.DOKUMENT, false, "Korrektur", "test", ZEIT.plusSeconds(2)), 2);
            }
        }
    }

    private <T> T im(MandantCode code, Supplier<T> arbeit) throws Exception {
        return CompletableFuture.supplyAsync(() -> kontext.mit(code,
                () -> QuarkusTransaction.requiringNew().call(arbeit::get))).get(1, TimeUnit.MINUTES);
    }
}
