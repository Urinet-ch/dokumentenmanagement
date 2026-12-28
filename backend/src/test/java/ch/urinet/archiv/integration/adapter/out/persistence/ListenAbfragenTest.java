package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.kontakt.application.KontaktVerwaltung;
import ch.urinet.archiv.kontakt.domain.KontaktAngaben;
import ch.urinet.archiv.kontakt.domain.KontaktTyp;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.adapter.in.rest.SteuerUebersichtResource;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerMarkierungRepository;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.application.SteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.security.Principal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static io.restassured.RestAssured.given;

@QuarkusTest
@Isolated
class ListenAbfragenTest {

    private static final Logger LOG = Logger.getLogger(ListenAbfragenTest.class);
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final SteuerKategorie KATEGORIE =
            new SteuerKategorie("LISTEN_PROBE", "Synthetische Listenprobe", SteuerBereich.PRIVAT, "v1");

    private record Messung<T>(T ergebnis, long abfragen) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    MandantKontext kontext;

    @Inject
    EntityManager em;

    @Inject
    KontaktVerwaltung kontaktVerwaltung;

    @Inject
    ZugriffProtokoll zugriffProtokoll;

    @Inject
    JdbcSteuerMarkierungRepository steuerMarkierungen;

    @Inject
    JdbcSteuerUebersicht steuerUebersichtAbfrage;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<UUID> archivDokumente = new ArrayList<>();
    private final List<UUID> eingangDokumente = new ArrayList<>();
    private final List<UUID> kontaktIds = new ArrayList<>();
    private final String lauf = UUID.randomUUID().toString().replace("-", "");
    private final String wort = "listenprobe" + lauf;
    private final String benutzer = "listenprobe-" + lauf;
    private final int steuerjahr = 7000 + Math.floorMod(lauf.hashCode(), 2000);
    private SqlAbfragenZaehler sqlZaehler;
    private Statistics statistik;
    private String inhaberToken;

