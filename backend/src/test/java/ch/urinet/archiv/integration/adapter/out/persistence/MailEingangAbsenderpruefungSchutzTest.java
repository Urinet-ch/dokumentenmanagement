package ch.urinet.archiv.integration.adapter.out.persistence;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class MailEingangAbsenderpruefungSchutzTest {

    private static final String SCHUTZ = "db/mandant/changesets/194-mail-eingang-herkunftsschutz.xml";
    private static final String ROLLBACK_193 = "db/mandant/changesets/193-mail-eingang-absenderpruefung.xml";

    @Inject AgroalDataSource datenbank;

    @Test
    void mailStatusUndDokumenteBleibenAenderbarAberHerkunftsnachweisNicht() throws Exception {
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                schemaAnlegen(befehl);
                befehl.execute("""
                        create table mail_eingang (
                            status text not null,
                            dokument_ids text[] not null default array[]::text[],
                            absender_bestaetigt boolean not null default false,
                            absender_pruefung_grund text not null default 'NICHT_ERMITTELT',
                            authserv_id text,
                            dmarc_ergebnis text not null default 'NICHT_ERMITTELT'
                        )
                        """);
                befehl.execute(sql(SCHUTZ, 0));
                befehl.execute(sql(SCHUTZ, 1));
                befehl.execute("insert into mail_eingang (status) values ('QUARANTAENE')");
                assertThatCode(() -> befehl.executeUpdate(
                        "update mail_eingang set status = 'ERFASST', dokument_ids = array['synthetisch']"))
                        .doesNotThrowAnyException();

                for (String update : new String[] {
                        "update mail_eingang set absender_bestaetigt = true",
                        "update mail_eingang set absender_pruefung_grund = 'DMARC_NICHT_PASS'",
                        "update mail_eingang set authserv_id = 'mail-auth'",
                        "update mail_eingang set dmarc_ergebnis = 'FAIL'"
                }) {
                    befehl.execute("savepoint nachweis_update");
                    assertThatThrownBy(() -> befehl.executeUpdate(update))
                            .isInstanceOf(SQLException.class)
                            .hasMessageContaining("Herkunftsnachweis ist unveränderlich");
                    befehl.execute("rollback to savepoint nachweis_update");
                }
            } finally {
                verbindung.rollback();
            }
        }
    }

    @Test
    void rollback193WacheErlaubtLeereNachweiseUndVerhindertDerenVerlust() throws Exception {
        rollbackWachePruefen(ROLLBACK_193);
    }

    @Test
    void rollback193WacheVerhindertDasEntfernenDesHerkunftsschutzesBeiNachweisen() throws Exception {
        rollbackWachePruefen(SCHUTZ);
    }

    private void rollbackWachePruefen(String changelog) throws Exception {
        String wache = rollbackSql(changelog);
        assertThat(wache).contains("raise exception");
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                schemaAnlegen(befehl);
                befehl.execute("""
                        create table mail_eingang (
                            absender_bestaetigt boolean not null default false,
                            absender_pruefung_grund text not null default 'NICHT_ERMITTELT',
                            authserv_id text,
                            dmarc_ergebnis text not null default 'NICHT_ERMITTELT'
                        )
                        """);
                befehl.execute("insert into mail_eingang default values");
                assertThatCode(() -> befehl.execute(wache)).doesNotThrowAnyException();
                befehl.execute("""
                        insert into mail_eingang
                            (absender_pruefung_grund, dmarc_ergebnis)
                        values ('DMARC_NICHT_PASS', 'FAIL')
                        """);
                befehl.execute("savepoint rollback_mit_nachweis");
                assertThatThrownBy(() -> befehl.execute(wache))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("würde Herkunftsnachweise verlieren");
                befehl.execute("rollback to savepoint rollback_mit_nachweis");
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static void schemaAnlegen(Statement befehl) throws SQLException {
        String schema = "mail_nachweis_" + UUID.randomUUID().toString().replace("-", "");
        befehl.execute("create schema " + schema);
        befehl.execute("set local search_path to " + schema);
    }

    private static String sql(String resource, int index) throws Exception {
        NodeList sqls = changelog(resource).getElementsByTagName("sql");
        assertThat(index).isLessThan(sqls.getLength());
        return sqls.item(index).getTextContent();
    }

    private static String rollbackSql(String resource) throws Exception {
        Element rollback = (Element) changelog(resource).getElementsByTagName("rollback").item(0);
        assertThat(rollback).isNotNull();
        return rollback.getElementsByTagName("sql").item(0).getTextContent();
    }

    private static org.w3c.dom.Document changelog(String resource) throws Exception {
        try (InputStream xml = MailEingangAbsenderpruefungSchutzTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            assertThat(xml).as(resource).isNotNull();
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
        }
    }
}
