package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterJahresfreigabe;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterPlatzhalter;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.decorator.Decorator;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerSichtfilterDatenbankTest {
    @Inject
    Instance<EntityManager> entityManager;

    @Inject
    SteuerSichtfilter eingesteckterFilter;

    @Inject
    AgroalDataSource datenbank;

    @Test
    void cdiVerwendetDenKanonischenSichtfilter() {
        assertThat(Arc.container().beanManager().getBeans(SteuerSichtfilter.class))
                .anyMatch(bean -> bean.getBeanClass().equals(SteuerSichtfilterPlatzhalter.class));
        assertThat(SteuerSichtfilterJahresfreigabe.class.isAnnotationPresent(Decorator.class)).isTrue();
        assertThat(eingesteckterFilter).isNotNull();
    }

    @Test
    void aktuelleBestaetigteMarkierungWirdVorDerAggregationGeprueft() {
        QuarkusTransaction.requiringNew().run(() -> {
            EntityManager em = entityManager.get();
            String vorherigeZeitgrenze = (String) em.createNativeQuery("select current_setting('statement_timeout')")
                    .getSingleResult();
            em.createNativeQuery("create temporary table dokument (id uuid, status text) on commit drop").executeUpdate();
            em.createNativeQuery("create temporary table konfiguration_version (version int) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("create temporary table steuer_jahresfreigabe (id int) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("create temporary table steuer_markierung (id uuid, dokument_id uuid) on commit drop")
                    .executeUpdate();
            em.createNativeQuery("""
                    create temporary table steuer_markierung_version
                        (markierung_id uuid, version int, steuerjahr int, status text, kategorie_code text)
                        on commit drop
                    """).executeUpdate();

            UUID dokument = UUID.randomUUID();
            UUID markierung = UUID.randomUUID();
            em.createNativeQuery("insert into dokument values (:id, 'ARCHIVIERT')")
                    .setParameter("id", dokument).executeUpdate();
            em.createNativeQuery("insert into steuer_markierung values (:id, :dokument)")
                    .setParameter("id", markierung).setParameter("dokument", dokument).executeUpdate();
            em.createNativeQuery("""
                    insert into steuer_markierung_version values
                        (:id, 1, 2025, 'BESTAETIGT', 'SYNTHETISCH'),
                        (:id, 2, 2025, 'ABGELEHNT', 'SYNTHETISCH')
                    """).setParameter("id", markierung).executeUpdate();
            var filter = filter();
            assertThatCode(() -> filter.pruefen(SteuerAktion.A32, 2025)).doesNotThrowAnyException();
            assertThat(em.createNativeQuery("select current_setting('statement_timeout')").getSingleResult())
                    .isEqualTo(vorherigeZeitgrenze);
            em.createNativeQuery("""
                    insert into steuer_markierung_version values (:id, 3, 2025, 'BESTAETIGT', 'SYNTHETISCH')
                    """).setParameter("id", markierung).executeUpdate();
            assertThatThrownBy(() -> filter.pruefen(SteuerAktion.A32, 2025)).isInstanceOf(FachFehler.class);
        });
    }

    @Test
    void firmenmandantOhneSteuerabschnittBleibtSichtbar() throws SQLException {
        String schema = "test_i916d_" + UUID.randomUUID().toString().replace("-", "");
        UUID dokument = UUID.randomUUID();
        try (Connection verbindung = datenbank.getConnection(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema " + schema);
            try {
                sql.execute("create table " + schema
                        + ".dokument (id uuid, bestaetigt timestamptz, erstellt_von text, "
                        + "vertraulichkeit text, person_benutzer text)");
                sql.execute("create table " + schema + ".konfiguration_version (version int, inhalt jsonb)");
                sql.execute("create table " + schema + ".steuer_markierung (id uuid, dokument_id uuid)");
                sql.execute("create table " + schema
                        + ".steuer_markierung_version (markierung_id uuid, version int, steuerjahr int, status text)");
                sql.execute("create table " + schema
                        + ".steuer_jahresfreigabe (id bigint, jahr int, treuhaender_id text, widerrufen_am timestamptz)");
                sql.execute("set search_path to " + schema);
                sql.execute("insert into konfiguration_version values (1, '{\"version\":1,\"einstellungen\":{}}')");
                try (PreparedStatement einfuegen = verbindung.prepareStatement(
                        "insert into dokument values (?, now(), 'synthetisch', 'NORMAL', null)")) {
                    einfuegen.setObject(1, dokument);
                    einfuegen.executeUpdate();
                }

                var regel = SichtregelSql.dokument(
                        Sichtregel.fuer(new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER)), "d");
                String praedikat = regel.bedingung().replace(":jahresfreigabeBenutzer", "?");
                try (PreparedStatement abfrage = verbindung.prepareStatement(
                        "select count(*) from dokument d where " + praedikat)) {
                    abfrage.setString(1, "synthetischer-treuhaender");
                    try (var ergebnis = abfrage.executeQuery()) {
                        assertThat(ergebnis.next()).isTrue();
                        assertThat(ergebnis.getInt(1)).isEqualTo(1);
                    }
                }
            } finally {
                sql.execute("drop schema " + schema + " cascade");
            }
        }
    }

    @Test
    void gleichzeitigeJahrespruefungenKoennenDanachBeideSchreiben() throws Exception {
        String schema = "test_i916_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema " + schema);
            try {
                sql.execute("create table " + schema + ".dokument (id uuid, status text)");
                sql.execute("create table " + schema + ".konfiguration_version (version int)");
                sql.execute("create table " + schema + ".steuer_jahresfreigabe (id int)");
                sql.execute("create table " + schema + ".steuer_markierung (id uuid, dokument_id uuid)");
                sql.execute("create table " + schema + ".steuer_markierung_version "
                        + "(markierung_id uuid, version int, steuerjahr int, status text, kategorie_code text)");
                CountDownLatch geprueft = new CountDownLatch(2);
                try (var threads = Executors.newFixedThreadPool(2)) {
                    var erste = threads.submit(() -> pruefenUndSchreiben(schema, geprueft));
                    var zweite = threads.submit(() -> pruefenUndSchreiben(schema, geprueft));
                    erste.get(15, TimeUnit.SECONDS);
                    zweite.get(15, TimeUnit.SECONDS);
                }
                try (var zeilen = sql.executeQuery("select count(*) from " + schema + ".steuer_markierung_version")) {
                    assertThat(zeilen.next()).isTrue();
                    assertThat(zeilen.getInt(1)).isEqualTo(2);
                }
            } finally {
                sql.execute("drop schema " + schema + " cascade");
            }
        }
    }

    @Test
    void jahrespruefungBlockiertKeineDokumentuploads() throws Exception {
        String schema = "test_i916_upload_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection verbindung = datenbank.getConnection(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema " + schema);
            try {
                sql.execute("create table " + schema + ".dokument (id uuid, status text)");
                sql.execute("create table " + schema + ".konfiguration_version (version int)");
                sql.execute("create table " + schema + ".steuer_jahresfreigabe (id int)");
                sql.execute("create table " + schema + ".steuer_markierung (id uuid, dokument_id uuid)");
                sql.execute("create table " + schema + ".steuer_markierung_version "
                        + "(markierung_id uuid, version int, steuerjahr int, status text, kategorie_code text)");
                String vorherigeSperrfrist;
                try (var einstellung = sql.executeQuery("select current_setting('lock_timeout')")) {
                    einstellung.next();
                    vorherigeSperrfrist = einstellung.getString(1);
                }
                CountDownLatch geprueft = new CountDownLatch(1);
                CountDownLatch fortsetzen = new CountDownLatch(1);
                try (var threads = Executors.newSingleThreadExecutor()) {
                    var pruefung = threads.submit(() -> pruefenUndWarten(schema, geprueft, fortsetzen));
                    assertThat(geprueft.await(5, TimeUnit.SECONDS)).isTrue();
                    verbindung.setAutoCommit(false);
                    try {
                        sql.execute("set local lock_timeout = '1s'");
                        sql.execute("insert into " + schema + ".dokument values ('" + UUID.randomUUID()
                                + "', 'NEU')");
                        verbindung.commit();
                    } finally {
                        verbindung.rollback();
                        verbindung.setAutoCommit(true);
                    }
                    try (var einstellung = sql.executeQuery("select current_setting('lock_timeout')")) {
                        einstellung.next();
                        assertThat(einstellung.getString(1)).isEqualTo(vorherigeSperrfrist);
                    }
                    fortsetzen.countDown();
                    pruefung.get(5, TimeUnit.SECONDS);
                } finally {
                    fortsetzen.countDown();
                }
            } finally {
                sql.execute("drop schema " + schema + " cascade");
            }
        }
    }

    private void pruefenUndWarten(String schema, CountDownLatch geprueft, CountDownLatch fortsetzen) {
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                sql.execute("set local search_path to " + schema);
                filter(jdbcEntityManager(verbindung)).pruefen(SteuerAktion.A32, 2025);
                geprueft.countDown();
                if (!fortsetzen.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Test wurde nicht fortgesetzt");
                }
                verbindung.commit();
            } catch (Exception e) {
                verbindung.rollback();
                throw e;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private void pruefenUndSchreiben(String schema, CountDownLatch geprueft) {
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                sql.execute("set local search_path to " + schema);
                sql.execute("set local lock_timeout = '8s'");
                filter(jdbcEntityManager(verbindung)).pruefen(SteuerAktion.A32, 2025);
                geprueft.countDown();
                geprueft.await(2, TimeUnit.SECONDS);
                sql.execute("insert into steuer_markierung_version values ('" + UUID.randomUUID()
                        + "', 1, 2025, 'BESTAETIGT', 'SYNTHETISCH')");
                verbindung.commit();
            } catch (Exception e) {
                verbindung.rollback();
                throw e;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private Instance<EntityManager> jdbcEntityManager(Connection verbindung) {
        EntityManager em = (EntityManager) Proxy.newProxyInstance(EntityManager.class.getClassLoader(),
                new Class<?>[]{EntityManager.class}, (proxy, methode, args) -> {
                    if (!methode.getName().equals("createNativeQuery")) {
                        throw new UnsupportedOperationException(methode.getName());
                    }
                    String text = (String) args[0];
                    String[] zeitgrenze = new String[1];
                    return Proxy.newProxyInstance(Query.class.getClassLoader(), new Class<?>[]{Query.class},
                            (query, aufruf, parameter) -> switch (aufruf.getName()) {
                                case "executeUpdate" -> {
                                    try (Statement sql = verbindung.createStatement()) {
                                        sql.execute(text);
                                        yield 0;
                                    }
                                }
                                case "setParameter" -> {
                                    if ("zeitgrenze".equals(parameter[0])) {
                                        zeitgrenze[0] = parameter[1].toString();
                                    }
                                    yield query;
                                }
                                case "getSingleResult" -> {
                                    try (Statement sql = verbindung.createStatement();
                                         var zeilen = sql.executeQuery(text.replace(":zeitgrenze",
                                                 "'" + zeitgrenze[0] + "'"))) {
                                        assertThat(zeilen.next()).isTrue();
                                        yield zeilen.getObject(1);
                                    }
                                }
                                case "getResultList" -> {
                                    try (var sql = verbindung.prepareStatement(text.replace(":jahr", "?"))) {
                                        sql.setInt(1, 2025);
                                        try (var zeilen = sql.executeQuery()) {
                                            assertThat(zeilen.next()).isFalse();
                                            yield List.of();
                                        }
                                    }
                                }
                                default -> throw new UnsupportedOperationException(aufruf.getName());
                            });
                });
        return (Instance<EntityManager>) Proxy.newProxyInstance(Instance.class.getClassLoader(),
                new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("get")) return em;
                    throw new UnsupportedOperationException(methode.getName());
                });
    }

    private SteuerSichtfilterJahresfreigabe filter() {
        return filter(entityManager);
    }

    private SteuerSichtfilterJahresfreigabe filter(Instance<EntityManager> em) {
        JahresfreigabeRepository freigaben = new JahresfreigabeRepository() {
            @Override
            public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
                return Optional.empty();
            }

            @Override
            public List<Jahresfreigabe> aktiveFreigaben(MandantCode mandant) {
                return List.of();
            }

            @Override
            public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
                throw new UnsupportedOperationException();
            }
        };
        DokumentRepository dokumente = (DokumentRepository) Proxy.newProxyInstance(
                DokumentRepository.class.getClassLoader(), new Class<?>[]{DokumentRepository.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("finden")) {
                        return args[0] instanceof Collection<?> ? List.of() : Optional.empty();
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        var sichtpruefung = new SteuerSichtpruefung(freigaben, dokumente,
                new TestSteuerkategorienAbfrage(code -> Optional.of(Vertraulichkeit.NORMAL)));
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> switch (methode.getName()) {
                    case "getRoles" -> Set.of("inhaber");
                    case "getPrincipal" -> (Principal) () -> "synthetisch";
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        var berechtigung = new Berechtigung((benutzer, id) -> true, (benutzer, rolle, aktion, id, grund) -> { });
        return new SteuerSichtfilterJahresfreigabe((aktion, jahr) -> { }, identitaet, sichtpruefung, em, berechtigung);
    }
}
