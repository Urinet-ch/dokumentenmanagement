package ch.urinet.archiv.mandant;

import ch.urinet.archiv.mandant.adapter.in.kommando.MandantKommando;
import ch.urinet.archiv.mandant.application.MandantAbbauRegister;
import ch.urinet.archiv.mandant.application.MandantDatenbank;
import ch.urinet.archiv.mandant.application.MandantMigration;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.domain.MandantVerwaltungsrollen;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Prod-Pfad der DB-Rollen (Req 1.7, design.md «Secrets und Konfiguration»): Liquibase und Provisionierung mit
 * {@code archiv_owner} über eine eigene Verbindung, die App mit {@code archiv_app} nur mit DML-Rechten.
 */
@Tag("start-4")
@QuarkusTest
@TestProfile(MandantEigentuemerTest.ProdRollen.class)
class MandantEigentuemerTest {

    private static final List<String> DML = List.of("SELECT", "INSERT", "UPDATE", "DELETE");
    // Bewusst getrennte Soll-Liste: Steuer-Tabellen mit Sperren behalten UPDATE trotz Append-only-Triggern.
    private static final List<String> NUR_EINFUEGEN_MANDANT = List.of("zugriff_protokoll", "dokument_version",
            "benutzer_verzeichnis", "manifest", "manifest_zeitstempel", "protokoll_blatt",
            "konfiguration_version", "wissensseite_version", "wissensseite_version_dokument", "wissens_log",
            "steuer_nachlauf_vorschlag", "steuer_nachlauf_korrektur", "dokument_beziehung", "ki_probelauf_annahme",
            "prueflauf_abweichung");
    private static final List<String> KEIN_DELETE_TRUNCATE = List.of("steuer_jahresfreigabe", "steuer_markierung",
            "steuer_markierung_version", "prueflauf");