    @BeforeEach
    void datenAnlegen() throws Exception {
        AgroalDataSource original = ClientProxy.unwrap(datenbank.get());
        sqlZaehler = new SqlAbfragenZaehler(original);
        QuarkusMock.installMockForType(sqlZaehler.datenquelle(), AgroalDataSource.class);
        inhaberToken = Testanmeldung.token("inhaber-urinet");

        if (!mandantVorhanden()) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
        for (int i = 0; i < 50; i++) {
            archivDokumente.add(Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                    MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT")));
            eingangDokumente.add(Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                    MANDANT.wert(), null, "NORMAL", false, benutzer, null, "EINGANGSKORB")));
        }
        eingangDokumenteSortieren();
        archivDatenAktualisieren();
        kontakteAnlegen();
        protokollDatenAnlegen();
        steuerMarkierungenAnlegen();
        statistik = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistik.setStatisticsEnabled(true);
    }

    @AfterEach
    void datenBereinigen() throws SQLException {
        if (sqlZaehler != null) {
            sqlZaehler.deaktivieren();
        }
        if (statistik != null) {
            statistik.clear();
        }
        if (!kontaktIds.isEmpty()) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + MANDANT.schema() + ".kontakt where id = any (?)")) {
                loeschen.setArray(1, verbindung.createArrayOf("uuid", kontaktIds.toArray()));
                loeschen.executeUpdate();
            }
        }
        Testdokumente.loeschen(datenbank.get(), MANDANT.wert(), archivDokumente);
        Testdokumente.loeschen(datenbank.get(), MANDANT.wert(), eingangDokumente);
        protokollDatenLoeschen();
        worker.shutdown();
        try {
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) {
                worker.shutdownNow();
            }
        } catch (InterruptedException e) {
            worker.shutdownNow();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Test-Worker nicht beendet", e);
        }
    }

    @Test
    void dokumentlisteHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        messenRessource(() -> dokumenteSuchen(null, 50));
        messenRessource(() -> dokumenteSuchen(null, 5));
        Messung<Integer> fuenf = messenRessource(() -> dokumenteSuchen(null, 5));
        Messung<Integer> fuenfzig = messenRessource(() -> dokumenteSuchen(null, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Dokumentliste", fuenf, fuenfzig);
    }

    @Test
    void sucheHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        messenRessource(() -> dokumenteSuchen(wort, 50));
        messenRessource(() -> dokumenteSuchen(wort, 5));
        Messung<Integer> fuenf = messenRessource(() -> dokumenteSuchen(wort, 5));
        Messung<Integer> fuenfzig = messenRessource(() -> dokumenteSuchen(wort, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Suche", fuenf, fuenfzig);
    }

    @Test
    void eingangskorbHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        messenRessource(() -> eingangskorbAbfragen(50));
        messenRessource(() -> eingangskorbAbfragen(5));
        Messung<Integer> ohneArtFuenf = messenRessource(() -> eingangskorbAbfragen(5));
        Messung<Integer> ohneArtFuenfzig = messenRessource(() -> eingangskorbAbfragen(50));
        eingangskorbArtSetzen("PROJEKTDOKUMENT");
        messenRessource(() -> eingangskorbAbfragen(50));
        messenRessource(() -> eingangskorbAbfragen(5));
        Messung<Integer> mitArtFuenf = messenRessource(() -> eingangskorbAbfragen(5));
        Messung<Integer> mitArtFuenfzig = messenRessource(() -> eingangskorbAbfragen(50));

        assertThat(ohneArtFuenf.ergebnis()).isEqualTo(5);
        assertThat(ohneArtFuenfzig.ergebnis()).isEqualTo(50);
        assertThat(mitArtFuenf.ergebnis()).isEqualTo(5);
        assertThat(mitArtFuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Eingangskorb ohne Art", ohneArtFuenf, ohneArtFuenfzig);
        pruefeAbfragen("Eingangskorb mit Art", mitArtFuenf, mitArtFuenfzig);
    }

    @Test
    void kontaktlisteHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        messenRessource(() -> kontakteSuchen(50));
        messenRessource(() -> kontakteSuchen(5));
        Messung<Integer> fuenf = messenRessource(() -> kontakteSuchen(5));
        Messung<Integer> fuenfzig = messenRessource(() -> kontakteSuchen(50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Kontakte", fuenf, fuenfzig);
    }

    @Test
    void protokollListeHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        messenRessource(() -> protokollSuchen(50));
        messenRessource(() -> protokollSuchen(5));
        Messung<Integer> fuenf = messenRessource(() -> protokollSuchen(5));
        Messung<Integer> fuenfzig = messenRessource(() -> protokollSuchen(50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Protokoll", fuenf, fuenfzig);
    }

    @Test
    void steueruebersichtHatBeiFuenfUndFuenfzigZeilenGleichVieleAbfragen() throws Exception {
        SteuerUebersicht uebersicht = new SteuerUebersicht((aktion, jahr) -> { },
                steuerkategorien(), steuerUebersichtAbfrage, (SteuerMarkierungen) null);
        var ressourcen = new SteuerUebersichtResource(uebersicht, mandantAufloesung(),
                identitaet(Rolle.INHABER), zugriffProtokoll);
        aufwaermen(ressourcen);

        Messung<Integer> fuenf = messen(() -> ressourcen.laden(steuerjahr, 0, "192.0.2.1").zeilen().size());
        Messung<Integer> fuenfzig = messen(() -> ressourcen.laden(steuerjahr + 1, 0, "192.0.2.1").zeilen().size());

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Steueruebersicht", fuenf, fuenfzig);
    }

    private void aufwaermen(SteuerUebersichtResource ressourcen) throws Exception {
        im(() -> QuarkusTransaction.requiringNew().run(() ->
                ressourcen.laden(steuerjahr + 2, 0, "192.0.2.1")));
    }

    private SteuerkategorienAbfrage steuerkategorien() {
        return new SteuerkategorienAbfrage() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public List<SteuerKategorie> aktiveKategorien() {
                return List.of(KATEGORIE);
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return Optional.of(KATEGORIE).filter(k -> k.code().equals(code));
            }

            @Override
            public Optional<ch.urinet.archiv.dokumentart.domain.Vertraulichkeit> mindestVertraulichkeit(String code) {
                return Optional.empty();
            }
        };
    }

    private void archivDatenAktualisieren() throws SQLException {
        String sql = "update " + MANDANT.schema()
                + ".dokument set titel = ?, datum = ?, geschaeftsjahr = ?, volltext = ? where id = ?";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < archivDokumente.size(); i++) {
                aendern.setString(1, "Synthetische Listenprobe " + wort + " " + i);
                aendern.setObject(2, LocalDate.of(steuerjahr, 1, 1).plusDays(i), Types.DATE);
                aendern.setInt(3, steuerjahr);
                aendern.setString(4, "Synthetischer Volltext " + wort + " " + i);
                aendern.setObject(5, archivDokumente.get(i));
                aendern.addBatch();
            }
            aendern.executeBatch();
        }
    }

    private void kontakteAnlegen() {
        im(() -> {
            for (int i = 0; i < 50; i++) {
                var kontakt = kontaktVerwaltung.anlegen(new KontaktAngaben(KontaktTyp.ORGANISATION,
                        "Synthetische Organisation " + wort + " " + i, null, null, "6000", "Seedorf",
                        null, null, null, null, null));
                kontaktIds.add(kontakt.id());
            }
        });
    }

    private void protokollDatenAnlegen() throws SQLException {
        String sql = "insert into " + MANDANT.schema()
                + ".zugriff_protokoll (zeit, benutzer, rolle, aktion) values (?, ?, 'INHABER', 'ANZEIGEN')";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            OffsetDateTime zeit = OffsetDateTime.now();
            for (int i = 0; i < 50; i++) {
                einfuegen.setObject(1, zeit.plusNanos(i), Types.TIMESTAMP_WITH_TIMEZONE);
                einfuegen.setString(2, benutzer);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private void protokollDatenLoeschen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement("delete from "
                        + MANDANT.schema() + ".zugriff_protokoll where benutzer = ?")) {
                    loeschen.setString(1, benutzer);
                    loeschen.executeUpdate();
                    loeschen.setString(1, akteur());
                    loeschen.executeUpdate();
                }
                try (PreparedStatement loeschen = verbindung.prepareStatement("delete from "
                        + MANDANT.schema() + ".benutzer_verzeichnis where benutzer = ?")) {
                    loeschen.setString(1, akteur());
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }

    private void steuerMarkierungenAnlegen() {
        im(() -> {
            for (int i = 0; i < archivDokumente.size(); i++) {
                markierungAnlegen(archivDokumente.get(i), steuerjahr + 1, i);
                if (i < 5) {
                    markierungAnlegen(archivDokumente.get(i), steuerjahr, i);
                }
            }
        });
    }

    private void markierungAnlegen(UUID dokumentId, int jahr, int index) {
        UUID id = UUID.randomUUID();
        Instant erstellt = Instant.parse("2026-01-01T00:00:00Z").plusSeconds(index);
        SteuerMarkierung markierung = SteuerMarkierung.neu(id, dokumentId, jahr, KATEGORIE,
                new BigDecimal("12.34"), "CHF", SteuerBetragQuelle.DOKUMENT, false,
                null, akteur(), erstellt);
        steuerMarkierungen.anlegen(markierung);
        steuerMarkierungen.versionAnhaengen(markierung.statusSetzen(SteuerMarkierungStatus.BESTAETIGT,
                akteur(), erstellt.plusSeconds(1)), 1);
    }

    private int eingangskorbAbfragen(int groesse) {
        return given().auth().oauth2(inhaberToken).queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/eingangskorb").then().statusCode(200)
                .extract().jsonPath().getList("eintraege").size();
    }

    private int dokumenteSuchen(String q, int groesse) {
        var anfrage = given().auth().oauth2(inhaberToken)
                .queryParam("status", "ARCHIVIERT")
                .queryParam("geschaeftsjahr", steuerjahr)
                .queryParam("groesse", groesse);
        if (q != null) {
            anfrage.queryParam("q", q);
        }
        return anfrage.when().get("/api/v1/dokumente").then().statusCode(200)
                .extract().jsonPath().getList("treffer").size();
    }

    private int kontakteSuchen(int groesse) {
        return given().auth().oauth2(inhaberToken).queryParam("q", wort).queryParam("status", "AKTIV")
                .queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/kontakte/liste").then().statusCode(200)
                .extract().jsonPath().getList("eintraege").size();
    }

    private int protokollSuchen(int groesse) {
        return given().auth().oauth2(inhaberToken).queryParam("benutzer", benutzer)
                .queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/protokoll").then().statusCode(200)
                .extract().jsonPath().getList("eintraege").size();
    }

    private void eingangskorbArtSetzen(String art) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set art = ? where id = any (?)")) {
            aendern.setString(1, art);
            aendern.setArray(2, verbindung.createArrayOf("uuid", eingangDokumente.toArray()));
            aendern.executeUpdate();
        }
    }

    private void eingangDokumenteSortieren() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set eingang = ? where id = any (?)")) {
            aendern.setObject(1, OffsetDateTime.parse("2999-12-31T23:59:59Z"), Types.TIMESTAMP_WITH_TIMEZONE);
            aendern.setArray(2, verbindung.createArrayOf("uuid", eingangDokumente.toArray()));
            aendern.executeUpdate();
        }
    }

    private void pruefeAbfragen(String liste, Messung<?> fuenf, Messung<?> fuenfzig) {
        LOG.infof("Listenabfragen %s: 5=%d, 50=%d", liste, fuenf.abfragen(), fuenfzig.abfragen());
        assertThat(fuenf.abfragen()).as("%s: SQL-Abfragen dürfen nicht mit der Trefferzahl wachsen", liste)
                .isPositive().isEqualTo(fuenfzig.abfragen());
    }

    private boolean mandantVorhanden() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, MANDANT.wert());
            try (var zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private <T> Messung<T> messen(Supplier<T> abfrage) throws Exception {
        return worker.submit(() -> {
            statistik.clear();
            sqlZaehler.starten();
            try {
                T ergebnis = kontext.mit(MANDANT, () -> QuarkusTransaction.requiringNew().call(abfrage::get));
                return new Messung<>(ergebnis, statistik.getPrepareStatementCount() + sqlZaehler.stoppen());
            } finally {
                sqlZaehler.deaktivieren();
            }
        }).get(60, TimeUnit.SECONDS);
    }

    private <T> Messung<T> messenRessource(Supplier<T> anfrage) throws Exception {
        return worker.submit(() -> {
            statistik.clear();
            sqlZaehler.starten();
            try {
                T ergebnis = anfrage.get();
                return new Messung<>(ergebnis, statistik.getPrepareStatementCount() + sqlZaehler.stoppen());
            } finally {
                sqlZaehler.deaktivieren();
            }
        }).get(60, TimeUnit.SECONDS);
    }

    private void im(Runnable arbeit) {
        try {
            worker.submit(() -> kontext.mit(MANDANT,
                    () -> QuarkusTransaction.requiringNew().run(arbeit::run))).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Synthetische Testdaten konnten nicht eingerichtet werden", e);
        }
    }

    private MandantAufloesung mandantAufloesung() {
        return new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                return MANDANT;
            }
        };
    }

    private SecurityIdentity identitaet(Rolle rolle) {
        return identitaet(akteur(), rolle);
    }

    private SecurityIdentity identitaet(String benutzerId, Rolle rolle) {
        return (SecurityIdentity) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getPrincipal" -> (Principal) () -> benutzerId;
                    case "getRoles" -> Set.of(rolle.name().toLowerCase(java.util.Locale.ROOT));
                    default -> null;
                });
    }

    private String akteur() {
        return "list-test-actor-" + lauf;
    }

    private static final class SqlAbfragenZaehler {
        private final AtomicLong anzahl = new AtomicLong();
        private final AtomicBoolean aktiv = new AtomicBoolean();
        private final AgroalDataSource datenquelle;

        SqlAbfragenZaehler(AgroalDataSource original) {
            this.datenquelle = beobachten(original);
        }

        AgroalDataSource datenquelle() {
            return datenquelle;
        }

        private AgroalDataSource beobachten(AgroalDataSource original) {
            return (AgroalDataSource) Proxy.newProxyInstance(AgroalDataSource.class.getClassLoader(),
                    new Class<?>[]{AgroalDataSource.class}, (proxy, method, args) -> {
                        Object ergebnis = aufrufen(original, method, args);
                        return ergebnis instanceof Connection verbindung
                                ? verbindungBeobachten(verbindung, anzahl) : ergebnis;
                    });
        }

        private Connection verbindungBeobachten(Connection original, AtomicLong anzahl) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        // Der Token-Widerruf ist Authentisierung, nicht Listenlogik, und hängt vom Cache-Zustand ab.
                        boolean tokenWiderruf = args != null && args.length > 0
                                && args[0] instanceof String sql && sql.contains("token_widerruf");
                        if (aktiv.get() && !tokenWiderruf
                                && Set.of("prepareStatement", "prepareCall", "createStatement")
                                .contains(method.getName())) {
                            anzahl.incrementAndGet();
                        }
                        return aufrufen(original, method, args);
                    });
        }

        void starten() {
            anzahl.set(0);
            aktiv.set(true);
        }

        long stoppen() {
            aktiv.set(false);
            return anzahl.get();
        }

        void deaktivieren() {
            aktiv.set(false);
        }

        private static Object aufrufen(Object ziel, java.lang.reflect.Method methode, Object[] args) throws Throwable {
            try {
                return methode.invoke(ziel, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
