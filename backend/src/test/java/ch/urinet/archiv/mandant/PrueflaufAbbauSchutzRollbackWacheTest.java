package ch.urinet.archiv.mandant;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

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
class PrueflaufAbbauSchutzRollbackWacheTest {

    @Inject
    AgroalDataSource datenbank;

    @Test
    void rollbackDesPrueflaufschutzesIstNurOhneErgebnisseErlaubt() throws Exception {
        String schema = "rollback_prueflauf_" + UUID.randomUUID().toString().replace("-", "");
        String sql = rollbackWacheSql("db/mandant/changesets/263-prueflauf-ergebnis-schutz.xml");
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
            verbindung.setAutoCommit(false);
            befehl.execute("create schema " + schema);
            befehl.execute("set local search_path to " + schema);
            befehl.execute("create table prueflauf (id integer)");
            befehl.execute("create table prueflauf_abweichung (id integer)");

            assertThatCode(() -> befehl.execute(sql)).doesNotThrowAnyException();
            befehl.execute("insert into prueflauf values (1)");
            var savepoint = verbindung.setSavepoint();
            assertThatThrownBy(() -> befehl.execute(sql)).isInstanceOf(SQLException.class)
                    .hasMessageContaining("Rollback 263 nur ohne gespeicherte Prüflaufergebnisse erlaubt");
            verbindung.rollback(savepoint);
            befehl.execute("delete from prueflauf");
            befehl.execute("insert into prueflauf_abweichung values (1)");
            var abweichungSavepoint = verbindung.setSavepoint();
            assertThatThrownBy(() -> befehl.execute(sql)).isInstanceOf(SQLException.class)
                    .hasMessageContaining("Rollback 263 nur ohne gespeicherte Prüflaufergebnisse erlaubt");
            verbindung.rollback(abweichungSavepoint);
            verbindung.rollback();
        }
    }

    @Test
    void jedesAbbauMerkmalVerhindertDenRollbackAuchEinzeln() throws Exception {
        String schema = "rollback_abbau_" + UUID.randomUUID().toString().replace("-", "");
        String sql = rollbackWacheSql("db/public/changesets/253-mandant-abbau-schutz.xml")
                .replace("public.mandant", schema + ".mandant");
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
            verbindung.setAutoCommit(false);
            befehl.execute("create schema " + schema);
            befehl.execute("create table " + schema + ".mandant (deaktiviert_am timestamptz, "
                    + "vollexport_bestaetigt uuid, abbau_wer text, abbau_grund text, "
                    + "abbau_abgeschlossen boolean not null default false)");
            assertThatCode(() -> befehl.execute(sql)).doesNotThrowAnyException();
            for (String eintrag : new String[] {
                    "(deaktiviert_am) values (clock_timestamp())",
                    "(vollexport_bestaetigt) values ('00000000-0000-0000-0000-000000000001')",
                    "(abbau_wer) values ('probe')",
                    "(abbau_grund) values ('probe')",
                    "(abbau_abgeschlossen) values (true)"
            }) {
                var leer = verbindung.setSavepoint();
                befehl.execute("insert into " + schema + ".mandant " + eintrag);
                var mitEintrag = verbindung.setSavepoint();
                assertThatThrownBy(() -> befehl.execute(sql)).as(eintrag).isInstanceOf(SQLException.class)
                        .hasMessageContaining("Rollback 253 nur ohne gespeicherte Abbau-Angaben erlaubt");
                verbindung.rollback(mitEintrag);
                verbindung.rollback(leer);
            }
            verbindung.rollback();
        }
    }

    @Test
    void rollbackDesAbbauschutzesIstNurOhneAbbauangabenErlaubt() throws Exception {
        String sql = rollbackWacheSql("db/public/changesets/253-mandant-abbau-schutz.xml");
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String code = "b8z8-rb-" + suffix.substring(0, 8);
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
            verbindung.setAutoCommit(false);
            try (var einfuegen = verbindung.prepareStatement("""
                    insert into public.mandant (code, name, schema_name, bucket, aktiv, deaktiviert_am,
                        vollexport_bestaetigt, abbau_wer, abbau_grund)
                    values (?, 'Test', ?, ?, false, clock_timestamp(), ?, 'probe', 'probe')
                    """)) {
                einfuegen.setString(1, code);
                einfuegen.setString(2, "m_" + code.replace('-', '_'));
                einfuegen.setString(3, "b8z8-rb-" + suffix);
                einfuegen.setObject(4, UUID.randomUUID());
                einfuegen.executeUpdate();
            }
            assertThatThrownBy(() -> befehl.execute(sql)).isInstanceOf(SQLException.class)
                    .hasMessageContaining("Rollback 253 nur ohne gespeicherte Abbau-Angaben erlaubt");
            verbindung.rollback();
        }
    }

    private static String rollbackWacheSql(String changeset) throws Exception {
        try (InputStream xml = PrueflaufAbbauSchutzRollbackWacheTest.class.getClassLoader()
                .getResourceAsStream(changeset)) {
            assertThat(xml).as(changeset).isNotNull();
            var dokument = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml);
            Element rollback = (Element) dokument.getElementsByTagName("rollback").item(0);
            return rollback.getElementsByTagName("sql").item(0).getTextContent();
        }
    }
}
