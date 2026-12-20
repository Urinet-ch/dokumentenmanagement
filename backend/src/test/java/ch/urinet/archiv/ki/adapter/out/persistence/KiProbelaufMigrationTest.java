package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.adapter.in.kommando.KiProbelaufKommando;
import ch.urinet.archiv.ki.application.KiProbelaufVerwaltung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Bewertung;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.agroal.api.AgroalDataSource;
import jakarta.inject.Inject;
import liquibase.Scope;
import liquibase.command.CommandScope;
import liquibase.command.core.UpdateCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import liquibase.ui.LoggerUIService;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class KiProbelaufMigrationTest {

    @Inject
    JdbcKiProbelauf proben;

    @Inject
    MandantKontext kontext;

    @Inject
    KiProbelaufKommando kommando;

    @Inject
    AgroalDataSource datenquelle;

    private static final String CHANGELOG = "db/mandant/changesets/229-ki-probelauf.xml";
    private static final String RUECKWAERTS = "db/mandant/changesets/235-ki-probelauf-rueckwaerts.xml";
    private static final String ANNAHME = "db/mandant/changesets/240-ki-probelauf-annahme.xml";
    private static final String ANNAHME_SCHUTZ = "db/mandant/changesets/241-ki-probelauf-annahme-schutz.xml";
    private static final UUID PROBE_DOKUMENT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID NORMALES_DOKUMENT = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final List<String> OBJEKTE = List.of(
            "ki_probelauf", "ki_probelauf_feld", "ki_probelauf_dokument", "ki_probelauf_bewertung",
            "ki_probelauf_ereignis", "ki_probelauf_aktiv_uq", "ki_probelauf_dokument_dokument_idx");

    @Test
    void changeset229LaesstSichAnwendenZurueckrollenUndErneutAnwenden() throws Exception {
        String schema = "test_ki_probelauf_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = verbinden()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                sql.execute("create schema " + schema);
                sql.execute("set search_path to " + schema);
                sql.execute("create table dokument (id uuid primary key, ki_vorschlag jsonb)");
            }
            verbindung.commit();
            try {
                aendern(verbindung, schema, "updateCount", CHANGELOG);
                aendern(verbindung, schema, "updateCount", RUECKWAERTS);
                aendern(verbindung, schema, "updateCount", ANNAHME);
                aendern(verbindung, schema, "updateCount", ANNAHME_SCHUTZ);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
                assertThat(vorhanden(verbindung, schema, "dokument")).isTrue();
                befuellen(verbindung, schema);
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("insert into " + schema
                            + ".ki_probelauf_annahme (lauf_id, wer, felder) "
                            + "select id, 'test', '[\"titel\"]'::jsonb from " + schema + ".ki_probelauf");
                }
                verbindung.commit();

                aendern(verbindung, schema, "rollbackCount", ANNAHME_SCHUTZ);
                aendern(verbindung, schema, "rollbackCount", ANNAHME);
                aendern(verbindung, schema, "rollbackCount", RUECKWAERTS);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
                assertThat(vorschlagIstNull(verbindung, schema, PROBE_DOKUMENT)).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, NORMALES_DOKUMENT)).isFalse();
                aendern(verbindung, schema, "rollbackCount", CHANGELOG);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isFalse());
                assertThat(vorhanden(verbindung, schema, "dokument")).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, PROBE_DOKUMENT)).isTrue();
                assertThat(vorschlagIstNull(verbindung, schema, NORMALES_DOKUMENT)).isFalse();
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select count(*) from " + schema + ".ki_probelauf_annahme")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getInt(1)).isEqualTo(1);
                }

                aendern(verbindung, schema, "updateCount", CHANGELOG);
                aendern(verbindung, schema, "updateCount", RUECKWAERTS);
                aendern(verbindung, schema, "updateCount", ANNAHME);
                aendern(verbindung, schema, "updateCount", ANNAHME_SCHUTZ);
                verbindung.commit();
                assertThat(OBJEKTE).allSatisfy(objekt -> assertThat(vorhanden(verbindung, schema, objekt)).isTrue());
            } finally {
                verbindung.rollback();
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("drop schema if exists " + schema + " cascade");
                }
                verbindung.commit();
            }
        }
    }

    @Test
    void auswertungUndBereinigungSindMandantengetrenntUndErhaltenBewertungen() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        MandantCode erster = new MandantCode("test-" + suffix + "-eins");
        MandantCode zweiter = new MandantCode("test-" + suffix + "-zwei");
        try (Connection verbindung = verbinden()) {
            verbindung.setAutoCommit(false);
            try {
                for (MandantCode mandant : List.of(erster, zweiter)) {
                    try (Statement sql = verbindung.createStatement()) {
                        sql.execute("create schema " + mandant.schema());
                        sql.execute("create table " + mandant.schema()
                                + ".dokument (id uuid primary key, ki_vorschlag jsonb)");
                    }

                    verbindung.commit();
                    aendern(verbindung, mandant.schema(), "updateCount", CHANGELOG);
                    aendern(verbindung, mandant.schema(), "updateCount", ANNAHME);
                    befuellen(verbindung, mandant.schema());
                    verbindung.commit();
                }
                UUID lauf;
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select id from " + erster.schema() + ".ki_probelauf")) {
                    assertThat(zeile.next()).isTrue();
                    lauf = zeile.getObject(1, UUID.class);
                }
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("insert into " + erster.schema() + ".ki_probelauf_feld (lauf_id, art, feld)"
                            + " values ('" + lauf + "', 'ANDERE', 'zusatz.unbenutzt')");
                    sql.executeUpdate("update " + erster.schema() + ".dokument set ki_vorschlag = "
                            + "ki_vorschlag || '{\"titel\":\"synthetisch\"}'::jsonb where id = '" + PROBE_DOKUMENT + "'");
                    for (int i = 0; i < 19; i++) {
                        UUID dokument = UUID.randomUUID();
                        sql.executeUpdate("insert into " + erster.schema() + ".dokument (id, ki_vorschlag) values ('"
                                + dokument + "', '{\"probe\":true,\"probeLauf\":\"" + lauf
                                + "\",\"art\":\"TESTART\",\"titel\":\"synthetisch\"}')");
                        sql.executeUpdate("insert into " + erster.schema()
                                + ".ki_probelauf_dokument (lauf_id, dokument_id) values ('"
                                + lauf + "', '" + dokument + "')");
                        sql.executeUpdate("insert into " + erster.schema()
                                + ".ki_probelauf_bewertung (lauf_id, dokument_id, feld, bewertung) values ('"
                                + lauf + "', '" + dokument + "', 'titel', 'UNVERAENDERT')");
                    }
                }
                verbindung.commit();

                var auswertung = imMandanten(erster, () -> proben.auswerten(lauf, 1));
                assertThat(auswertung.ohneErgebnis()).isZero();
                assertThat(auswertung.felder()).anySatisfy(feld -> {
                    assertThat(feld.feld()).isEqualTo("titel");
                    assertThat(feld.bestanden()).isTrue();
                });
                assertThat(auswertung.felder()).anySatisfy(feld -> {
                    assertThat(feld.feld()).isEqualTo("zusatz.unbenutzt");
                    assertThat(feld.bewertbar()).isFalse();
                    assertThat(feld.bestanden()).isFalse();
                });
                assertThat(auswertung.abnahmeFaehig()).isFalse();
                assertThat(auswertung.mitAnnahmeAbnahmeFaehig()).isTrue();
                var config = new Konfiguration(1, null, List.of(), List.of(), List.of(),
                        new Konfiguration.KiTexte("", "", false));
                var verwaltung = new KiProbelaufVerwaltung(proben, () -> config);
                assertThatThrownBy(() -> imMandanten(erster, () -> QuarkusTransaction.requiringNew().call(() -> {
                    verwaltung.abnahmeVerifizieren(lauf.toString(), List.of(), "test");
                    return null;
                }))).hasRootCauseInstanceOf(ch.urinet.archiv.gemeinsam.domain.FachFehler.class);
                assertThatThrownBy(() -> imMandanten(zweiter, () -> QuarkusTransaction.requiringNew().call(() -> {
                    verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.unbenutzt"), "test");
                    return null;
                }))).hasRootCauseInstanceOf(ch.urinet.archiv.gemeinsam.domain.FachFehler.class);
                assertThatThrownBy(() -> imMandanten(erster, () -> QuarkusTransaction.requiringNew().call(() -> {
                    verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.unbenutzt"), "test");
                    throw new IllegalStateException("Testabbruch");
                }))).hasRootCauseInstanceOf(IllegalStateException.class);
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select count(*) from " + erster.schema()
                             + ".ki_probelauf_annahme")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getInt(1)).isZero();
                }
                imMandanten(erster, () -> QuarkusTransaction.requiringNew().call(() -> {
                    verwaltung.abnahmeVerifizieren(lauf.toString(), List.of("zusatz.unbenutzt"), "test");
                    return null;
                }));
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select wer, felder::text, zeit is not null from "
                             + erster.schema() + ".ki_probelauf_annahme")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getString(1)).isEqualTo("test");
                    assertThat(zeile.getString(2)).contains("zusatz.unbenutzt");
                    assertThat(zeile.getBoolean(3)).isTrue();
                }
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select count(*) from " + zweiter.schema()
                             + ".ki_probelauf_annahme")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getInt(1)).isZero();
                }
                verbindung.commit();
                aendern(verbindung, erster.schema(), "rollbackCount", ANNAHME);
                verbindung.commit();
                aendern(verbindung, erster.schema(), "updateCount", ANNAHME);
                verbindung.commit();
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select count(*) from " + erster.schema()
                             + ".ki_probelauf_annahme")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getInt(1)).isEqualTo(1);
                }
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + erster.schema() + ".ki_probelauf set status = 'OFFEN'");
                }
                verbindung.commit();
                assertThat(imMandanten(erster, () -> proben.probeVorschlaegeBereinigen(false)).offeneLaeufe())
                        .isEqualTo(1);
                assertThatThrownBy(() -> imMandanten(erster, () -> proben.probeVorschlaegeBereinigen(true)))
                        .hasRootCauseInstanceOf(ch.urinet.archiv.gemeinsam.domain.FachFehler.class);
                assertThat(vorschlagIstNull(verbindung, erster.schema(), PROBE_DOKUMENT)).isFalse();
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + erster.schema() + ".ki_probelauf set status = 'GRENZE_ERREICHT'");
                }
                verbindung.commit();
                assertThatThrownBy(() -> imMandanten(erster, () -> proben.probeVorschlaegeBereinigen(true)))
                        .hasRootCauseInstanceOf(ch.urinet.archiv.gemeinsam.domain.FachFehler.class);
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + erster.schema() + ".ki_probelauf set status = 'ABGEBROCHEN'");
                }
                verbindung.commit();
                assertThat(imMandanten(erster, () -> proben.probeVorschlaegeBereinigen(false)).vorschlaege()).isEqualTo(20);
                assertThat(vorschlagIstNull(verbindung, erster.schema(), PROBE_DOKUMENT)).isFalse();
                assertThat(bereinigung(erster, true)).contains(erster.schema(), "entfernt 20 Probevorschläge");
                assertThat(imMandanten(erster, () -> proben.probeVorschlaegeBereinigen(false)).vorschlaege()).isZero();
                assertThat(imMandanten(zweiter, () -> proben.probeVorschlaegeBereinigen(false)).vorschlaege()).isEqualTo(1);
                assertThat(vorschlagIstNull(verbindung, erster.schema(), NORMALES_DOKUMENT)).isFalse();
                assertThat(vorschlagIstNull(verbindung, zweiter.schema(), PROBE_DOKUMENT)).isFalse();
                try (Statement sql = verbindung.createStatement();
                     ResultSet zeile = sql.executeQuery("select count(*) from " + erster.schema()
                             + ".ki_probelauf_bewertung")) {
                    assertThat(zeile.next()).isTrue();
                    assertThat(zeile.getInt(1)).isEqualTo(20);
                }
                assertThat(bereinigung(zweiter, true)).contains(zweiter.schema(), "entfernt 1 Probevorschläge");
                assertThat(bereinigung(zweiter, false)).contains(zweiter.schema(), "gefunden 0 Probevorschläge");
            } finally {
                verbindung.rollback();
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("drop schema if exists " + erster.schema() + " cascade");
                    sql.execute("drop schema if exists " + zweiter.schema() + " cascade");
                }

                verbindung.commit();
            }
        }
    }

    @Test
    void nichtAnwendbarMitVorschlagWirdGezaehltUndNichtAngenommen() throws Exception {
        MandantCode mandant = new MandantCode("test-bewertung-" + UUID.randomUUID().toString().substring(0, 8));
        String schema = mandant.schema();
        try (Connection verbindung = verbinden()) {
            verbindung.setAutoCommit(false);
            try {
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("create schema " + schema);
                    sql.execute("create table " + schema + ".dokument (id uuid primary key, ki_vorschlag jsonb)");
                }
                verbindung.commit();
                aendern(verbindung, schema, "updateCount", CHANGELOG);
                befuellen(verbindung, schema);
                UUID lauf;
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + schema + ".dokument set ki_vorschlag = ki_vorschlag "
                            + "|| '{\"titel\":\"synthetisch\"}'::jsonb where id = '" + PROBE_DOKUMENT + "'");
                    sql.executeUpdate("update " + schema
                            + ".ki_probelauf_bewertung set bewertung = 'NICHT_ANWENDBAR'");
                    try (ResultSet zeile = sql.executeQuery("select id from " + schema + ".ki_probelauf")) {
                        assertThat(zeile.next()).isTrue();
                        lauf = zeile.getObject(1, UUID.class);
                    }
                }
                verbindung.commit();
                var auswertung = imMandanten(mandant, () -> proben.auswerten(lauf, 1));
                assertThat(auswertung.nichtBeurteilteFelder()).isEmpty();
                assertThat(auswertung.felder()).singleElement().satisfies(feld -> {
                    assertThat(feld.nichtAnwendbarMitVorschlag()).isEqualTo(1);
                    assertThat(feld.grundNichtBeurteilt()).contains("Vorschlag vorhanden");
                    assertThat(feld.annehmbar()).isFalse();
                });
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + schema + ".dokument set ki_vorschlag = ki_vorschlag - 'titel' "
                            + "where id = '" + PROBE_DOKUMENT + "'");
                }
                verbindung.commit();
                var ohneVorschlag = imMandanten(mandant, () -> proben.auswerten(lauf, 1));
                assertThat(ohneVorschlag.nichtBeurteilteFelder()).containsExactly("titel");
                assertThat(ohneVorschlag.mitAnnahmeAbnahmeFaehig()).isFalse();
            } finally {
                verbindung.rollback();
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("drop schema if exists " + schema + " cascade");
                }
                verbindung.commit();
            }
        }
    }

    @Test
    void auswertungWartetAufGleichzeitigeBewertung() throws Exception {
        MandantCode mandant = new MandantCode("test-sperre-" + UUID.randomUUID().toString().substring(0, 8));
        String schema = mandant.schema();
        try (Connection verbindung = verbinden()) {
            verbindung.setAutoCommit(false);
            try {
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("create schema " + schema);
                    sql.execute("create table " + schema + ".dokument (id uuid primary key, ki_vorschlag jsonb)");
                }
                verbindung.commit();
                aendern(verbindung, schema, "updateCount", CHANGELOG);
                befuellen(verbindung, schema);
                UUID lauf;
                try (Statement sql = verbindung.createStatement()) {
                    sql.executeUpdate("update " + schema + ".dokument set ki_vorschlag = ki_vorschlag "
                            + "|| '{\"titel\":\"synthetisch\"}'::jsonb where id = '" + PROBE_DOKUMENT + "'");
                    sql.executeUpdate("delete from " + schema + ".ki_probelauf_bewertung");
                    try (ResultSet zeile = sql.executeQuery("select id from " + schema + ".ki_probelauf")) {
                        assertThat(zeile.next()).isTrue();
                        lauf = zeile.getObject(1, UUID.class);
                    }
                }
                verbindung.commit();
                var dokumentGesperrt = new CountDownLatch(1);
                var fortsetzen = new CountDownLatch(1);
                try (var worker = Executors.newFixedThreadPool(2)) {
                    var bewertung = worker.submit(() -> kontext.mit(mandant,
                            () -> QuarkusTransaction.requiringNew().call(() -> {
                                try (Connection tx = datenquelle.getConnection();
                                     var sperre = tx.prepareStatement(
                                             "select id from " + schema + ".dokument where id = ? for update")) {
                                    sperre.setObject(1, PROBE_DOKUMENT);
                                    sperre.execute();
                                    dokumentGesperrt.countDown();
                                    if (!fortsetzen.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Zeitgrenze beim Test");
                                    }
                                    return proben.bewerten(mandant, PROBE_DOKUMENT,
                                            Map.of("titel", Bewertung.UNVERAENDERT));
                                }
                            })));
                    assertThat(dokumentGesperrt.await(10, TimeUnit.SECONDS)).isTrue();
                    var auswertung = worker.submit(() -> kontext.mit(mandant, () -> proben.auswerten(lauf, 1)));
                    try {
                        boolean gesperrt = false;
                        long ende = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                        try (Connection pruefung = verbinden();
                             var abfrage = pruefung.prepareStatement(
                                     "select pg_try_advisory_xact_lock(hashtext('ki_probelauf'), hashtext(?))")) {
                            abfrage.setString(1, schema);
                            while (System.nanoTime() < ende && !gesperrt) {
                                try (ResultSet zeile = abfrage.executeQuery()) {
                                    zeile.next();
                                    gesperrt = !zeile.getBoolean(1);
                                }
                                if (!gesperrt) {
                                    Thread.sleep(20);
                                }
                            }
                        }
                        assertThat(gesperrt).isTrue();
                    } finally {
                        fortsetzen.countDown();
                    }
                    assertThat(bewertung.get(10, TimeUnit.SECONDS)).isTrue();
                    assertThat(auswertung.get(10, TimeUnit.SECONDS).felder())
                            .anySatisfy(feld -> {
                                assertThat(feld.feld()).isEqualTo("titel");
                                assertThat(feld.unveraendert()).isEqualTo(1);
                                assertThat(feld.fehlend()).isZero();
                            });
                }
            } finally {
                verbindung.rollback();
                try (Statement sql = verbindung.createStatement()) {
                    sql.execute("drop schema if exists " + schema + " cascade");
                }
                verbindung.commit();
            }
        }
    }

    private <T> T imMandanten(MandantCode code, Supplier<T> arbeit) throws Exception {
        try (var worker = Executors.newSingleThreadExecutor()) {
            return worker.submit(() -> kontext.mit(code, arbeit)).get();
        }
    }

    private String bereinigung(MandantCode code, boolean ausfuehren) throws Exception {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        List<String> argumente = ausfuehren ? List.of("bereinigen", code.wert(), "--ausfuehren")
                : List.of("bereinigen", code.wert());
        try (var worker = Executors.newSingleThreadExecutor(); PrintStream aus = new PrintStream(ausgabe)) {
            assertThat(worker.submit(() -> kommando.ausfuehren(argumente, aus, aus)).get()).isZero();
        }
        return ausgabe.toString();
    }

    private static void befuellen(Connection verbindung, String schema) throws SQLException {
        UUID lauf = UUID.randomUUID();
        try (Statement sql = verbindung.createStatement()) {
            sql.executeUpdate("insert into " + schema + ".ki_probelauf "
                    + "(id, status, max_dokumente, ablauf_zeitpunkt, konfiguration_version, gestartet_von) "
                    + "values ('" + lauf + "', 'ABGEBROCHEN', 20, now() + interval '1 day', 1, 'test')");
            sql.executeUpdate("insert into " + schema + ".dokument (id, ki_vorschlag) values ('" + PROBE_DOKUMENT
                    + "', '{\"probe\":true,\"probeLauf\":\"" + lauf + "\",\"art\":\"TESTART\"}')");
            sql.executeUpdate("insert into " + schema + ".dokument (id, ki_vorschlag) values ('" + NORMALES_DOKUMENT
                    + "', '{\"art\":\"TESTART\",\"titel\":\"normal\"}')");
            sql.executeUpdate("insert into " + schema + ".ki_probelauf_feld (lauf_id, art, feld) values ('"
                    + lauf + "', 'TESTART', 'titel')");
            sql.executeUpdate("insert into " + schema + ".ki_probelauf_dokument (lauf_id, dokument_id) values ('"
                    + lauf + "', '" + PROBE_DOKUMENT + "')");
            sql.executeUpdate("insert into " + schema
                    + ".ki_probelauf_bewertung (lauf_id, dokument_id, feld, bewertung) values ('"
                    + lauf + "', '" + PROBE_DOKUMENT + "', 'titel', 'UNVERAENDERT')");
            sql.executeUpdate("insert into " + schema
                    + ".ki_probelauf_ereignis (lauf_id, aktion, wer) values ('"
                    + lauf + "', 'GESTARTET', 'test')");
        }
    }

    private static void aendern(Connection verbindung, String schema, String kommando, String changelog) throws Exception {
        var datenbank = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(new JdbcConnection(verbindung));
        datenbank.setDefaultSchemaName(schema);
        datenbank.setLiquibaseSchemaName(schema);
        Scope.child(Map.of(
                Scope.Attr.resourceAccessor.name(),
                new ClassLoaderResourceAccessor(KiProbelaufMigrationTest.class.getClassLoader()),
                Scope.Attr.ui.name(), new LoggerUIService()), () ->
                new CommandScope(kommando)
                        .addArgumentValue("count", 1)
                        .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, datenbank)
                        .addArgumentValue(UpdateCommandStep.CHANGELOG_FILE_ARG, changelog)
                        .execute());
    }

    private static boolean vorhanden(Connection verbindung, String schema, String objekt) throws SQLException {
        try (var abfrage = verbindung.prepareStatement("select to_regclass(?) is not null")) {
            abfrage.setString(1, schema + "." + objekt);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getBoolean(1);
            }
        }
    }

    private static boolean vorschlagIstNull(Connection verbindung, String schema, UUID dokument) throws SQLException {
        try (var abfrage = verbindung.prepareStatement(
                "select ki_vorschlag is null from " + schema + ".dokument where id = ?")) {
            abfrage.setObject(1, dokument);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getBoolean(1);
            }
        }
    }

    private static Connection verbinden() throws SQLException {
        var config = ConfigProvider.getConfig();
        return DriverManager.getConnection(config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class),
                config.getValue("quarkus.datasource.password", String.class));
    }
}
