package ch.urinet.archiv.mandant;

import ch.urinet.archiv.mandant.application.MandantDatenbank;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifiziert den migrierten Triggerbestand; bestehende Zeilen-Verhaltensnachweise bleiben bei ihren Fachtests.
 *
 * @see MandantEigentuemerTest#alleNurEinfuegenTabellenSindGeschuetzt()
 * @see MandantEigentuemerTest#zugriffProtokollNurEinfuegen()
 * @see MandantEigentuemerTest#dokumentVersionNurEinfuegen()
 * @see MandantEigentuemerTest#benutzerVerzeichnisNurEinfuegen()
 * @see MandantEigentuemerTest#archivierteDokumenteBleibenNachStatuswechselGeschuetzt()
 * @see MandantEigentuemerTest#sicherungsexportNurEinfuegen()
 * @see ch.urinet.archiv.dokument.DokumentArchivLoeschschutzTest
 * @see ch.urinet.archiv.integration.adapter.out.persistence.MailEingangAbsenderpruefungSchutzTest#mailStatusUndDokumenteBleibenAenderbarAberHerkunftsnachweisNicht()
 * @see ch.urinet.archiv.wissen.WissenDatenmodellSchritte#appendOnly()
 * @see ch.urinet.archiv.protokoll.adapter.out.persistence.ManifestZustaendigTest
 * @see ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerMarkierungRepositoryTest
 * @see ch.urinet.archiv.ki.adapter.out.persistence.KiProbelaufMigrationTest
 */
@QuarkusTest
@Tag("spec-13")
@Tag("req-5.2")
class LoeschschutzTriggerAbdeckungTest {