    public static class ProdRollen implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.ofEntries(
                    // für MigrationBeimStartTest (gleiches Profil, ein Quarkus-Start): Mandant mit leerem Schema vor
                    // dem Migrationslauf beim Start; die Tests hier verwenden eigene Mandanten-Codes
                    Map.entry("archiv.test.start-mandant", "probe-start"),
                    Map.entry("quarkus.datasource.devservices.init-script-path", "db-test/rollen.sql"),
                    Map.entry("archiv.rolle", "migration"),
                    Map.entry("quarkus.datasource.devservices.username", "quarkus"),
                    Map.entry("quarkus.datasource.devservices.password", "dev-nur-test"),
                    Map.entry("quarkus.datasource.username", "archiv_app"),
                    Map.entry("quarkus.datasource.password", "app-nur-test"),
                    Map.entry("quarkus.liquibase.username", "archiv_owner"),
                    Map.entry("quarkus.liquibase.password", "owner-nur-test"));
        }
    }

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    AgroalDataSource laufzeitDatenquelle;

    @Inject
    MandantDatenbank datenbank;

    @Inject
    MandantMigration migration;

    @Inject
    MandantKommando kommando;

    @Inject
    MandantRegister register;

    @Inject
    MandantAbbauRegister abbauRegister;

    @Test
    void bestehendesInsertRechtAufAuftragAlarmWirdEntzogen() throws SQLException {
        try (Connection owner = verbinden("archiv_owner", "owner-nur-test"); Statement befehl = owner.createStatement()) {
            befehl.execute("grant insert on public.auftrag_alarm to archiv_app");
        }
        try {
            datenbank.gemeinsamesSchemaBerechtigen();
            try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
                assertThat(wahr(befehl, "has_table_privilege('public.auftrag_alarm', 'INSERT')")).isFalse();
                assertThat(wahr(befehl, "has_table_privilege('public.auftrag_alarm_takt', 'INSERT')")).isTrue();
            }
        } finally {
            datenbank.gemeinsamesSchemaBerechtigen();
        }
    }

    @Test
    void laufzeitDatenquelleVerwendetAppRolle() throws SQLException {
        try (Connection verbindung = laufzeitDatenquelle.getConnection();
             Statement befehl = verbindung.createStatement();
             ResultSet nutzer = befehl.executeQuery("select current_user")) {
            assertThat(nutzer.next()).isTrue();
            assertThat(nutzer.getString(1)).isEqualTo("archiv_app");
        }
        datenbank.migrationenPruefen("public");
    }

    @Test
    void migrationenVerwendenEigentuemerrolle() throws SQLException {
        datenbank.schemaAnlegen("m_probe_migration");
        datenbank.migrationenPruefen("m_probe_migration");
        try (Connection verbindung = laufzeitDatenquelle.getConnection();
             Statement befehl = verbindung.createStatement();
             ResultSet eigentuemer = befehl.executeQuery("select tableowner from pg_tables "
                     + "where schemaname = 'm_probe_migration' and tablename = 'databasechangelog'")) {
            assertThat(eigentuemer.next()).isTrue();
            assertThat(eigentuemer.getString(1)).isEqualTo("archiv_owner");
        }
    }

    @Test
    void expliziteVerwaltungsrollenWerdenImRegisterGespeichert() throws SQLException {
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(List.of("anlegen", "probe-adminrollen", "--rollen", "geschaeftsstelle,inhaber"),
                new PrintStream(ausgabe, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8)))
                .as(fehler.toString(StandardCharsets.UTF_8)).isZero();
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wert(befehl, "select array_to_string(verwaltung_rollen, ',') from public.mandant "
                    + "where code = 'probe-adminrollen'")).isEqualTo("geschaeftsstelle,inhaber");
        }
    }

    @Test
    void fortsetzungErhaeltDenRollensatzUndWeistAbweichungenAb() {
        String praefix = ConfigProvider.getConfig().getValue("archiv.ablage.bucket-praefix", String.class);
        for (String code : List.of("probe-gj", "probe-fortsetzen")) {
            var mandant = new MandantCode(code);
            var rollen = new MandantVerwaltungsrollen(List.of("geschaeftsstelle", "inhaber"));
            register.eintragen(new Mandant(mandant, code, mandant.schema(), mandant.bucket(praefix),
                    new Geschaeftsjahresende("12-31"), false, rollen));
            var ausgabe = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            var aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
            var fehl = new PrintStream(fehler, true, StandardCharsets.UTF_8);
            assertThat(kommando.ausfuehren(List.of("anlegen", code, "--rollen", "mitarbeiter"), aus, fehl))
                    .isEqualTo(1);
            assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("MANDANT_EXISTIERT");
            var aufruf = code.equals("probe-gj") ? List.of("anlegen", code)
                    : List.of("anlegen", code, "--rollen", "inhaber,geschaeftsstelle");
            assertThat(kommando.ausfuehren(aufruf, aus, fehl))
                    .as(fehler.toString(StandardCharsets.UTF_8)).isZero();
            assertThat(register.aktive()).filteredOn(eintrag -> eintrag.code().equals(mandant))
                    .singleElement().extracting(Mandant::verwaltungsrollen).isEqualTo(rollen);
        }
    }

    @Test
    void appRolleNurDml() throws SQLException {
        provisionierung.anlegen("probe-eigner", null, null);
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            for (String recht : DML) {
                assertThat(wahr(befehl, "has_table_privilege('m_probe_eigner.dokumentart', '" + recht + "')")).as(recht).isTrue();
                for (String tabelle : List.of("databasechangelog", "databasechangeloglock")) {
                    assertThat(wahr(befehl, "has_table_privilege('m_probe_eigner." + tabelle + "', '" + recht + "')"))
                            .as(tabelle + " " + recht)
                            .isEqualTo(tabelle.equals("databasechangelog") && recht.equals("SELECT"));
                }

                assertThat(wahr(befehl, "has_table_privilege('public.mandant', '" + recht + "')"))
                        .as("public.mandant " + recht).isEqualTo(recht.equals("SELECT"));
                assertThat(wahr(befehl, "has_table_privilege('public.databasechangelog', '" + recht + "')"))
                        .as("public.databasechangelog " + recht)
                        .isEqualTo(recht.equals("SELECT"));
                for (String tabelle : List.of("auftrag", "api_client", "verwaltung_vorgang")) {
                    assertThat(wahr(befehl, "has_table_privilege('public." + tabelle + "', '" + recht + "')"))
                            .as("public." + tabelle + " " + recht).isTrue();
                }
                assertThat(wahr(befehl, "has_table_privilege('public.auftrag_alarm', '" + recht + "')"))
                        .as("public.auftrag_alarm " + recht).isEqualTo(!recht.equals("INSERT"));
                assertThat(wahr(befehl, "has_table_privilege('public.auftrag_alarm_takt', '" + recht + "')"))
                        .as("public.auftrag_alarm_takt " + recht).isEqualTo(!recht.equals("DELETE"));
                assertThat(wahr(befehl, "has_table_privilege('public.benutzername_sperre', '" + recht + "')"))
                        .as("public.benutzername_sperre " + recht).isEqualTo(List.of("SELECT", "INSERT").contains(recht));
                assertThat(wahr(befehl, "has_table_privilege('public.benutzername_sperre_status', '" + recht + "')"))
                        .as("public.benutzername_sperre_status " + recht).isEqualTo(recht.equals("SELECT"));
                assertThat(wahr(befehl, "has_table_privilege('public.mandant_budget', '" + recht + "')"))
                        .as("public.mandant_budget " + recht)
                        .isEqualTo(List.of("SELECT", "INSERT", "UPDATE").contains(recht));
                assertThat(wahr(befehl, "has_table_privilege('public.mandant_budget_reservierung', '" + recht + "')"))
                        .as("public.mandant_budget_reservierung " + recht).isTrue();
                assertThat(wahr(befehl, "has_table_privilege('public.sicherung_export', '" + recht + "')"))
                        .as("public.sicherung_export " + recht).isEqualTo(List.of("SELECT", "INSERT").contains(recht));
                assertThat(wahr(befehl, "has_table_privilege('public.token_widerruf', '" + recht + "')"))
                        .as("public.token_widerruf " + recht).isTrue();
            }

            assertThat(wahr(befehl, "has_table_privilege('m_probe_eigner.databasechangelog', 'TRUNCATE')")).isFalse();
            assertThat(wahr(befehl, "has_table_privilege('public.databasechangelog', 'TRUNCATE')")).isFalse();
            assertThat(wahr(befehl, "has_sequence_privilege('public.auftrag_id_seq', 'USAGE')")).isTrue();
            assertThat(wahr(befehl, "has_schema_privilege('public', 'CREATE')")).isFalse();
            assertThat(wahr(befehl, "has_schema_privilege('m_probe_eigner', 'CREATE')")).isFalse();
            assertThat(wahr(befehl, "has_database_privilege(current_database(), 'CREATE')")).isFalse();

            befehl.execute("insert into m_probe_eigner.dokumentart (code, name, vertraulichkeit, gesetzliche_pflicht, aktiv)"
                    + " values ('APP_PROBE', 'App', 'NORMAL', false, true)");
            befehl.execute("update m_probe_eigner.dokumentart set name = 'App 2' where code = 'APP_PROBE'");
            assertThat(wert(befehl, "select name from m_probe_eigner.dokumentart where code = 'APP_PROBE'")).isEqualTo("App 2");
            befehl.execute("delete from m_probe_eigner.dokumentart where code = 'APP_PROBE'");

            verweigert(befehl, "create table m_probe_eigner.x()");
            assertThatThrownBy(() -> befehl.execute("alter table m_probe_eigner.dokumentart add column probe text"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("must be owner");
            assertThatThrownBy(() -> befehl.execute("drop table m_probe_eigner.dokumentart"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("must be owner");
            for (String tabelle : List.of("databasechangelog", "databasechangeloglock")) {
                if (tabelle.equals("databasechangelog")) {
                    assertThat(wert(befehl, "select count(*)::text from m_probe_eigner." + tabelle)).isNotEqualTo("0");
                } else {
                    verweigert(befehl, "select count(*) from m_probe_eigner." + tabelle);
                }
                verweigert(befehl, "update m_probe_eigner." + tabelle + " set id = id");
                verweigert(befehl, "delete from m_probe_eigner." + tabelle);
                if (tabelle.equals("databasechangelog")) {
                    verweigert(befehl, "truncate table m_probe_eigner." + tabelle);
                }
            }
            verweigert(befehl, "insert into m_probe_eigner.databasechangeloglock (id, locked) values (99, false)");
        }

        // Default Privileges: eine später von archiv_owner angelegte Tabelle und Sequenz ist für archiv_app nutzbar
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test"); Statement befehl = eigentuemer.createStatement()) {
            befehl.execute("create table m_probe_eigner.spaeter (id int)");
            befehl.execute("create sequence m_probe_eigner.spaeter_seq");
        }
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            befehl.execute("insert into m_probe_eigner.spaeter values (1)");
            assertThat(wert(befehl, "select count(*) from m_probe_eigner.spaeter")).isEqualTo("1");
            assertThat(wert(befehl, "select nextval('m_probe_eigner.spaeter_seq')")).isEqualTo("1");
            assertThat(wahr(befehl, "has_sequence_privilege('m_probe_eigner.spaeter_seq', 'USAGE')")).isTrue();
            assertThat(wahr(befehl, "has_sequence_privilege('m_probe_eigner.spaeter_seq', 'SELECT')")).isTrue();
        }
    }

    @Test
    void fehlendesChangesetVerhindertStartpruefung() throws SQLException {
        String schema = "m_probe_unvollstaendig";
        try {
            datenbank.schemaAnlegen(schema);
            try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
                 Statement befehl = eigentuemer.createStatement()) {
                befehl.execute("delete from " + schema
                        + ".databasechangelog where id = (select id from " + schema
                        + ".databasechangelog order by orderexecuted desc limit 1)");
            }

            assertThatThrownBy(() -> datenbank.migrationenPruefen(schema))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Changeset(s) fehlen");
        } finally {
            try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
                 Statement befehl = eigentuemer.createStatement()) {
                befehl.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }

    /**
     * Mandantenregister (Changeset 047, design.md «Mandant»; Req 1.1, 1.2): {@code archiv_app} liest und ändert nur die
     * Einstellungen; Schema, Code, Status und Abbau-Felder, Einfügen und Löschen bleiben dem Eigentümer. Auch ein
     * früher vergebenes Tabellenrecht nimmt der Start zurück.
     */
    @Test
    void appRolleAendertImRegisterNurEinstellungen() throws SQLException {
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            befehl.execute("insert into public.mandant (code, name, schema_name, bucket, aktiv) "
                    + "values ('probe-register', 'Probe', 'm_probe_register', 'probe-register', false)");
            befehl.execute("grant insert, update, delete on public.mandant to archiv_app");
        }
        datenbank.gemeinsamesSchemaBerechtigen();

        String zeile = " where code = 'probe-register'";
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            befehl.execute("update public.mandant set geschaeftsjahr_ende = '06-30'" + zeile);
            befehl.execute("update public.mandant set kennungen = '{\"uid\":null,\"ibans\":[]}'" + zeile);
            befehl.execute("update public.mandant set wissen_freigeschaltet = true" + zeile);
            assertThat(wert(befehl, "select geschaeftsjahr_ende from public.mandant" + zeile)).isEqualTo("06-30");
            befehl.executeQuery("select wissen_freigeschaltet from public.mandant" + zeile + " for update").close();

            for (String zuweisung : List.of("schema_name = 'm_urinet'", "code = 'probe-anders'", "aktiv = false",
                    "name = 'x'", "bucket = 'x'", "verwaltung_rollen = array['inhaber']",
                    "deaktiviert_am = now()", "vollexport_bestaetigt = gen_random_uuid()", "abbau_wer = 'x'",
                    "abbau_grund = 'x'", "abbau_abgeschlossen = true")) {
                verweigert(befehl, "update public.mandant set " + zuweisung + zeile);
            }
            verweigert(befehl, "insert into public.mandant (code, name, schema_name, bucket) "
                    + "values ('probe-app', 'x', 'm_probe_app', 'probe-app')");
            verweigert(befehl, "delete from public.mandant" + zeile);
            verweigert(befehl, "truncate public.mandant");
            assertThat(wert(befehl, "select schema_name from public.mandant" + zeile)).isEqualTo("m_probe_register");
            assertThat(wert(befehl, "select aktiv from public.mandant" + zeile)).isEqualTo("f");
        }
    }

    /** Der Schemaname ist immer aus dem Code abgeleitet (Changeset 047), auch für den Eigentümer. */
    @Test
    void registerLehntAbweichendenSchemanamenAb() throws SQLException {
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            eigentuemer.setAutoCommit(false);
            try {
                befehl.execute("insert into public.mandant (code, name, schema_name, bucket) "
                        + "values ('probe-schema-ck', 'x', 'm_probe_schema_ck', 'probe-schema-ck')");
                befehl.execute("savepoint gueltig");
                for (String sql : List.of(
                        "update public.mandant set schema_name = 'm_urinet' where code = 'probe-schema-ck'",
                        "update public.mandant set code = 'probe-anders' where code = 'probe-schema-ck'",
                        "insert into public.mandant (code, name, schema_name, bucket) "
                                + "values ('probe-falsch', 'x', 'm_probe_richtig', 'probe-falsch')",
                        "insert into public.mandant (code, name, schema_name, bucket) "
                                + "values ('probe-strich', 'x', 'm_probe-strich', 'probe-strich')")) {
                    assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                            .hasMessageContaining("mandant_schema_name_ck");
                    befehl.execute("rollback to savepoint gueltig");
                }
            } finally {
                eigentuemer.rollback();
            }
        }
    }

    /** Eintragen, Aktivieren und Abbau schreiben als Eigentümer, nicht als App-Rolle (Changeset 047). */
    @Test
    void registerSchreibtUeberDenEigentuemer() throws SQLException {
        try (Connection admin = verbinden(); Statement befehl = admin.createStatement()) {
            befehl.execute("create function public.probe_register_rolle() returns trigger language plpgsql as $$ "
                    + "begin if new.code like 'probe-schreiber%' and current_user <> 'archiv_owner' then "
                    + "raise exception 'Probe: Register als % geschrieben', current_user; end if; return new; end $$");
            befehl.execute("create trigger probe_register_rolle before insert or update on public.mandant "
                    + "for each row execute function public.probe_register_rolle()");
        }
        try {
            var code = new MandantCode("probe-schreiber");
            datenbank.schemaAnlegen(code.schema());
            String praefix = ConfigProvider.getConfig().getValue("archiv.ablage.bucket-praefix", String.class);
            register.eintragen(new Mandant(code, "Probe", code.schema(), code.bucket(praefix),
                    new Geschaeftsjahresende("12-31"), false, new MandantVerwaltungsrollen(List.of("inhaber"))));
            register.aktivieren(code);
            UUID export = UUID.randomUUID();
            assertThat(abbauRegister.deaktivieren(code, export, java.time.Instant.now(), "probe", "Probe")).isTrue();
            assertThat(abbauRegister.deaktivieren(code, export, java.time.Instant.now(), "probe", "Probe")).isTrue();
            assertThat(abbauRegister.deaktivieren(code, UUID.randomUUID(), java.time.Instant.now(), "probe", "Probe"))
                    .isFalse();
            assertThat(abbauRegister.abschliessen(code)).isTrue();
            assertThat(abbauRegister.status(code)).hasValueSatisfying(status -> {
                assertThat(status.abgeschlossen()).isTrue();
                assertThat(status.vollexportBestaetigt()).contains(export);
                assertThat(status.mandant().aktiv()).isFalse();
            });
            assertThatThrownBy(() -> register.aktivieren(code)).isInstanceOf(IllegalStateException.class);
            assertThat(abbauRegister.deaktivieren(new MandantCode("probe-schreiber-fehlt"), export,
                    java.time.Instant.now(), "probe", "Probe")).isFalse();
        } finally {
            try (Connection admin = verbinden(); Statement befehl = admin.createStatement()) {
                befehl.execute("drop trigger probe_register_rolle on public.mandant");
                befehl.execute("drop function public.probe_register_rolle()");
            }
        }
    }

    @Test
    void restoreStelltRechteAufTokenWiderrufWiederHer() throws SQLException {
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            befehl.execute("revoke all on public.token_widerruf from archiv_app");
        }

        datenbank.gemeinsamesSchemaBerechtigen();

        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('public.token_widerruf', 'SELECT')")).isTrue();
            befehl.executeQuery("select ab from public.token_widerruf where benutzer = 'restore-probe'").close();
        }
    }

    @Test
    void restoreErneuertRegisterrechteVorMandantenmigration() throws SQLException {
        try {
            try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
                 Statement befehl = eigentuemer.createStatement()) {
                befehl.execute("revoke all on public.mandant from archiv_app");
            }
            try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
                assertThatThrownBy(() -> befehl.executeQuery("select * from public.mandant"))
                        .isInstanceOf(SQLException.class).hasMessageContaining("permission denied for table mandant");
            }

            migration.aktiveMigrieren();

            try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
                assertThat(wahr(befehl, "has_table_privilege('public.mandant', 'SELECT')")).isTrue();
                assertThat(wahr(befehl, "has_table_privilege('public.mandant', 'INSERT')")).isFalse();
                assertThat(wahr(befehl, "has_table_privilege('public.mandant', 'DELETE')")).isFalse();
                assertThat(wahr(befehl, "has_table_privilege('public.mandant', 'UPDATE')")).isFalse();
            }
        } finally {
            datenbank.gemeinsamesSchemaBerechtigen();
        }
    }

    @Test
    void mandantenschemaAbbauErhaeltGemeinsameNamenssperre() throws SQLException {
        datenbank.schemaAnlegen("m_probe_namenssperre");
        byte[] gesperrterName = new byte[32];
        gesperrterName[0] = 42;
        try (Connection app = verbinden("archiv_app", "app-nur-test");
             var einfuegen = app.prepareStatement(
                     "insert into public.benutzername_sperre (hash) values (?)");
             var pruefen = app.prepareStatement(
                     "select count(*) from public.benutzername_sperre where hash = ?")) {
            einfuegen.setBytes(1, gesperrterName);
            einfuegen.executeUpdate();

            datenbank.schemaEntfernen("m_probe_namenssperre");

            pruefen.setBytes(1, gesperrterName);
            try (ResultSet ergebnis = pruefen.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                assertThat(ergebnis.getInt(1)).isEqualTo(1);
            }
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            assertThat(wert(befehl, "select to_regclass('m_probe_namenssperre.dokumentart')")).isNull();
            assertThat(wert(befehl, "select to_regclass('public.benutzername_sperre')"))
                    .isEqualTo("benutzername_sperre");
        }
    }

    @Test
    void verwaltungsschemaIstJeMandantGetrenntUndProtokollBleibtNurAnfuegend() throws SQLException {
        provisionierung.anlegen("probe-praefix", null, null);
        provisionierung.anlegen("probe-kommando", null, null);
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            befehl.execute("insert into public.verwaltung_vorgang values "
                    + "('probe-praefix', '00000000-0000-4000-8000-000000000001', now() + interval '15 seconds')");
            befehl.execute("insert into m_probe_praefix.benutzer_status values "
                    + "('kennung-a', 'GESPERRT', now(), 'KORREKTUR', 'akteur-a')");
            assertThat(wert(befehl, "select count(*) from m_probe_kommando.benutzer_status")).isEqualTo("0");
            befehl.execute("insert into m_probe_kommando.benutzer_verzeichnis "
                    + "(benutzer, rolle, gueltig_von, anlass) values "
                    + "('kennung-b', 'INHABER', now(), 'ANLAGE'), ('kennung-c', 'MITARBEITER', now(), 'UEBERNAHME')");
            befehl.execute("insert into m_probe_kommando.zugriff_protokoll (benutzer, rolle, aktion) values "
                    + "('kennung-b', 'INHABER', 'BENUTZER_ANLEGEN')");
            assertThat(wert(befehl, "select count(*) from m_probe_praefix.zugriff_protokoll "
                    + "where aktion = 'BENUTZER_ANLEGEN'")).isEqualTo("0");
            verweigert(befehl, "update m_probe_kommando.zugriff_protokoll set benutzer = 'x'");
            verweigert(befehl, "delete from m_probe_kommando.benutzer_verzeichnis");
            assertThatThrownBy(() -> befehl.execute("insert into m_probe_praefix.benutzer_status values "
                    + "('kennung-b', 'UNGUELTIG', now(), 'KORREKTUR', 'akteur-a')"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("check constraint");
        }
    }

    /**
     * Zugriffsprotokoll nur Einfügen (Req 10.3): {@code archiv_app} hat auf {@code zugriff_protokoll} nur INSERT und
     * SELECT (dazu die Sequenz), kein UPDATE, DELETE oder TRUNCATE – auch nicht über die Default Privileges. Selbst der
     * Eigentümer scheitert am Trigger.
     */
    @Test
    void zugriffProtokollNurEinfuegen() throws SQLException {
        provisionierung.anlegen("probe-protokoll", null, null);
        String tabelle = "m_probe_protokoll.zugriff_protokoll";
        long anzahlNachher;
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'INSERT')")).isTrue();
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'SELECT')")).isTrue();
            for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', '" + recht + "')")).as(recht).isFalse();
            }
            assertThat(wahr(befehl, "has_sequence_privilege('m_probe_protokoll.zugriff_protokoll_id_seq', 'USAGE')"))
                    .isTrue();
            long anzahlVorher = Long.parseLong(wert(befehl, "select count(*) from " + tabelle));
            befehl.execute("insert into " + tabelle + " (benutzer, rolle, aktion) values ('probe', 'INHABER', 'ANZEIGEN')");
            anzahlNachher = anzahlVorher + 1;
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo(Long.toString(anzahlNachher));
            verweigert(befehl, "update " + tabelle + " set benutzer = 'x'");
            verweigert(befehl, "delete from " + tabelle);
            verweigert(befehl, "truncate " + tabelle);
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String sql : List.of("update " + tabelle + " set benutzer = 'x'", "delete from " + tabelle,
                    "truncate " + tabelle)) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo(Long.toString(anzahlNachher));
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-10.3")
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-31")
    void laufzeitrolleKannProtokolltabellenNichtUmkonfigurieren() throws SQLException {
        for (String schema : List.of("m_probe_mf31a", "m_probe_mf31b")) {
            datenbank.schemaAnlegen(schema);
            try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
                for (String tabelle : List.of("zugriff_protokoll", "dokument_version", "benutzer_verzeichnis")) {
                    for (String aenderung : List.of(" disable trigger all", " owner to archiv_app")) {
                        assertThatThrownBy(() -> befehl.execute("alter table " + schema + "." + tabelle + aenderung))
                                .isInstanceOfSatisfying(SQLException.class,
                                        e -> assertThat(e.getSQLState()).isEqualTo("42501"));
                    }
                }
            }
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-10.3")
    void laufzeitrolleKannEigentuemerrolleNichtAnnehmen() throws SQLException {
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wert(befehl, "select current_user")).isEqualTo("archiv_app");
            assertThatThrownBy(() -> befehl.execute("set role archiv_owner"))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
            assertThat(wert(befehl, "select current_user")).isEqualTo("archiv_app");
        }
    }

    /**
     * Versionen der Metadaten nur Einfügen (Req 10.3, Aufgabe 2.2): wie beim Zugriffsprotokoll hat {@code archiv_app}
     * auf {@code dokument_version} nur INSERT und SELECT, und selbst der Eigentümer scheitert am Trigger.
     */
    @Test
    void dokumentVersionNurEinfuegen() throws SQLException {
        provisionierung.anlegen("probe-version", null, null);
        String tabelle = "m_probe_version.dokument_version";
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'INSERT')")).isTrue();
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'SELECT')")).isTrue();
            for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', '" + recht + "')")).as(recht).isFalse();
            }
            assertThat(wahr(befehl, "has_sequence_privilege('m_probe_version.dokument_version_id_seq', 'USAGE')"))
                    .isTrue();
            befehl.execute("insert into m_probe_version.dokument (id, quelle, erstellt_von, status) values "
                    + "('00000000-0000-4000-8000-0000000000a1', 'UPLOAD', 'probe', 'NEU')");
            // Änderungen durch Changesets können weitere MIGRATION-Versionen anfügen; Dokumente erhalten die letzte.
            String letzteKonfigurationsversion = wert(befehl,
                    "select max(version) from m_probe_version.konfiguration_version");
            assertThat(wert(befehl, "select konfiguration_version from m_probe_version.dokument"
                    + " where id = '00000000-0000-4000-8000-0000000000a1'"))
                    .isEqualTo(letzteKonfigurationsversion);
            befehl.execute("insert into " + tabelle + " (dokument_id, version, daten, geaendert_von, grund) values "
                    + "('00000000-0000-4000-8000-0000000000a1', 0, '{}', 'probe', 'Probe')");
            assertThat(wert(befehl, "select konfiguration_version from " + tabelle))
                    .isEqualTo(letzteKonfigurationsversion);
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo("1");
            verweigert(befehl, "update " + tabelle + " set grund = 'x'");
            verweigert(befehl, "delete from " + tabelle);
            verweigert(befehl, "truncate " + tabelle);
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String sql : List.of("update " + tabelle + " set grund = 'x'", "delete from " + tabelle,
                    "truncate " + tabelle)) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo("1");
        }
    }

    /**
     * Benutzerverzeichnis nur Einfügen (Req 10.10, Aufgabe 5.1): wie beim Zugriffsprotokoll hat {@code archiv_app} auf
     * {@code benutzer_verzeichnis} nur INSERT und SELECT, und selbst der Eigentümer scheitert am Trigger.
     */
    @Test
    void benutzerVerzeichnisNurEinfuegen() throws SQLException {
        provisionierung.anlegen("probe-verzeichnis", null, null);
        String tabelle = "m_probe_verzeichnis.benutzer_verzeichnis";
        String anzahlNachher;
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'INSERT')")).isTrue();
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'SELECT')")).isTrue();
            for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', '" + recht + "')")).as(recht).isFalse();
            }
            assertThat(wahr(befehl,
                    "has_sequence_privilege('m_probe_verzeichnis.benutzer_verzeichnis_id_seq', 'USAGE')")).isTrue();
            long anzahlVorher = Long.parseLong(wert(befehl, "select count(*) from " + tabelle));
            befehl.execute("insert into " + tabelle + " (benutzer, name, rolle, gueltig_von, anlass) values "
                    + "('probe', 'Probe Person', 'MITARBEITER', clock_timestamp(), 'AKTION')");
            anzahlNachher = Long.toString(anzahlVorher + 1);
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo(anzahlNachher);
            verweigert(befehl, "update " + tabelle + " set name = 'x'");
            verweigert(befehl, "delete from " + tabelle);
            verweigert(befehl, "truncate " + tabelle);
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo(anzahlNachher);
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String sql : List.of("update " + tabelle + " set gueltig_bis = clock_timestamp()",
                    "delete from " + tabelle, "truncate " + tabelle)) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
            assertThat(wert(befehl, "select count(*) from " + tabelle)).isEqualTo(anzahlNachher);
        }
    }

    @Test
    void wissenVersionenUndLogNurEinfuegen() throws SQLException {
        String schema = "m_probe_wissen_" + UUID.randomUUID().toString().replace("-", "");
        datenbank.schemaAnlegen(schema);
        String seiteId = "00000000-0000-4000-8000-0000000000b1";
        String dokumentId = "00000000-0000-4000-8000-0000000000b2";
        List<String> tabellen = List.of("wissensseite_version", "wissensseite_version_dokument", "wissens_log");
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            befehl.execute("insert into " + schema + ".dokument (id, quelle, erstellt_von, status) values "
                    + "('" + dokumentId + "', 'UPLOAD', 'probe', 'NEU')");
            befehl.execute("insert into " + schema + ".wissensseite "
                    + "(id, pfad, typ, titel, beschreibung, vertraulichkeit, inhalt, version, erzeugt_von, erzeugt_am, "
                    + "freigegeben_von, freigegeben_am) values ('" + seiteId + "', 'probe/wissen', 'Konzept', "
                    + "'Probe', 'Probe', 'NORMAL', 'synthetischer Inhalt', 1, 'probe', clock_timestamp(), 'probe', "
                    + "clock_timestamp())");
            befehl.execute("insert into " + schema + ".wissensseite_version "
                    + "(seite_id, version, daten, inhalt, erzeugt_von, freigegeben_von, zeit) values "
                    + "('" + seiteId + "', 1, '{}', 'synthetischer Inhalt', 'probe', 'probe', clock_timestamp())");
            befehl.execute("insert into " + schema + ".wissensseite_version_dokument (seite_id, version, dokument_id) "
                    + "values ('" + seiteId + "', 1, '" + dokumentId + "')");
            befehl.execute("insert into " + schema + ".wissens_log (zeit, aktion, akteur, seiten) values "
                    + "(clock_timestamp(), 'CREATION', 'probe', array['" + seiteId + "']::uuid[])");

            for (String tabelle : tabellen) {
                String voll = schema + "." + tabelle;
                assertThat(wahr(befehl, "has_table_privilege('" + voll + "', 'INSERT')")).as(tabelle).isTrue();
                assertThat(wahr(befehl, "has_table_privilege('" + voll + "', 'SELECT')")).as(tabelle).isTrue();
                for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                    assertThat(wahr(befehl, "has_table_privilege('" + voll + "', '" + recht + "')"))
                            .as(tabelle + " " + recht).isFalse();
                }
                verweigert(befehl, "delete from " + voll);
                verweigert(befehl, "truncate " + voll);
                verweigert(befehl, "update " + voll + " set " + (tabelle.equals("wissensseite_version_dokument")
                        ? "version = version" : "zeit = zeit"));
            }
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String tabelle : tabellen) {
                String voll = schema + "." + tabelle;
                String truncate = "truncate " + voll
                        + (tabelle.equals("wissensseite_version") ? " cascade" : "");
                for (String sql : List.of("delete from " + voll, truncate,
                        "update " + voll + " set " + (tabelle.equals("wissensseite_version_dokument")
                                ? "version = version" : "zeit = zeit"))) {
                    assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                            .hasMessageContaining("nur Einfügen erlaubt");
                }
            }
        }
    }

    /**
     * Alle Tabellen mit «nur Einfügen» (Req 10.3, 15.1; Review PR #87, S-g): {@code archiv_app} hat weder UPDATE,
     * DELETE noch TRUNCATE, und für den Eigentümer gilt ein Zeilen-Trigger auf UPDATE und DELETE sowie ein Trigger auf
     * TRUNCATE. Die triggergeschützte Steuermarkierung behält UPDATE für die Zeilensperre.
     */
    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-31")
    void alleNurEinfuegenTabellenSindGeschuetzt() throws Exception {
        String schema = "m_probe_einfuegen";
        datenbank.schemaAnlegen(schema);
        List<String> tabellen = dokumentierteNurEinfuegenTabellen(schema);
        assertThat(produktionsliste("NUR_EINFUEGEN")).isEqualTo(NUR_EINFUEGEN_MANDANT);
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test")) {
            assertThat(nurEinfuegenTabellen(eigentuemer, schema)).as("Datenbankbestand")
                    .isEqualTo(tabellen);
        }

        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('" + schema + ".steuer_markierung', 'UPDATE')")).isTrue();
            String dokumentId = UUID.randomUUID().toString();
            String markierungId = UUID.randomUUID().toString();
            befehl.execute("insert into " + schema + ".dokument (id, quelle, erstellt_von, status) values ('"
                    + dokumentId + "', 'UPLOAD', 'probe', 'NEU')");
            befehl.execute("insert into " + schema + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am)"
                    + " values ('" + markierungId + "', '" + dokumentId + "', 'probe', clock_timestamp())");
            assertThat(wert(befehl, "select id from " + schema + ".steuer_markierung where id = '"
                    + markierungId + "' for update")).isEqualTo(markierungId);
            assertThatThrownBy(() -> befehl.execute("update " + schema
                    + ".steuer_markierung set erstellt_von = 'probe'"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("append-only");
            assertThatThrownBy(() -> befehl.execute("delete from " + schema + ".steuer_markierung"))
                    .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
            for (String tabelle : NUR_EINFUEGEN_MANDANT) {
                for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                    assertThat(wahr(befehl, "has_table_privilege('" + schema + "." + tabelle + "', '" + recht + "')"))
                            .as(tabelle + " " + recht).isFalse();
                }
                assertThat(wahr(befehl, "has_table_privilege('" + schema + "." + tabelle + "', 'INSERT')"))
                        .as(tabelle).isTrue();
            }
        }
        String versionen = schema + ".konfiguration_version";
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            String anzahlVorher = wert(befehl, "select count(*) from " + versionen);
            for (String sql : List.of("update " + versionen + " set wer = 'geändert'",
                    "delete from " + versionen)) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
            assertThat(wert(befehl, "select count(*) from " + versionen)).isEqualTo(anzahlVorher);
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String tabelle : geschuetzteMandantTabellen()) {
                String klasse = "'" + schema + "." + tabelle + "'::regclass";
                // tgtype: 1 = je Zeile, 2 = BEFORE, 8 = DELETE, 16 = UPDATE, 32 = TRUNCATE
                assertThat(wahr(befehl, "exists (select 1 from pg_trigger where tgrelid = " + klasse
                        + " and not tgisinternal and tgtype & 27 = 27)")).as(tabelle + " UPDATE/DELETE").isTrue();
                assertThat(wahr(befehl, "exists (select 1 from pg_trigger where tgrelid = " + klasse
                        + " and not tgisinternal and tgtype & 34 = 34)")).as(tabelle + " TRUNCATE").isTrue();
                if (!tabelle.equals("konfiguration_version")) {
                    assertThatThrownBy(() -> befehl.execute("truncate " + schema + "." + tabelle + " cascade"))
                            .as(tabelle).isInstanceOf(SQLException.class)
                            .hasMessageContaining(tabelle.startsWith("steuer_markierung")
                                    ? "append-only" : tabelle.equals("prueflauf")
                                            ? "Ergebnisse dürfen nicht gelöscht" : "nur Einfügen erlaubt");
                }
            }
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-31")
    void alleNurEinfuegenTabellenSindManifestiertOderBegruendetAusgenommen() throws Exception {
        Set<String> zugeordnet = new HashSet<>(ProtokollZeilenSerialisierung.tabellen());
        zugeordnet.addAll(ProtokollZeilenSerialisierung.nichtDirektImManifest().keySet());
        assertThat(zugeordnet).as("Mandantentabellen mit Nur-Einfügen-Rechten")
                .isEqualTo(Set.copyOf(NUR_EINFUEGEN_MANDANT));
        assertThat(ProtokollZeilenSerialisierung.globaleTabellenAusserhalb())
                .as("Globale Nur-Einfügen-Tabellen ausserhalb des Mandanten-Manifests")
                .isEqualTo(Set.copyOf(produktionsliste("NUR_EINFUEGEN_PUBLIC")));
    }

    @Test
    @Tag("req-15.5")
    void archivierteDokumenteBleibenNachStatuswechselGeschuetzt() throws SQLException {
        String schema = "m_probe_statuswechsel";
        datenbank.schemaAnlegen(schema);
        UUID zuLoeschen = UUID.randomUUID();
        UUID zuLeeren = UUID.randomUUID();
        UUID neu = UUID.randomUUID();
        UUID ohneZeit = UUID.randomUUID();
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (UUID id : List.of(zuLoeschen, zuLeeren)) {
                befehl.execute("insert into " + schema
                        + ".dokument (id, quelle, erstellt_von, status, archiviert) values ('" + id
                        + "', 'UPLOAD', 'probe', 'ARCHIVIERT', clock_timestamp())");
            }
            befehl.execute("insert into " + schema
                    + ".dokument (id, quelle, erstellt_von, status) values ('" + neu
                    + "', 'UPLOAD', 'probe', 'ARCHIVIERUNG')");
            befehl.execute("update " + schema + ".dokument set status = 'ARCHIVIERT', archiviert = clock_timestamp()"
                    + " where id = '" + neu + "'");
            befehl.execute("update " + schema + ".dokument set status = 'FEHLER'");
            befehl.execute("update " + schema + ".dokument set archiviert = archiviert, titel = 'Probe' where id = '"
                    + zuLoeschen + "'");

            for (String zuweisung : List.of("archiviert = null", "archiviert = archiviert + interval '1 day'")) {
                assertThatThrownBy(() -> befehl.execute("update " + schema + ".dokument set " + zuweisung
                        + " where id = '" + zuLoeschen + "'"))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("Archivierungszeitpunkt darf nicht geändert werden");
            }
            assertThatThrownBy(() -> befehl.execute("delete from " + schema + ".dokument where id = '" + zuLoeschen
                    + "'")).isInstanceOf(SQLException.class)
                    .hasMessageContaining("archivierte Zeilen dürfen nicht gelöscht werden");
            assertThatThrownBy(() -> befehl.execute("truncate table " + schema + ".dokument cascade"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("archivierte Zeilen dürfen nicht gelöscht werden");
            assertThat(wert(befehl, "select count(*) from " + schema + ".dokument")).isEqualTo("3");
            befehl.execute("insert into " + schema
                    + ".dokument (id, quelle, erstellt_von, status) values ('" + ohneZeit
                    + "', 'UPLOAD', 'probe', 'ARCHIVIERT')");
            assertThatThrownBy(() -> befehl.execute("update " + schema + ".dokument set status = 'FEHLER' where id = '"
                    + ohneZeit + "'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("Statuswechsel ohne Archivierungszeitpunkt nicht erlaubt");
            assertThatThrownBy(() -> befehl.execute("delete from " + schema + ".dokument where id = '" + ohneZeit + "'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("archivierte Zeilen dürfen nicht gelöscht werden");
            befehl.execute("update " + schema + ".dokument set archiviert = clock_timestamp() where id = '"
                    + ohneZeit + "'");
            befehl.execute("update " + schema + ".dokument set status = 'FEHLER' where id = '" + ohneZeit + "'");
        }
    }

    @Test
    void jahresfreigabeSichtpruefungKannMitAppRolleTabellenSperren() throws Exception {
        String schema = "m_probe_jahresfreigabe";
        datenbank.schemaAnlegen(schema);
        assertThat(produktionsliste("KEIN_DELETE_TRUNCATE")).isEqualTo(KEIN_DELETE_TRUNCATE);
        try (Connection app = verbinden("archiv_app", "app-nur-test")) {
            app.setAutoCommit(false);
            try (Statement befehl = app.createStatement()) {
                assertThat(wert(befehl, "select current_user")).isEqualTo("archiv_app");
                for (String tabelle : KEIN_DELETE_TRUNCATE) {
                    for (String recht : List.of("DELETE", "TRUNCATE")) {
                        assertThat(wahr(befehl, "has_table_privilege('" + schema + "." + tabelle
                                + "', '" + recht + "')")).as(tabelle + " " + recht).isFalse();
                    }
                    assertThat(wahr(befehl, "has_table_privilege('" + schema + "." + tabelle
                            + "', 'UPDATE')")).as(tabelle + " UPDATE").isTrue();
                }
                befehl.execute("""
                        lock table %1$s.steuer_jahresfreigabe, %1$s.steuer_markierung,
                            %1$s.steuer_markierung_version in share row exclusive mode
                        """.formatted(schema));
                try (ResultSet ergebnis = befehl.executeQuery("""
                        select d.id, v.kategorie_code
                        from %1$s.steuer_markierung m
                        join %1$s.dokument d on d.id = m.dokument_id
                        join lateral (
                            select * from %1$s.steuer_markierung_version
                            where markierung_id = m.id order by version desc limit 1
                        ) v on true
                        where v.steuerjahr = 2030 and v.status = 'BESTAETIGT' and d.status = 'ARCHIVIERT'
                        """.formatted(schema))) {
                    assertThat(ergebnis.next()).isFalse();
                }
                for (String tabelle : KEIN_DELETE_TRUNCATE) {
                    for (String sql : List.of("delete from " + schema + "." + tabelle,
                            "truncate table " + schema + "." + tabelle)) {
                        var savepoint = app.setSavepoint();
                        assertThatThrownBy(() -> befehl.execute(sql)).as(sql)
                                .isInstanceOf(SQLException.class).hasMessageContaining("permission denied");
                        app.rollback(savepoint);
                    }
                }
            }
        }
    }

    @Test
    void neueNurEinfuegenTabelleOhneTriggerWirdInDerGegenprobeErkannt() throws Exception {
        String schema = "m_probe_gegenprobe_" + UUID.randomUUID().toString().replace("-", "");
        datenbank.schemaAnlegen(schema);
        String tabelle = schema + ".neue_tabelle";
        try {
            try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
                 Statement befehl = eigentuemer.createStatement()) {
                befehl.execute("create table " + tabelle + " (id integer primary key)");
                befehl.execute("revoke update, delete on " + tabelle + " from archiv_app");
                assertThat(wahr(befehl, "exists (select 1 from pg_trigger where tgrelid = '" + tabelle
                        + "'::regclass and not tgisinternal and tgtype & 27 = 27)")).isFalse();

                List<String> ermittelt = nurEinfuegenTabellen(eigentuemer, schema);
                assertThat(ermittelt).contains(tabelle);
                assertThatThrownBy(() -> assertThat(ermittelt).isEqualTo(dokumentierteNurEinfuegenTabellen(schema)))
                        .as("Die undokumentierte Tabelle muss den Listenvergleich scheitern lassen")
                        .isInstanceOf(AssertionError.class);
            }
        } finally {
            try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
                 Statement befehl = eigentuemer.createStatement()) {
                befehl.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }

    private static List<String> dokumentierteNurEinfuegenTabellen(String schema) {
        List<String> tabellen = new ArrayList<>();
        geschuetzteMandantTabellen().forEach(tabelle -> tabellen.add(schema + "." + tabelle));
        try {
            produktionsliste("NUR_EINFUEGEN_PUBLIC").forEach(tabelle -> tabellen.add("public." + tabelle));
            tabellen.add("public.mandant");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return tabellen.stream().sorted().toList();
    }

    private static List<String> geschuetzteMandantTabellen() {
        List<String> tabellen = new ArrayList<>(NUR_EINFUEGEN_MANDANT);
        tabellen.addAll(KEIN_DELETE_TRUNCATE);
        return tabellen;
    }

    private static List<String> produktionsliste(String name) throws ReflectiveOperationException {
        var feld = Class.forName("ch.urinet.archiv.mandant.adapter.out.persistence.LiquibaseMandantDatenbank")
                .getDeclaredField(name);
        feld.setAccessible(true);
        Object wert = feld.get(null);
        assertThat(wert).isInstanceOf(List.class);
        return ((List<?>) wert).stream().map(String.class::cast).toList();
    }

    @Test
    void nurEinfuegenTabellenWerdenNichtGesperrtOderGeaendert() throws Exception {
        try (var dateien = Files.walk(Path.of("src/main/java"))) {
            List<Path> javaDateien = dateien.filter(pfad -> pfad.toString().endsWith(".java")).toList();
            assertThat(javaDateien).isNotEmpty();
            for (Path datei : javaDateien) {
                String quelle = Files.readString(datei);
                for (String tabelle : NUR_EINFUEGEN_MANDANT) {
                    assertThat(unzulaessigerZugriff(quelle, tabelle)).as(datei + ": " + tabelle).isFalse();
                }
            }
        }
        for (String tabelle : NUR_EINFUEGEN_MANDANT) {
            assertThat(unzulaessigerZugriff("select * from " + tabelle + " d for update of d", tabelle)).isTrue();
            assertThat(unzulaessigerZugriff("lock table voranstehend, " + tabelle
                    + " in share row exclusive mode", tabelle)).isTrue();
            assertThat(unzulaessigerZugriff("update " + tabelle + " set id = id", tabelle)).isTrue();
            assertThat(unzulaessigerZugriff("delete from " + tabelle, tabelle)).isTrue();
        }
    }

    private static boolean unzulaessigerZugriff(String quelle, String tabelle) {
        if (tabelle.equals("steuer_nachlauf_vorschlag")) {
            // Diese Abfrage sperrt ausschliesslich dokument d, nicht den Vorschlag v.
            quelle = quelle.replace("""
                    from steuer_nachlauf_vorschlag v
                                    join dokument d on d.id = v.dokument_id
                                    where v.auftrag_id = :auftrag and v.dokument_id = :dokument
                                      and d.status = 'ARCHIVIERT' and jsonb_array_length(v.vorschlaege) > :position
                                    for update of d""", "from steuer_nachlauf_vorschlag v");
        }
        String name = "(?:[a-z_][a-z0-9_]*\\.)?" + Pattern.quote(tabelle);
        Pattern schreiben = Pattern.compile("(?i)\\b(?:update|delete\\s+from)\\s+" + name + "\\b");
        Pattern sperren = Pattern.compile("(?is)\\b(?:from|join)\\s+" + name
                + "\\b[^;]*?\\bfor\\s+update\\b");
        Pattern tabellenSperre = Pattern.compile("(?is)\\block\\s+table\\b[^;]*?\\b" + name + "\\b");
        return schreiben.matcher(quelle).find() || sperren.matcher(quelle).find()
                || tabellenSperre.matcher(quelle).find();
    }

    private static List<String> nurEinfuegenTabellen(Connection verbindung, String schema) throws SQLException {
        String sql = """
                select n.nspname || '.' || c.relname
                from pg_class c
                join pg_namespace n on n.oid = c.relnamespace
                where c.relkind in ('r', 'p')
                  and n.nspname in ('public', ?)
                  and (
                    exists (
                        select 1 from pg_trigger t
                        where t.tgrelid = c.oid and not t.tgisinternal and t.tgtype & 27 = 27
                    )
                    or (
                        has_table_privilege('archiv_app', c.oid, 'INSERT')
                        and not has_table_privilege('archiv_app', c.oid, 'UPDATE')
                        and not has_table_privilege('archiv_app', c.oid, 'DELETE')
                    )
                  )
                order by 1
                """;
        try (PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, schema);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                List<String> tabellen = new ArrayList<>();
                while (ergebnis.next()) {
                    tabellen.add(ergebnis.getString(1));
                }
                return tabellen;
            }
        }
    }

    @Test
    void sicherungsexportNurEinfuegen() throws SQLException {
        String tabelle = "public.sicherung_export";
        String sha256 = "a".repeat(64);
        try (Connection app = verbinden("archiv_app", "app-nur-test"); Statement befehl = app.createStatement()) {
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'INSERT')")).isTrue();
            assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', 'SELECT')")).isTrue();
            for (String recht : List.of("UPDATE", "DELETE", "TRUNCATE")) {
                assertThat(wahr(befehl, "has_table_privilege('" + tabelle + "', '" + recht + "')")).as(recht).isFalse();
            }
            befehl.execute("insert into " + tabelle + " (art, sha256) values ('db', '" + sha256 + "')");
            assertThat(wert(befehl, "select count(*) from " + tabelle + " where sha256 = '" + sha256 + "'"))
                    .isNotEqualTo("0");
            verweigert(befehl, "update " + tabelle + " set sha256 = '" + "b".repeat(64)
                    + "' where sha256 = '" + sha256 + "'");
            verweigert(befehl, "delete from " + tabelle + " where sha256 = '" + sha256 + "'");
            verweigert(befehl, "truncate " + tabelle);
        }
        try (Connection eigentuemer = verbinden("archiv_owner", "owner-nur-test");
             Statement befehl = eigentuemer.createStatement()) {
            for (String sql : List.of("update " + tabelle + " set sha256 = '" + "c".repeat(64)
                            + "' where sha256 = '" + sha256 + "'",
                    "delete from " + tabelle + " where sha256 = '" + sha256 + "'", "truncate " + tabelle)) {
                assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                        .hasMessageContaining("nur Einfügen erlaubt");
            }
        }
    }

    /**
     * {@code berechtigen()} ist atomar (Review PR #29): Scheitert das REVOKE auf {@code databasechangelog*} nach den GRANTs,
     * bleibt kein Recht der App-Rolle zurück – weder auf die Changelog-Tabellen noch auf die übrigen Tabellen.
     */
    @Test
    void berechtigenAtomar() throws SQLException {
        String schema = "m_probe_atomar";
        try (Connection admin = verbinden(); Statement befehl = admin.createStatement()) {
            befehl.execute("create function public.probe_revoke_scheitert() returns event_trigger language plpgsql as $$ "
                    + "begin if current_setting('search_path') = '" + schema + "' then "
                    + "raise exception 'Probe: Fehler zwischen GRANT und REVOKE'; end if; end $$");
            befehl.execute("create event trigger probe_revoke_scheitert on ddl_command_start when tag in ('REVOKE') "
                    + "execute function public.probe_revoke_scheitert()");
        }
        try {
            assertThatThrownBy(() -> datenbank.schemaAnlegen(schema)).hasMessageContaining(schema);
        } finally {
            try (Connection admin = verbinden(); Statement befehl = admin.createStatement()) {
                befehl.execute("drop event trigger probe_revoke_scheitert");
                befehl.execute("drop function public.probe_revoke_scheitert()");
            }
        }
        try (Connection admin = verbinden(); Statement befehl = admin.createStatement()) {
            assertThat(wahr(befehl, "has_schema_privilege('archiv_app', '" + schema + "', 'USAGE')")).as("USAGE").isFalse();
            for (String recht : DML) {
                for (String tabelle : List.of("databasechangelog", "databasechangeloglock", "dokumentart")) {
                    assertThat(wahr(befehl, "has_table_privilege('archiv_app', '" + schema + "." + tabelle + "', '"
                            + recht + "')"))
                            .as(tabelle + " " + recht).isFalse();
                }
            }
        }
    }

    private static Connection verbinden() throws SQLException {
        var config = ConfigProvider.getConfig();
        return DriverManager.getConnection(config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.devservices.username", String.class),
                config.getValue("quarkus.datasource.devservices.password", String.class));
    }

    private static Connection verbinden(String benutzer, String passwort) throws SQLException {
        String url = ConfigProvider.getConfig().getValue("quarkus.datasource.jdbc.url", String.class);
        return DriverManager.getConnection(url, benutzer, passwort);
    }

    private static void verweigert(Statement befehl, String sql) {
        assertThatThrownBy(() -> befehl.execute(sql)).as(sql).isInstanceOf(SQLException.class)
                .hasMessageContaining("permission denied");
    }

    private static boolean wahr(Statement befehl, String ausdruck) throws SQLException {
        try (ResultSet ergebnis = befehl.executeQuery("select " + ausdruck)) {
            ergebnis.next();
            return ergebnis.getBoolean(1);
        }
    }

    private static String wert(Statement befehl, String sql) throws SQLException {
        try (ResultSet ergebnis = befehl.executeQuery(sql)) {
            ergebnis.next();
            return ergebnis.getString(1);
        }
    }
}