    private static final List<SchutzTrigger> MANDANT_TRIGGER = List.of(
            trigger("benutzer_verzeichnis", "benutzer_verzeichnis_nur_einfuegen",
                    "benutzer_verzeichnis_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("benutzer_verzeichnis", "benutzer_verzeichnis_kein_truncate",
                    "benutzer_verzeichnis_nur_einfuegen", "TRUNCATE"),
            trigger("dokument", "dokument_archiviert_nicht_loeschen",
                    "dokument_archiviert_nicht_loeschen", "DELETE"),
            trigger("dokument", "dokument_archiviert_kein_truncate",
                    "dokument_archiviert_nicht_loeschen", "TRUNCATE"),
            trigger("dokument", "dokument_archiviert_zeit_schuetzen",
                    "dokument_archiviert_zeit_schuetzen", "UPDATE"),
            trigger("dokument_beziehung", "dokument_beziehung_nur_einfuegen",
                    "dokument_beziehung_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("dokument_beziehung", "dokument_beziehung_kein_truncate",
                    "dokument_beziehung_nur_einfuegen", "TRUNCATE"),
            trigger("dokument_version", "dokument_version_nur_einfuegen",
                    "dokument_version_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("dokument_version", "dokument_version_kein_truncate",
                    "dokument_version_nur_einfuegen", "TRUNCATE"),
            trigger("ki_probelauf_annahme", "ki_probelauf_annahme_nur_einfuegen",
                    "ki_probelauf_annahme_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("ki_probelauf_annahme", "ki_probelauf_annahme_kein_truncate",
                    "ki_probelauf_annahme_nur_einfuegen", "TRUNCATE"),
            trigger("konfiguration_version", "konfiguration_version_nur_einfuegen",
                    "konfiguration_version_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("konfiguration_version", "konfiguration_version_kein_truncate",
                    "konfiguration_version_nur_einfuegen", "TRUNCATE"),
            trigger("mail_eingang", "mail_eingang_herkunft_immutable",
                    "mail_eingang_herkunft_immutable", "UPDATE"),
            trigger("manifest", "manifest_nur_einfuegen", "manifest_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("manifest", "manifest_kein_truncate", "manifest_nur_einfuegen", "TRUNCATE"),
            trigger("manifest_zeitstempel", "manifest_zeitstempel_nur_einfuegen",
                    "manifest_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("manifest_zeitstempel", "manifest_zeitstempel_kein_truncate",
                    "manifest_nur_einfuegen", "TRUNCATE"),
            trigger("protokoll_blatt", "protokoll_blatt_nur_einfuegen",
                    "manifest_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("protokoll_blatt", "protokoll_blatt_kein_truncate",
                    "manifest_nur_einfuegen", "TRUNCATE"),
            trigger("prueflauf", "prueflauf_ergebnis_schuetzen", "prueflauf_ergebnis_schuetzen",
                    "UPDATE", "DELETE"),
            trigger("prueflauf", "prueflauf_kein_truncate", "prueflauf_ergebnis_schuetzen", "TRUNCATE"),
            trigger("prueflauf_abweichung", "prueflauf_abweichung_nur_einfuegen",
                    "prueflauf_abweichung_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("prueflauf_abweichung", "prueflauf_abweichung_kein_truncate",
                    "prueflauf_abweichung_nur_einfuegen", "TRUNCATE"),
            trigger("steuer_jahresfreigabe", "steuer_jahresfreigabe_nur_einfuegen",
                    "steuer_jahresfreigabe_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("steuer_jahresfreigabe", "steuer_jahresfreigabe_kein_truncate",
                    "steuer_jahresfreigabe_nur_einfuegen", "TRUNCATE"),
            trigger("steuer_markierung", "steuer_markierung_immutable_trg",
                    "steuer_markierung_immutable", "UPDATE", "DELETE"),
            trigger("steuer_markierung", "steuer_markierung_truncate_immutable_trg",
                    "steuer_markierung_immutable", "TRUNCATE"),
            trigger("steuer_markierung_version", "steuer_markierung_version_immutable_trg",
                    "steuer_markierung_immutable", "UPDATE", "DELETE"),
            trigger("steuer_markierung_version", "steuer_markierung_version_truncate_immutable_trg",
                    "steuer_markierung_immutable", "TRUNCATE"),
            trigger("steuer_nachlauf_korrektur", "steuer_nachlauf_korrektur_immutable_trg",
                    "steuer_nachlauf_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("steuer_nachlauf_korrektur", "steuer_nachlauf_korrektur_truncate_immutable_trg",
                    "steuer_nachlauf_nur_einfuegen", "TRUNCATE"),
            trigger("steuer_nachlauf_vorschlag", "steuer_nachlauf_vorschlag_immutable_trg",
                    "steuer_nachlauf_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("steuer_nachlauf_vorschlag", "steuer_nachlauf_vorschlag_truncate_immutable_trg",
                    "steuer_nachlauf_nur_einfuegen", "TRUNCATE"),
            trigger("wissens_log", "wissens_log_nur_einfuegen", "wissen_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("wissens_log", "wissens_log_kein_truncate", "wissen_nur_einfuegen", "TRUNCATE"),
            trigger("wissensseite_version", "wissensseite_version_nur_einfuegen",
                    "wissen_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("wissensseite_version", "wissensseite_version_kein_truncate", "wissen_nur_einfuegen",
                    "TRUNCATE"),
            trigger("wissensseite_version_dokument", "wissensseite_version_dokument_nur_einfuegen",
                    "wissen_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("wissensseite_version_dokument", "wissensseite_version_dokument_kein_truncate",
                    "wissen_nur_einfuegen", "TRUNCATE"),
            trigger("zugriff_protokoll", "zugriff_protokoll_nur_einfuegen",
                    "zugriff_protokoll_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("zugriff_protokoll", "zugriff_protokoll_kein_truncate",
                    "zugriff_protokoll_nur_einfuegen", "TRUNCATE"));

    private static final List<SchutzTrigger> PUBLIC_TRIGGER = List.of(
            trigger("mandant", "mandant_abbau_angaben_schuetzen",
                    "mandant_abbau_angaben_schuetzen", "UPDATE", "DELETE"),
            trigger("mandant", "mandant_abbau_angaben_kein_truncate",
                    "mandant_abbau_angaben_schuetzen", "TRUNCATE"),
            trigger("mail_absender", "mail_absender_hoechstens_20_trg",
                    "mail_absender_hoechstens_20", "INSERT", "UPDATE"),
            trigger("sicherung_export", "sicherung_export_nur_aendern",
                    "sicherung_export_nur_einfuegen", "UPDATE", "DELETE"),
            trigger("sicherung_export", "sicherung_export_nicht_leeren",
                    "sicherung_export_nur_einfuegen", "TRUNCATE"));

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantDatenbank mandantDatenbank;

    @Test
    void triggerbestandEntsprichtInBeidenMandantenUndPublicDemKatalog() throws Exception {
        List<String> schemas = List.of(
                "m_loeschschutz_a_" + UUID.randomUUID().toString().replace("-", ""),
                "m_loeschschutz_b_" + UUID.randomUUID().toString().replace("-", ""));
        try {
            schemas.forEach(mandantDatenbank::schemaAnlegen);
            try (Connection verbindung = datenbank.getConnection()) {
                for (String schema : schemas) {
                    assertThat(katalog(verbindung, schema)).as("Löschschutz-Trigger in " + schema)
                            .containsExactlyInAnyOrderElementsOf(MANDANT_TRIGGER);
                }
                assertThat(katalog(verbindung, "public")).as("Löschschutz-Trigger in public")
                        .containsExactlyInAnyOrderElementsOf(PUBLIC_TRIGGER);
            }
        } finally {
            for (String schema : schemas) {
                try (Connection verbindung = datenbank.getConnection();
                        Statement befehl = verbindung.createStatement()) {
                    befehl.execute("drop schema if exists " + schema + " cascade");
                }
            }
        }
    }

    @Test
    void truncateWirdDurchAlleUnbedingtenSchutzTriggerAbgelehnt() throws Exception {
        List<String> schemas = List.of(
                "m_loeschschutz_truncate_a_" + UUID.randomUUID().toString().replace("-", ""),
                "m_loeschschutz_truncate_b_" + UUID.randomUUID().toString().replace("-", ""));
        try {
            schemas.forEach(mandantDatenbank::schemaAnlegen);
            try (Connection verbindung = datenbank.getConnection()) {
                verbindung.setAutoCommit(false);
                try (Statement befehl = verbindung.createStatement()) {
                    for (String schema : schemas) {
                        for (SchutzTrigger trigger : MANDANT_TRIGGER) {
                            if (trigger.operationen().contains("TRUNCATE")) {
                                pruefeTruncate(verbindung, befehl, schema, trigger.tabelle(),
                                        !trigger.tabelle().equals("dokument"));
                            }
                        }
                        pruefeTruncate(verbindung, befehl, schema, "mail_eingang", false);
                    }
                    assertVerweigert(verbindung, befehl, "truncate table public.sicherung_export");
                } finally {
                    verbindung.rollback();
                }
            }
        } finally {
            for (String schema : schemas) {
                try (Connection verbindung = datenbank.getConnection();
                        Statement befehl = verbindung.createStatement()) {
                    befehl.execute("drop schema if exists " + schema + " cascade");
                }
            }
        }
    }

    @Test
    void prueflaufErgebnisseSindNachAbschlussUnveraenderlich() throws Exception {
        String schema = "m_prueflauf_schutz_" + UUID.randomUUID().toString().replace("-", "");
        mandantDatenbank.schemaAnlegen(schema);
        UUID lauf = UUID.randomUUID();
        try {
            try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
                verbindung.setAutoCommit(false);
                befehl.execute("insert into " + schema + ".prueflauf (id, stufe) values ('" + lauf + "', 'A')");
                befehl.execute("update " + schema + ".prueflauf set teil = 1, phase = 'ARCHIV_VERSIONEN' where id = '"
                        + lauf + "'");
                befehl.execute("insert into " + schema
                        + ".prueflauf_abweichung (lauf_id, art, s3_schluessel) values ('" + lauf
                        + "', 'PRUEFFEHLER', 'archiv/probe')");

                for (String sql : List.of(
                        "update " + schema + ".prueflauf_abweichung set art = 'PRUEFSUMME' where lauf_id = '" + lauf + "'",
                        "delete from " + schema + ".prueflauf_abweichung where lauf_id = '" + lauf + "'",
                        "truncate table " + schema + ".prueflauf_abweichung")) {
                    assertVerweigert(verbindung, befehl, sql);
                }

                befehl.execute("update " + schema
                        + ".prueflauf set phase = 'ABGESCHLOSSEN', beendet = clock_timestamp() where id = '" + lauf + "'");
                for (String sql : List.of(
                        "update " + schema + ".prueflauf set phase = 'DATEIEN', beendet = null where id = '" + lauf + "'",
                        "delete from " + schema + ".prueflauf where id = '" + lauf + "'",
                        "truncate table " + schema + ".prueflauf cascade")) {
                    assertVerweigert(verbindung, befehl, sql);
                }
                try (ResultSet ergebnis = befehl.executeQuery(
                        "select phase from " + schema + ".prueflauf where id = '" + lauf + "'")) {
                    assertThat(ergebnis.next()).isTrue();
                    assertThat(ergebnis.getString(1)).isEqualTo("ABGESCHLOSSEN");
                }
                verbindung.rollback();
            }
        } finally {
            try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
                befehl.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }

    @Test
    void abbauAngabenBleibenNachDeaktivierungGeschuetzt() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String code = "b8z8-" + suffix.substring(0, 12);
        String schema = "m_" + code.replace('-', '_');
        String bucket = "b8z8-" + suffix;
        UUID export = UUID.randomUUID();
        try (Connection verbindung = datenbank.getConnection(); Statement befehl = verbindung.createStatement()) {
            verbindung.setAutoCommit(false);
            try (PreparedStatement mandant = verbindung.prepareStatement("""
                    insert into public.mandant (code, name, schema_name, bucket)
                    values (?, 'Test', ?, ?)
                    """)) {
                mandant.setString(1, code);
                mandant.setString(2, schema);
                mandant.setString(3, bucket);
                mandant.executeUpdate();
            }
            befehl.execute("update public.mandant set aktiv = false, deaktiviert_am = clock_timestamp(), "
                    + "vollexport_bestaetigt = '" + export + "', abbau_wer = 'probe', abbau_grund = 'probe' "
                    + "where code = '" + code + "'");

            for (String sql : List.of(
                    "update public.mandant set abbau_wer = 'anders' where code = '" + code + "'",
                    "update public.mandant set abbau_grund = 'anders' where code = '" + code + "'",
                    "update public.mandant set deaktiviert_am = null where code = '" + code + "'",
                    "delete from public.mandant where code = '" + code + "'",
                    "truncate table public.mandant cascade")) {
                assertVerweigert(verbindung, befehl, sql);
            }

            befehl.execute("update public.mandant set abbau_abgeschlossen = true where code = '" + code + "'");
            assertVerweigert(verbindung, befehl,
                    "update public.mandant set abbau_abgeschlossen = false where code = '" + code + "'");
            try (ResultSet ergebnis = befehl.executeQuery(
                    "select abbau_wer from public.mandant where code = '" + code + "'")) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getString(1)).isEqualTo("probe");
            }
            verbindung.rollback();
        }
    }

    @Test
    void mailAbsenderGrenzeVerweigertNurUngueltigeEintraegeUndRollbackEntferntTestdaten() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String mandantA = "b8z14a" + suffix;
        String mandantB = "b8z14b" + suffix;
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (PreparedStatement mandant = verbindung.prepareStatement("""
                    insert into public.mandant (code, name, schema_name, bucket)
                    values (?, 'Test', ?, ?)
                    """);
                    PreparedStatement absender = verbindung.prepareStatement("""
                            insert into public.mail_absender (mandant_code, adresse) values (?, ?)
                            """);
                    Statement befehl = verbindung.createStatement()) {
                registriereMandant(mandant, mandantA, "m_" + mandantA, "b8z14a-" + suffix);
                registriereMandant(mandant, mandantB, "m_" + mandantB, "b8z14b-" + suffix);

                fuegeAbsenderEin(absender, mandantA, "verschiebbar@example.invalid");
                befehl.executeUpdate("update public.mail_absender set mandant_code = '" + mandantB
                        + "' where adresse = 'verschiebbar@example.invalid'");
                for (int i = 0; i < 19; i++) {
                    fuegeAbsenderEin(absender, mandantB, "ziel-" + i + "@example.invalid");
                }
                fuegeAbsenderEin(absender, mandantA, "zu-viel@example.invalid");

                Savepoint vorGrenzpruefung = verbindung.setSavepoint();
                assertThatThrownBy(() -> befehl.executeUpdate("insert into public.mail_absender "
                        + "(mandant_code, adresse) values ('" + mandantB + "', 'limit@example.invalid')"))
                        .isInstanceOf(SQLException.class)
                        .satisfies(LoeschschutzTriggerAbdeckungTest::istTriggerAblehnung);
                verbindung.rollback(vorGrenzpruefung);

                Savepoint vorUngueltigerAenderung = verbindung.setSavepoint();
                assertThatThrownBy(() -> befehl.executeUpdate("update public.mail_absender set mandant_code = '"
                        + mandantB + "' where adresse = 'zu-viel@example.invalid'"))
                        .isInstanceOf(SQLException.class)
                        .satisfies(LoeschschutzTriggerAbdeckungTest::istTriggerAblehnung);
                verbindung.rollback(vorUngueltigerAenderung);

                befehl.execute("truncate table public.mail_absender");
            } finally {
                verbindung.rollback();
            }
        }
    }

    private static void registriereMandant(PreparedStatement insert, String code, String schema, String bucket)
            throws SQLException {
        insert.setString(1, code);
        insert.setString(2, schema);
        insert.setString(3, bucket);
        insert.executeUpdate();
    }

    private static void fuegeAbsenderEin(PreparedStatement insert, String code, String adresse) throws SQLException {
        insert.setString(1, code);
        insert.setString(2, adresse);
        insert.executeUpdate();
    }

    private static void assertVerweigert(Connection verbindung, Statement befehl, String sql) throws SQLException {
        Savepoint vorher = verbindung.setSavepoint();
        assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                .satisfies(LoeschschutzTriggerAbdeckungTest::istTriggerAblehnung);
        verbindung.rollback(vorher);
    }

    private static void pruefeTruncate(Connection verbindung, Statement befehl, String schema, String tabelle,
            boolean mussAbgelehntWerden) throws SQLException {
        triggersAusserAufTabelle(verbindung, schema, tabelle, false);
        try {
            String sql = "truncate table " + schema + "." + tabelle + " cascade";
            if (mussAbgelehntWerden) {
                assertVerweigert(verbindung, befehl, sql);
            } else {
                befehl.execute(sql);
            }
        } finally {
            triggersAusserAufTabelle(verbindung, schema, tabelle, true);
        }
    }

    private static void triggersAusserAufTabelle(Connection verbindung, String schema, String ausnahme,
            boolean aktivieren) throws SQLException {
        try (PreparedStatement abfrage = verbindung.prepareStatement("""
                select c.relname
                  from pg_class c
                  join pg_namespace n on n.oid = c.relnamespace
                 where n.nspname = ? and c.relkind in ('r', 'p')
                """)) {
            abfrage.setString(1, schema);
            try (ResultSet ergebnis = abfrage.executeQuery(); Statement befehl = verbindung.createStatement()) {
                while (ergebnis.next()) {
                    String tabelle = ergebnis.getString(1);
                    if (!tabelle.equals(ausnahme)) {
                        befehl.execute("alter table " + ident(schema) + "." + ident(tabelle)
                                + (aktivieren ? " enable" : " disable") + " trigger user");
                    }
                }
            }
        }
    }

    private static void istTriggerAblehnung(Throwable fehler) {
        assertThat(((SQLException) fehler).getSQLState()).isIn("42501", "P0001");
    }

    private static String ident(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private static List<SchutzTrigger> katalog(Connection verbindung, String schema) throws SQLException {
        // Erfasst werden nur Triggerfunktionen mit RAISE EXCEPTION; stilles Verwerfen fällt nicht in diese Abdeckung.
        String sql = """
                select c.relname, t.tgname, p.proname,
                       concat_ws(',',
                           case when (t.tgtype & 4) <> 0 then 'INSERT' end,
                           case when (t.tgtype & 16) <> 0 then 'UPDATE' end,
                           case when (t.tgtype & 8) <> 0 then 'DELETE' end,
                           case when (t.tgtype & 32) <> 0 then 'TRUNCATE' end)
                  from pg_trigger t
                  join pg_class c on c.oid = t.tgrelid
                  join pg_namespace n on n.oid = c.relnamespace
                  join pg_proc p on p.oid = t.tgfoid
                 where not t.tgisinternal
                   and n.nspname = ?
                   and (t.tgtype & (4 | 8 | 16 | 32)) <> 0
                   and p.prosrc ~* 'raise[[:space:]]+exception'
                 order by c.relname, t.tgname
                """;
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, schema);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                List<SchutzTrigger> trigger = new ArrayList<>();
                while (ergebnis.next()) {
                    trigger.add(new SchutzTrigger(ergebnis.getString(1), ergebnis.getString(2),
                            ergebnis.getString(3), List.of(ergebnis.getString(4).split(","))));
                }
                return trigger;
            }
        }
    }

    private static SchutzTrigger trigger(String tabelle, String name, String funktion, String... operationen) {
        return new SchutzTrigger(tabelle, name, funktion, List.of(operationen));
    }

    private record SchutzTrigger(String tabelle, String name, String funktion, List<String> operationen) {
    }
}
