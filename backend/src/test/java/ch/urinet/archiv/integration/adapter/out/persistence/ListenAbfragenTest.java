package ch.urinet.archiv.integration.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.kontakt.application.KontaktVerwaltung;
import ch.urinet.archiv.kontakt.domain.KontaktAngaben;
import ch.urinet.archiv.kontakt.domain.KontaktTyp;
import ch.urinet.archiv.konfiguration.application.KlassifikationVerwaltung;
import ch.urinet.archiv.konfiguration.application.RegelPruefung;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.KlassifikationWert;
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
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;

import io.restassured.response.Response;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class ListenAbfragenTest {

    private static final Logger LOG = Logger.getLogger(ListenAbfragenTest.class);
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final MandantCode MANDANT_ZWEI = new MandantCode("vhf-gsk");
    private static final SteuerKategorie KATEGORIE =
            new SteuerKategorie("LISTEN_PROBE", "Synthetische Listenprobe", SteuerBereich.PRIVAT, "v1");

    private record Messung<T>(T ergebnis, long abfragen) {
    }

    private record Antwort<T>(T ergebnis, long abfragen) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    MandantKontext kontext;

    @Inject
    KontaktVerwaltung kontaktVerwaltung;

    @Inject
    ZugriffProtokoll zugriffProtokoll;

    @Inject
    RegelPruefung regelPruefung;

    @Inject
    KlassifikationVerwaltung klassifikationen;

    @Inject
    JdbcSteuerMarkierungRepository steuerMarkierungen;

    @Inject
    JdbcSteuerUebersicht steuerUebersichtAbfrage;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<UUID> archivDokumente = new ArrayList<>();
    private final List<UUID> eingangDokumente = new ArrayList<>();
    private final Map<String, List<UUID>> regelTestDokumente = new HashMap<>();
    private final Map<String, String> regelCodes = new HashMap<>();
    private final List<UUID> kontaktIds = new ArrayList<>();
    private String dublettenRegel;
    private final String lauf = UUID.randomUUID().toString().replace("-", "");
    private final String wort = "listenprobe" + lauf;
    private final String benutzer = "listenprobe-" + lauf;
    private final int steuerjahr = 7000 + Math.floorMod(lauf.hashCode(), 2000);
    private final String klassifikationCode = "lp_" + lauf;
    private final List<String> weitereKlassifikationen = new ArrayList<>();
    private SqlAbfragenZaehler sqlZaehler;
    private String inhaberToken;
    private boolean klassifikationAngelegt;

    @BeforeEach
    void datenAnlegen() throws Exception {
        AgroalDataSource original = ClientProxy.unwrap(datenbank.get());
        sqlZaehler = new SqlAbfragenZaehler(original);
        QuarkusMock.installMockForType(sqlZaehler.datenquelle(), AgroalDataSource.class);
        inhaberToken = Testanmeldung.token("inhaber-urinet");
        dublettenRegel = null;

        if (!mandantVorhanden(MANDANT.wert())) {
            provisionierung.anlegen(MANDANT.wert(), null, null);
        }
    }

    @AfterEach
    void datenBereinigen() throws SQLException {
        for (Map.Entry<String, String> regel : regelCodes.entrySet()) {
            regelEntfernen(regel.getKey(), regel.getValue());
        }
        regelCodes.clear();
        dublettenEntfernen(MANDANT);
        dublettenEntfernen(MANDANT_ZWEI);
        beziehungenEntfernen(MANDANT);
        beziehungenEntfernen(MANDANT_ZWEI);
        for (Map.Entry<String, List<UUID>> dokumente : regelTestDokumente.entrySet()) {
            Testdokumente.loeschen(datenbank.get(), dokumente.getKey(), dokumente.getValue());
        }
        regelTestDokumente.clear();
        if (!weitereKlassifikationen.isEmpty()) {
            im(() -> weitereKlassifikationen.forEach(code ->
                    klassifikationen.loeschen(code, klassifikationen.aktuelleVersion(), akteur(), null)));
            weitereKlassifikationen.clear();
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
        if (klassifikationAngelegt) {
            klassifikationEntfernen();
            klassifikationAngelegt = false;
        }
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
        dokumentdatenAnlegen(50, 0);
        messenRessource(id -> dokumenteSuchen(id, null, 50));
        messenRessource(id -> dokumenteSuchen(id, null, 5));
        Messung<Integer> fuenf = messenRessource(id -> dokumenteSuchen(id, null, 5));
        Messung<Integer> fuenfzig = messenRessource(id -> dokumenteSuchen(id, null, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Dokumentliste", fuenf, fuenfzig);
        Response antwort = dokumenteAntwort();
        pruefeDokumentverknuepfungen(antwort, "treffer");
        assertThat(antwort.jsonPath().<Map<String, Object>>getList("facetten"))
                .anySatisfy(facette -> assertThat(facette.get("code")).isEqualTo(klassifikationCode));
    }

    @Test
    void klassifikationslisteHatBeiFuenfUndFuenfzigEintraegenGleichVieleAbfragen() throws Exception {
        klassifikationAnlegen();
        klassifikationenErgaenzen(4);
        messenRessource(this::klassifikationenSuchen);
        Messung<Integer> fuenf = messenRessource(this::klassifikationenSuchen);

        klassifikationenErgaenzen(45);
        messenRessource(this::klassifikationenSuchen);
        Messung<Integer> fuenfzig = messenRessource(this::klassifikationenSuchen);

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Klassifikationen", fuenf, fuenfzig);
        assertThat(fuenf.abfragen()).as("Klassifikationen: Ausgangsstand für 5 Einträge").isEqualTo(10);
        assertThat(fuenfzig.abfragen()).as("Klassifikationen: Ausgangsstand für 50 Einträge").isEqualTo(10);

        List<Map<String, Object>> inhaberListe = klassifikationenAntwort(inhaberToken);
        List<Map<String, Object>> mitarbeiterListe =
                klassifikationenAntwort(Testanmeldung.token("mitarbeiter-urinet"));
        List<String> erwarteteCodes = new ArrayList<>(weitereKlassifikationen);
        erwarteteCodes.add(klassifikationCode);
        erwarteteCodes.sort(String::compareTo);
        assertThat(inhaberListe).extracting(eintrag -> eintrag.get("code"))
                .containsExactlyElementsOf(erwarteteCodes);
        assertThat(mitarbeiterListe).extracting(eintrag -> eintrag.get("code"))
                .containsExactlyElementsOf(inhaberListe.stream().map(eintrag -> eintrag.get("code")).toList());
        assertThat(inhaberListe).allSatisfy(eintrag -> {
            List<?> werte = (List<?>) eintrag.get("werte");
            assertThat(werte).hasSize(1);
            assertThat(((Map<?, ?>) werte.getFirst()).get("code")).isEqualTo("wert");
        });

        if (!mandantVorhanden(MANDANT_ZWEI.wert())) {
            provisionierung.anlegen(MANDANT_ZWEI.wert(), null, null);
        }
        List<Map<String, Object>> andereMandantListe =
                klassifikationenAntwort(Testanmeldung.token("geschaeftsstelle-vhf-gsk"));
        assertThat(andereMandantListe).extracting(eintrag -> eintrag.get("code"))
                .doesNotContain(klassifikationCode)
                .doesNotContainAnyElementsOf(weitereKlassifikationen);
    }

    @Test
    void dublettenlisteHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        dokumentdatenAnlegen(50, 0);
        if (!mandantVorhanden(MANDANT_ZWEI.wert())) {
            provisionierung.anlegen(MANDANT_ZWEI.wert(), null, null);
        }
        UUID haupt = archivDokumente.getFirst();
        UUID zusaetzlich = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT"));
        archivDokumente.add(zusaetzlich);
        dublettenRegel = "listenprobe_" + lauf;
        familienProbeSetzen(archivDokumente.get(1), zusaetzlich, haupt);

        dublettenAnzahlSetzen(50);
        messenRessource(id -> dublettenSuchen(id, haupt, inhaberToken));
        dublettenAnzahlSetzen(5);
        Messung<Integer> fuenf = messenRessource(id -> dublettenSuchen(id, haupt, inhaberToken));
        dublettenAnzahlSetzen(50);
        Messung<Integer> fuenfzig = messenRessource(id -> dublettenSuchen(id, haupt, inhaberToken));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Dubletten", fuenf, fuenfzig);
        assertThat(fuenf.abfragen()).as("Dubletten: gebündelte SQL-Abfragen").isEqualTo(14);
        assertThat(fuenfzig.abfragen()).as("Dubletten: gebündelte SQL-Abfragen").isEqualTo(14);

        List<Map<String, Object>> inhaberListe = dublettenAntwort(inhaberToken, haupt);
        List<Map<String, Object>> mitarbeiterListe =
                dublettenAntwort(Testanmeldung.token("mitarbeiter-urinet"), haupt);
        assertThat(inhaberListe).isEqualTo(mitarbeiterListe);
        assertThat(inhaberListe).allSatisfy(eintrag -> {
            assertThat(eintrag.get("dokumentId")).isEqualTo(haupt.toString());
            assertThat(eintrag.get("kandidatId")).isNotNull();
            assertThat(eintrag.get("regel")).isEqualTo(dublettenRegel);
        });
        assertThat(inhaberListe).filteredOn(eintrag ->
                        archivDokumente.get(1).toString().equals(eintrag.get("kandidatId")))
                .singleElement().satisfies(eintrag -> assertThat(eintrag.get("vorschlag")).isEqualTo("FASSUNG"));

        UUID fremderHaupt = testDokument(MANDANT_ZWEI.wert(), "BULLETIN", "NORMAL", true,
                "inhaber-vhf-gsk", "ARCHIVIERT", "Listenprobe Fremdmandant");
        UUID fremderKandidat = testDokument(MANDANT_ZWEI.wert(), "BULLETIN", "NORMAL", true,
                "inhaber-vhf-gsk", "ARCHIVIERT", "Listenprobe Fremdmandant Kandidat");
        dubletteAnlegen(MANDANT_ZWEI, fremderHaupt, fremderKandidat);
        assertThat(dublettenAntwort(Testanmeldung.token("inhaber-vhf-gsk"), fremderHaupt)).hasSize(1);
        given().auth().oauth2(inhaberToken).queryParam("dokumentId", fremderHaupt)
                .get("/api/v1/dubletten").then().statusCode(404);
    }

    @Test
    void dublettenlisteBleibtBeiFamilieOhneHauptfassungLesbar() throws Exception {
        dokumentdatenAnlegen(1, 0);
        UUID haupt = archivDokumente.getFirst();
        UUID kandidat = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT"));
        UUID fassung = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT"));
        archivDokumente.add(kandidat);
        archivDokumente.add(fassung);
        dublettenRegel = "listenprobe_ohne_hauptfassung_" + lauf;
        familieOhneHauptfassungSetzen(kandidat, fassung);
        dubletteAnlegen(MANDANT, haupt, kandidat);

        List<Map<String, Object>> antwort = dublettenAntwort(inhaberToken, haupt);

        assertThat(antwort).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.get("kandidatId")).isEqualTo(kandidat.toString());
            assertThat(eintrag.get("entscheidKandidatId")).isEqualTo(kandidat.toString());
        });
    }

    @Test
    void beziehungslisteLaedtSichtbarkeitGebundeltUndBleibtMandantengetrennt() throws Exception {
        dokumentdatenAnlegen(50, 0);
        if (!mandantVorhanden(MANDANT_ZWEI.wert())) {
            provisionierung.anlegen(MANDANT_ZWEI.wert(), null, null);
        }
        UUID haupt = archivDokumente.getFirst();
        UUID unsichtbar = archivDokumente.get(1);
        UUID zusaetzlich = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT"));
        archivDokumente.add(zusaetzlich);
        vertraulichkeitSetzen(unsichtbar, "PERSONAL", "anderer-benutzer");
        dublettenRegel = "listenprobe_beziehung_" + lauf;

        beziehungenAnzahlSetzen(50);
        messenRessource(id -> beziehungenSuchen(id, haupt, inhaberToken));
        beziehungenAnzahlSetzen(5);
        Messung<Integer> fuenf = messenRessource(id -> beziehungenSuchen(id, haupt, inhaberToken));
        beziehungenAnzahlSetzen(50);
        Messung<Integer> fuenfzig = messenRessource(id -> beziehungenSuchen(id, haupt, inhaberToken));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Dublettenbeziehungen", fuenf, fuenfzig);
        assertThat(fuenf.abfragen()).as("Dublettenbeziehungen: SQL-Ausgangswert").isEqualTo(10);
        assertThat(fuenfzig.abfragen()).as("Dublettenbeziehungen: SQL-Ausgangswert").isEqualTo(10);
        List<Map<String, Object>> inhaberListe = beziehungenAntwort(inhaberToken, haupt);
        List<Map<String, Object>> mitarbeiterListe =
                beziehungenAntwort(Testanmeldung.token("mitarbeiter-urinet"), haupt);
        assertThat(inhaberListe).hasSize(50);
        assertThat(mitarbeiterListe).hasSize(49);
        assertThat(inhaberListe).anySatisfy(eintrag ->
                assertThat(eintrag.values()).contains(unsichtbar.toString()));
        assertThat(mitarbeiterListe).noneSatisfy(eintrag ->
                assertThat(eintrag.values()).contains(unsichtbar.toString()));
        assertThat(inhaberListe).allSatisfy(eintrag -> assertThat(eintrag.get("typ")).isEqualTo("ANHANG"));

        UUID fremderHaupt = testDokument(MANDANT_ZWEI.wert(), "BULLETIN", "NORMAL", true,
                "inhaber-vhf-gsk", "ARCHIVIERT", "Listenprobe Fremdmandant");
        UUID fremderKandidat = testDokument(MANDANT_ZWEI.wert(), "BULLETIN", "NORMAL", true,
                "inhaber-vhf-gsk", "ARCHIVIERT", "Listenprobe Fremdmandant Kandidat");
        beziehungAnlegen(MANDANT_ZWEI, fremderHaupt, fremderKandidat);
        assertThat(beziehungenAntwort(Testanmeldung.token("inhaber-vhf-gsk"), fremderHaupt)).hasSize(1);
        given().auth().oauth2(inhaberToken).queryParam("dokumentId", fremderHaupt)
                .get("/api/v1/dubletten/beziehungen").then().statusCode(404);
    }

    @Test
    void sucheHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        dokumentdatenAnlegen(50, 0);
        messenRessource(id -> dokumenteSuchen(id, wort, 50));
        messenRessource(id -> dokumenteSuchen(id, wort, 5));
        Messung<Integer> fuenf = messenRessource(id -> dokumenteSuchen(id, wort, 5));
        Messung<Integer> fuenfzig = messenRessource(id -> dokumenteSuchen(id, wort, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Suche", fuenf, fuenfzig);
    }

    @Test
    void dokumentseitenBleibenBeiGleichenSortierwertenLueckenlosUndBegrenzenPaging() throws Exception {
        dokumentdatenAnlegen(5, 0);
        sortiergleichstaendeSetzen(archivDokumente);
        List<String> erwartet = dokumentIds(archivDokumente);

        List<String> seiten = new ArrayList<>();
        seiten.addAll(dokumentseite(0, 2, null));
        seiten.addAll(dokumentseite(1, 2, null));
        seiten.addAll(dokumentseite(2, 2, null));

        assertThat(seiten).containsExactlyElementsOf(erwartet);
        assertThat(dokumentseite(3, 2, null)).isEmpty();
        assertThat(dokumentseite(0, 2, "ohne-treffer-" + lauf)).isEmpty();
        given().auth().oauth2(inhaberToken).queryParam("status", "ARCHIVIERT")
                .queryParam("geschaeftsjahr", steuerjahr).queryParam("groesse", 101)
                .get("/api/v1/dokumente").then().statusCode(400);
    }

    @Test
    void eingangskorbHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        dokumentdatenAnlegen(0, 100);
        messenRessource(id -> eingangskorbAbfragen(id, 50));
        messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> ohneArtFuenf = messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> ohneArtFuenfzig = messenRessource(id -> eingangskorbAbfragen(id, 50));
        eingangskorbArtSetzen("PROJEKTDOKUMENT");
        messenRessource(id -> eingangskorbAbfragen(id, 50));
        messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> mitArtFuenf = messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> mitArtFuenfzig = messenRessource(id -> eingangskorbAbfragen(id, 50));

        assertThat(ohneArtFuenf.ergebnis()).isEqualTo(5);
        assertThat(ohneArtFuenfzig.ergebnis()).isEqualTo(50);
        assertThat(mitArtFuenf.ergebnis()).isEqualTo(5);
        assertThat(mitArtFuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Eingangskorb ohne Art", ohneArtFuenf, ohneArtFuenfzig);
        pruefeAbfragen("Eingangskorb mit Art", mitArtFuenf, mitArtFuenfzig);
    }

    @Test
    void eingangskorbMitAktiverEindeutigkeitsregelBuendeltDieAbfragenFuer5Und100Eintraege() throws Exception {
        dokumentdatenAnlegen(1, 100);
        String regelCode = eindeutigeRegelAnlegen(MANDANT.wert());
        eingangskorbArtSetzen("PROJEKTDOKUMENT");
        String gleicherTitel = "Eindeutigkeitsprobe " + lauf;
        dokumentTitelSetzen(MANDANT.wert(), archivDokumente.getFirst(), gleicherTitel);
        dokumentTitelSetzen(MANDANT.wert(), eingangDokumente, gleicherTitel);

        messenRessource(id -> eingangskorbAbfragen(id, 100));
        messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> fuenf = messenRessource(id -> eingangskorbAbfragen(id, 5));
        Messung<Integer> hundert = messenRessource(id -> eingangskorbAbfragen(id, 100));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(hundert.ergebnis()).isEqualTo(100);
        pruefeAbfragen("Eingangskorb mit aktiver EINDEUTIG-Regel " + regelCode, fuenf, hundert, 100);
        Response antwort = given().auth().oauth2(inhaberToken).queryParam("seite", 0).queryParam("groesse", 100)
                .when().get("/api/v1/eingangskorb");
        antwort.then().statusCode(200);
        pruefeDokumentverknuepfungen(antwort, "eintraege");
        assertThat(warnungscodes(antwort, eingangDokumente.getFirst()))
                .contains(regelCode);
    }

    @Test
    void eindeutigeWarnungenBleibenRollenUndMandantengetrenntOhneVerborgeneTrefferZuNennen()
            throws Exception {
        String mandantEins = MANDANT.wert();
        String mandantZwei = MANDANT_ZWEI.wert();
        if (!mandantVorhanden(mandantZwei)) {
            provisionierung.anlegen(mandantZwei, null, null);
        }
        String regelEins = eindeutigeRegelAnlegen(mandantEins);
        String regelZwei = eindeutigeRegelAnlegen(mandantZwei);
        eingangskorbLeeren(mandantEins);

        String gleicherTitel = "Mandantenprobe " + lauf;
        String inhSub = Testanmeldung.sub("inhaber-urinet");
        String mitarbeiterSub = Testanmeldung.sub("mitarbeiter-urinet");
        UUID verborgen = testDokument(mandantEins, "PROJEKTDOKUMENT", "INTERN", true,
                inhSub, "ARCHIVIERT", gleicherTitel);
        UUID mitarbeiterEintrag = testDokument(mandantEins, "PROJEKTDOKUMENT", "NORMAL", false,
                mitarbeiterSub, "EINGANGSKORB", gleicherTitel);
        UUID inhaberEintrag = testDokument(mandantEins, "PROJEKTDOKUMENT", "NORMAL", false,
                inhSub, "EINGANGSKORB", gleicherTitel);
        UUID leererEintrag = testDokument(mandantEins, "PROJEKTDOKUMENT", "NORMAL", false,
                mitarbeiterSub, "EINGANGSKORB", " ");
        UUID andererMandantEintrag = testDokument(mandantZwei, "BULLETIN", "NORMAL", false,
                "geschaeftsstelle-vhf-gsk", "EINGANGSKORB", gleicherTitel);

        Response inhaberAntwort = eingangskorbLesen("inhaber-urinet");
        Response mitarbeiterAntwort = eingangskorbLesen("mitarbeiter-urinet");
        assertThat(inhaberAntwort.jsonPath().getList("eintraege.id", String.class))
                .contains(mitarbeiterEintrag.toString(), inhaberEintrag.toString(), leererEintrag.toString());
        assertThat(mitarbeiterAntwort.jsonPath().getList("eintraege.id", String.class))
                .contains(mitarbeiterEintrag.toString(), leererEintrag.toString())
                .doesNotContain(inhaberEintrag.toString());
        List<?> inhaberWarnungen = warnungen(inhaberAntwort, mitarbeiterEintrag);
        List<?> mitarbeiterWarnungen = warnungen(mitarbeiterAntwort, mitarbeiterEintrag);
        assertThat(inhaberWarnungen).isEqualTo(mitarbeiterWarnungen);
        Response einzelAbruf = einzelnesDokumentLesen("inhaber-urinet", mitarbeiterEintrag);
        assertThat(einzelAbruf.jsonPath().<List<?>>getList("warnungen")).isEqualTo(inhaberWarnungen);
        assertThat(warnung(regelEins, mitarbeiterWarnungen)).isNotNull();
        assertThat(((Map<?, ?>) warnung(regelEins, mitarbeiterWarnungen)).get("vorhandenId")).isNull();
        assertThat(warnung(regelEins, warnungen(mitarbeiterAntwort, leererEintrag))).isNull();
        assertThat(inhaberAntwort.asString()).doesNotContain(verborgen.toString());

        List<RegelPruefung.Warnung> warnungenOhneLokalenTreffer =
                eindeutigkeitPruefen(MANDANT_ZWEI, andererMandantEintrag, "BULLETIN", gleicherTitel);
        assertThat(warnungenOhneLokalenTreffer).noneMatch(w -> regelZwei.equals(w.code()));

        UUID lokalerTreffer = testDokument(mandantZwei, "BULLETIN", "INTERN", true,
                "inhaber-vhf-gsk", "ARCHIVIERT", gleicherTitel);
        List<RegelPruefung.Warnung> warnungenMitLokalenTreffer =
                eindeutigkeitPruefen(MANDANT_ZWEI, andererMandantEintrag, "BULLETIN", gleicherTitel);
        assertThat(warnungenMitLokalenTreffer).contains(new RegelPruefung.Warnung(regelZwei,
                "Ein Wert ist bereits erfasst."));
        assertThat(warnungenMitLokalenTreffer.toString()).doesNotContain(lokalerTreffer.toString());
        assertThat(warnungenOhneLokalenTreffer.toString()).doesNotContain(verborgen.toString());
    }

    @Test
    void kontaktlisteHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        kontakteAnlegen(50);
        messenRessource(id -> kontakteSuchen(id, 50));
        messenRessource(id -> kontakteSuchen(id, 5));
        Messung<Integer> fuenf = messenRessource(id -> kontakteSuchen(id, 5));
        Messung<Integer> fuenfzig = messenRessource(id -> kontakteSuchen(id, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Kontakte", fuenf, fuenfzig);
    }

    @Test
    void protokollListeHatBeiFuenfUndFuenfzigTreffernGleichVieleAbfragen() throws Exception {
        protokollDatenAnlegen();
        messenRessource(id -> protokollSuchen(id, 50));
        messenRessource(id -> protokollSuchen(id, 5));
        Messung<Integer> fuenf = messenRessource(id -> protokollSuchen(id, 5));
        Messung<Integer> fuenfzig = messenRessource(id -> protokollSuchen(id, 50));

        assertThat(fuenf.ergebnis()).isEqualTo(5);
        assertThat(fuenfzig.ergebnis()).isEqualTo(50);
        pruefeAbfragen("Protokoll", fuenf, fuenfzig);
    }

    @Test
    void steueruebersichtHatBeiFuenfUndFuenfzigZeilenGleichVieleAbfragen() throws Exception {
        dokumentdatenAnlegen(50, 0);
        steuerMarkierungenAnlegen();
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
                + ".dokument set titel = ?, datum = ?, geschaeftsjahr = ?, volltext = ?, "
                + "partner_id = ?, partner_name = ? where id = ?";
        String finanzSql = "insert into " + MANDANT.schema()
                + ".dokument_finanz (dokument_id, belegnummer, richtung, betrag, waehrung) "
                + "values (?, ?, 'EINNAHME', ?, 'CHF')";
        String klassifikationSql = "insert into " + MANDANT.schema()
                + ".dokument_klassifikation (dokument_id, klassifikation, wert) values (?, ?, 'wert')";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(sql);
             PreparedStatement finanz = verbindung.prepareStatement(finanzSql);
             PreparedStatement klassifikationsWert = verbindung.prepareStatement(klassifikationSql)) {
            for (List<UUID> dokumente : List.of(archivDokumente, eingangDokumente)) {
                for (int i = 0; i < dokumente.size(); i++) {
                    UUID dokument = dokumente.get(i);
                    int kontaktIndex = i % kontaktIds.size();
                    aendern.setString(1, "Synthetische Listenprobe " + wort + " " + i);
                    aendern.setObject(2, LocalDate.of(steuerjahr, 1, 1).plusDays(i), Types.DATE);
                    aendern.setInt(3, steuerjahr);
                    aendern.setString(4, "Synthetischer Volltext " + wort + " " + i);
                    aendern.setObject(5, kontaktIds.get(kontaktIndex));
                    aendern.setString(6, "Synthetische Organisation " + wort + " " + kontaktIndex);
                    aendern.setObject(7, dokument);
                    aendern.addBatch();

                    finanz.setObject(1, dokument);
                    finanz.setString(2, "LP-" + lauf + "-" + dokument);
                    finanz.setBigDecimal(3, new BigDecimal("123.45"));
                    finanz.addBatch();

                    klassifikationsWert.setObject(1, dokument);
                    klassifikationsWert.setString(2, klassifikationCode);
                    klassifikationsWert.addBatch();
                }
            }
            aendern.executeBatch();
            finanz.executeBatch();
            klassifikationsWert.executeBatch();
        }
    }

    private void dokumentdatenAnlegen(int archivAnzahl, int eingangAnzahl) throws Exception {
        if (kontaktIds.isEmpty()) {
            // Verschiedene Kontakte je Dokument, sonst bliebe eine Einzelabfrage je Kontakt unbemerkt.
            kontakteAnlegen(Math.min(50, Math.max(archivAnzahl, eingangAnzahl)));
        }
        if (!klassifikationAngelegt) {
            klassifikationAnlegen();
        }
        for (int i = 0; i < archivAnzahl; i++) {
            archivDokumente.add(Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                    MANDANT.wert(), null, "NORMAL", true, benutzer, null, "ARCHIVIERT")));
        }
        for (int i = 0; i < eingangAnzahl; i++) {
            eingangDokumente.add(Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(
                    MANDANT.wert(), null, "NORMAL", false, benutzer, null, "EINGANGSKORB")));
        }
        if (!eingangDokumente.isEmpty()) {
            eingangDokumenteSortieren();
        }
        archivDatenAktualisieren();
    }

    private void klassifikationAnlegen() throws SQLException {
        Response stand = given().auth().oauth2(inhaberToken).get("/api/v1/klassifikationen");
        stand.then().statusCode(200);
        Response erstellt = given().auth().oauth2(inhaberToken).header("If-Match", stand.getHeader("ETag"))
                .contentType("application/json")
                .body(Map.of("code", klassifikationCode, "name", "Listenprobe",
                        "werte", List.of(Map.of("code", "wert", "name", "Listenwert")),
                        "mehrfach", false, "kiVorschlag", false, "suchfilter", true,
                        "oeffentlichFilter", false, "aktiv", true))
                .post("/api/v1/klassifikationen");
        erstellt.then().statusCode(201);

        Response artStand = given().auth().oauth2(inhaberToken)
                .get("/api/v1/dokumentarten/PROJEKTDOKUMENT/klassifikationen");
        artStand.then().statusCode(200);
        given().auth().oauth2(inhaberToken).header("If-Match", artStand.getHeader("ETag"))
                .contentType("application/json")
                .body(Map.of("klassifikation", klassifikationCode, "pflicht", false))
                .post("/api/v1/dokumentarten/PROJEKTDOKUMENT/klassifikationen").then().statusCode(201);
        klassifikationAngelegt = true;
    }

    private void klassifikationEntfernen() throws SQLException {
        Response artStand = given().auth().oauth2(inhaberToken)
                .get("/api/v1/dokumentarten/PROJEKTDOKUMENT/klassifikationen");
        artStand.then().statusCode(200);
        given().auth().oauth2(inhaberToken).header("If-Match", artStand.getHeader("ETag"))
                .delete("/api/v1/dokumentarten/PROJEKTDOKUMENT/klassifikationen/" + klassifikationCode)
                .then().statusCode(204);

        Response stand = given().auth().oauth2(inhaberToken).get("/api/v1/klassifikationen");
        stand.then().statusCode(200);
        given().auth().oauth2(inhaberToken).header("If-Match", stand.getHeader("ETag"))
                .delete("/api/v1/klassifikationen/" + klassifikationCode).then().statusCode(204);
    }

    private void klassifikationenErgaenzen(int anzahl) {
        im(() -> {
            for (int i = 0; i < anzahl; i++) {
                int index = weitereKlassifikationen.size();
                String code = "lp_" + lauf + "_" + (index < 10 ? "0" : "") + index;
                var wert = new KlassifikationWert("wert", "Listenwert", null, 0, true);
                var klassifikation = new Klassifikation(code, "Listenprobe", null, List.of(wert),
                        false, false, true, false, true);
                klassifikationen.anlegen(klassifikation, klassifikationen.aktuelleVersion(), akteur(), null);
                weitereKlassifikationen.add(code);
            }
        });
    }

    private Antwort<Integer> klassifikationenSuchen(String messungId) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(inhaberToken).when().get("/api/v1/klassifikationen");
        antwort.then().statusCode(200);
        List<Map<String, Object>> eintraege = antwort.jsonPath().getList("$");
        assertThat(eintraege).allSatisfy(eintrag -> {
            List<?> werte = (List<?>) eintrag.get("werte");
            assertThat(werte).hasSize(1);
            assertThat(((Map<?, ?>) werte.getFirst()).get("code")).isEqualTo("wert");
        });
        return new Antwort<>(eintraege.size(), abfragen(antwort));
    }

    private List<Map<String, Object>> klassifikationenAntwort(String token) {
        Response antwort = given().auth().oauth2(token).when().get("/api/v1/klassifikationen");
        antwort.then().statusCode(200);
        return antwort.jsonPath().getList("$");
    }

    private void kontakteAnlegen(int anzahl) {
        im(() -> {
            for (int i = 0; i < anzahl; i++) {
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

    private Antwort<Integer> eingangskorbAbfragen(String messungId, int groesse) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(inhaberToken).queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/eingangskorb");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("eintraege").size(), abfragen(antwort));
    }

    private Antwort<Integer> dokumenteSuchen(String messungId, String q, int groesse) {
        var anfrage = given().auth().oauth2(inhaberToken)
                .header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .queryParam("status", "ARCHIVIERT")
                .queryParam("geschaeftsjahr", steuerjahr)
                .queryParam("groesse", groesse);
        if (q != null) {
            anfrage.queryParam("q", q);
        }
        Response antwort = anfrage.when().get("/api/v1/dokumente");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("treffer").size(), abfragen(antwort));
    }

    private Response dokumenteAntwort() {
        Response antwort = given().auth().oauth2(inhaberToken).queryParam("status", "ARCHIVIERT")
                .queryParam("geschaeftsjahr", steuerjahr).queryParam("groesse", 5)
                .when().get("/api/v1/dokumente");
        antwort.then().statusCode(200);
        return antwort;
    }

    private List<String> dokumentseite(int seite, int groesse, String q) {
        var anfrage = given().auth().oauth2(inhaberToken).queryParam("status", "ARCHIVIERT")
                .queryParam("geschaeftsjahr", steuerjahr).queryParam("sortierung", "DATUM")
                .queryParam("seite", seite).queryParam("groesse", groesse);
        if (q != null) {
            anfrage.queryParam("q", q);
        }
        Response antwort = anfrage.get("/api/v1/dokumente");
        antwort.then().statusCode(200);
        return antwort.jsonPath().getList("treffer.id", String.class);
    }

    private void sortiergleichstaendeSetzen(List<UUID> dokumente) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set datum = ?, eingang = ? where id = any (?)")) {
            aendern.setObject(1, LocalDate.of(steuerjahr, 1, 1), Types.DATE);
            aendern.setObject(2, OffsetDateTime.parse("2999-12-31T23:59:59Z"), Types.TIMESTAMP_WITH_TIMEZONE);
            aendern.setArray(3, verbindung.createArrayOf("uuid", dokumente.toArray()));
            aendern.executeUpdate();
        }
    }

    private List<String> dokumentIds(List<UUID> dokumente) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select id from " + MANDANT.schema() + ".dokument where id = any (?) order by id desc")) {
            abfrage.setArray(1, verbindung.createArrayOf("uuid", dokumente.toArray()));
            try (var zeilen = abfrage.executeQuery()) {
                List<String> ids = new ArrayList<>();
                while (zeilen.next()) {
                    ids.add(zeilen.getObject(1, UUID.class).toString());
                }
                return ids;
            }
        }
    }

    private void pruefeDokumentverknuepfungen(Response antwort, String feld) {
        List<?> eintraege = antwort.jsonPath().getList(feld);
        assertThat(eintraege).isNotEmpty();
        Map<?, ?> dokument = (Map<?, ?>) eintraege.getFirst();
        assertThat(dokument.get("partnerId")).isNotNull();
        assertThat(dokument.get("partnerName")).as("Kontaktname").isNotNull();
        Map<?, ?> finanz = "eintraege".equals(feld) ? (Map<?, ?>) dokument.get("finanz") : dokument;
        assertThat(finanz.get("betrag")).as("Finanzwert").isNotNull();
        assertThat(finanz.get("waehrung")).isEqualTo("CHF");
        if ("eintraege".equals(feld)) {
            assertThat(((Map<?, ?>) dokument.get("klassifikationen")).get(klassifikationCode))
                    .isEqualTo(List.of("wert"));
        }
    }

    private Antwort<Integer> kontakteSuchen(String messungId, int groesse) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(inhaberToken).queryParam("q", wort).queryParam("status", "AKTIV")
                .queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/kontakte/liste");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("eintraege").size(), abfragen(antwort));
    }

    private Antwort<Integer> protokollSuchen(String messungId, int groesse) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(inhaberToken).queryParam("benutzer", benutzer)
                .queryParam("seite", 0).queryParam("groesse", groesse)
                .when().get("/api/v1/protokoll");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("eintraege").size(), abfragen(antwort));
    }

    private Antwort<Integer> dublettenSuchen(String messungId, UUID dokumentId, String token) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(token).queryParam("dokumentId", dokumentId)
                .when().get("/api/v1/dubletten");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("$").size(), abfragen(antwort));
    }

    private List<Map<String, Object>> dublettenAntwort(String token, UUID dokumentId) {
        Response antwort = given().auth().oauth2(token).queryParam("dokumentId", dokumentId)
                .when().get("/api/v1/dubletten");
        antwort.then().statusCode(200);
        return antwort.jsonPath().getList("$");
    }

    private Antwort<Integer> beziehungenSuchen(String messungId, UUID dokumentId, String token) {
        Response antwort = given().header(ListenAbfragenMessFilter.ANFRAGE_HEADER, messungId)
                .auth().oauth2(token).queryParam("dokumentId", dokumentId)
                .when().get("/api/v1/dubletten/beziehungen");
        antwort.then().statusCode(200);
        return new Antwort<>(antwort.jsonPath().getList("$").size(), abfragen(antwort));
    }

    private List<Map<String, Object>> beziehungenAntwort(String token, UUID dokumentId) {
        Response antwort = given().auth().oauth2(token).queryParam("dokumentId", dokumentId)
                .when().get("/api/v1/dubletten/beziehungen");
        antwort.then().statusCode(200);
        return antwort.jsonPath().getList("$");
    }

    private void beziehungenAnzahlSetzen(int anzahl) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + MANDANT.schema() + ".dokument_beziehung where erstellt_von = ?")) {
                    loeschen.setString(1, dublettenRegel);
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
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                     + "values (?, ?, ?, 'ANHANG', ?)")) {
            for (int i = 0; i < anzahl; i++) {
                einfuegen.setObject(1, UUID.randomUUID());
                einfuegen.setObject(2, archivDokumente.getFirst());
                einfuegen.setObject(3, archivDokumente.get(i + 1));
                einfuegen.setString(4, dublettenRegel);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private void beziehungAnlegen(MandantCode mandant, UUID dokument, UUID kandidat) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                     + "values (?, ?, ?, 'ANHANG', ?)")) {
            einfuegen.setObject(1, UUID.randomUUID());
            einfuegen.setObject(2, dokument);
            einfuegen.setObject(3, kandidat);
            einfuegen.setString(4, dublettenRegel);
            einfuegen.executeUpdate();
        }
    }

    private void familienProbeSetzen(UUID kandidat, UUID hauptfassung, UUID dublettenDokument) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement quelle = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set quelle = ? where id = ?");
             PreparedStatement haupt = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set hauptfassung = false where id = ?");
             PreparedStatement beziehung = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                     + "values (?, ?, ?, 'FASSUNG', ?)")) {
            quelle.setString(1, "EMAIL");
            quelle.setObject(2, dublettenDokument);
            quelle.executeUpdate();
            quelle.setString(1, "SCAN");
            quelle.setObject(2, kandidat);
            quelle.executeUpdate();
            quelle.setString(1, "GENERATOR");
            quelle.setObject(2, hauptfassung);
            quelle.executeUpdate();
            haupt.setObject(1, kandidat);
            haupt.executeUpdate();
            beziehung.setObject(1, UUID.randomUUID());
            beziehung.setObject(2, kandidat);
            beziehung.setObject(3, hauptfassung);
            beziehung.setString(4, dublettenRegel);
            beziehung.executeUpdate();
        }
    }

    private void familieOhneHauptfassungSetzen(UUID kandidat, UUID fassung) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement haupt = verbindung.prepareStatement(
                     "update " + MANDANT.schema() + ".dokument set hauptfassung = false where id = ?");
             PreparedStatement beziehung = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) "
                     + "values (?, ?, ?, 'FASSUNG', ?)")) {
            haupt.setObject(1, kandidat);
            haupt.executeUpdate();
            haupt.setObject(1, fassung);
            haupt.executeUpdate();
            beziehung.setObject(1, UUID.randomUUID());
            beziehung.setObject(2, kandidat);
            beziehung.setObject(3, fassung);
            beziehung.setString(4, dublettenRegel);
            beziehung.executeUpdate();
        }
    }

    private void vertraulichkeitSetzen(UUID dokument, String vertraulichkeit, String personBenutzer)
            throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement("update " + MANDANT.schema()
                     + ".dokument set vertraulichkeit = ?, person_benutzer = ? where id = ?")) {
            aendern.setString(1, vertraulichkeit);
            aendern.setString(2, personBenutzer);
            aendern.setObject(3, dokument);
            aendern.executeUpdate();
        }
    }

    private void dublettenAnzahlSetzen(int anzahl) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + MANDANT.schema() + ".dublette where regel = ?");
             PreparedStatement einfuegen = verbindung.prepareStatement(
                     "insert into " + MANDANT.schema()
                             + ".dublette (id, dokument_id, kandidat_id, stufe, regel) "
                             + "values (?, ?, ?, 'SICHER', ?)")) {
            loeschen.setString(1, dublettenRegel);
            loeschen.executeUpdate();
            for (int i = 0; i < anzahl; i++) {
                einfuegen.setObject(1, UUID.randomUUID());
                einfuegen.setObject(2, archivDokumente.getFirst());
                einfuegen.setObject(3, archivDokumente.get(i + 1));
                einfuegen.setString(4, dublettenRegel);
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    private void dubletteAnlegen(MandantCode mandant, UUID dokument, UUID kandidat) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + mandant.schema()
                     + ".dublette (id, dokument_id, kandidat_id, stufe, regel) "
                     + "values (?, ?, ?, 'SICHER', ?)")) {
            einfuegen.setObject(1, UUID.randomUUID());
            einfuegen.setObject(2, dokument);
            einfuegen.setObject(3, kandidat);
            einfuegen.setString(4, dublettenRegel);
            einfuegen.executeUpdate();
        }
    }

    private void dublettenEntfernen(MandantCode mandant) throws SQLException {
        if (dublettenRegel == null) {
            return;
        }
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + mandant.schema() + ".dublette where regel = ?")) {
            loeschen.setString(1, dublettenRegel);
            loeschen.executeUpdate();
        }
    }

    private void beziehungenEntfernen(MandantCode mandant) throws SQLException {
        if (dublettenRegel == null) {
            return;
        }
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + mandant.schema() + ".dokument_beziehung where erstellt_von = ?")) {
                    loeschen.setString(1, dublettenRegel);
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

    private long abfragen(Response antwort) {
        return Long.parseLong(antwort.getHeader(ListenAbfragenMessFilter.ANZAHL_HEADER));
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
        pruefeAbfragen(liste, fuenf, fuenfzig, 50);
    }

    private void pruefeAbfragen(String liste, Messung<?> fuenf, Messung<?> zweite, int zweiteGroesse) {
        LOG.infof("Listenabfragen %s: 5=%d, %d=%d", liste, fuenf.abfragen(), zweiteGroesse, zweite.abfragen());
        assertThat(fuenf.abfragen()).as("%s: SQL-Abfragen dürfen nicht mit der Trefferzahl wachsen", liste)
                .isPositive().isEqualTo(zweite.abfragen());
    }

    private boolean mandantVorhanden(String code) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, code);
            try (var zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private String eindeutigeRegelAnlegen(String mandant) {
        String benutzer = "inhaber-" + mandant;
        Response stand = given().auth().oauth2(Testanmeldung.token(benutzer)).get("/api/v1/regeln");
        stand.then().statusCode(200);
        String code = "lp_" + UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> regel = new HashMap<>();
        regel.put("code", code);
        regel.put("art", null);
        regel.put("typ", "EINDEUTIG");
        regel.put("parameter", Map.of("felder", List.of("titel")));
        regel.put("schwere", "FEHLER");
        regel.put("meldung", "Ein Wert ist bereits erfasst.");
        regel.put("aktiv", true);
        Response angelegt = given().auth().oauth2(Testanmeldung.token(benutzer))
                .header("If-Match", stand.getHeader("ETag")).contentType("application/json")
                .body(regel).post("/api/v1/regeln");
        angelegt.then().statusCode(201);
        regelCodes.put(mandant, code);
        return code;
    }

    private void regelEntfernen(String mandant, String code) {
        String benutzer = "inhaber-" + mandant;
        var anmeldung = Testanmeldung.token(benutzer);
        Response stand = given().auth().oauth2(anmeldung).get("/api/v1/regeln");
        stand.then().statusCode(200);
        given().auth().oauth2(anmeldung).header("If-Match", stand.getHeader("ETag"))
                .delete("/api/v1/regeln/" + code).then().statusCode(204);
    }

    private void dokumentTitelSetzen(String mandant, UUID dokument, String titel) throws SQLException {
        dokumentTitelSetzen(mandant, List.of(dokument), titel);
    }

    private void dokumentTitelSetzen(String mandant, List<UUID> dokumente, String titel) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + new MandantCode(mandant).schema()
                             + ".dokument set titel = ? where id = any (?)")) {
            aendern.setString(1, titel);
            aendern.setArray(2, verbindung.createArrayOf("uuid", dokumente.toArray()));
            aendern.executeUpdate();
        }
    }

    private void eingangskorbLeeren(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + new MandantCode(mandant).schema()
                             + ".dokument set status = 'VERWORFEN' where id = any (?)")) {
            aendern.setArray(1, verbindung.createArrayOf("uuid", eingangDokumente.toArray()));
            aendern.executeUpdate();
        }
    }

    private UUID testDokument(String mandant, String art, String vertraulichkeit, boolean bestaetigt,
                              String erstelltVon, String status, String titel) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, art, vertraulichkeit,
                bestaetigt, erstelltVon, null, status));
        regelTestDokumente.computeIfAbsent(mandant, ignored -> new ArrayList<>()).add(id);
        dokumentTitelSetzen(mandant, id, titel);
        return id;
    }

    private Response eingangskorbLesen(String benutzer) {
        Response antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .queryParam("seite", 0).queryParam("groesse", 100).get("/api/v1/eingangskorb");
        antwort.then().statusCode(200);
        return antwort;
    }

    private Response einzelnesDokumentLesen(String benutzer, UUID dokumentId) {
        Response antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .get("/api/v1/dokumente/" + dokumentId);
        antwort.then().statusCode(200);
        return antwort;
    }

    private List<RegelPruefung.Warnung> eindeutigkeitPruefen(MandantCode mandant, UUID dokumentId, String art,
                                                              String titel) throws Exception {
        return messen(mandant, () -> regelPruefung.warnungenJeSeite(regelPruefung.regeln(),
                List.of(new RegelPruefung.DokumentWerte(dokumentId, art, Map.of("titel", titel)))))
                .ergebnis().getOrDefault(dokumentId, List.of());
    }

    private List<?> warnungen(Response antwort, UUID dokumentId) {
        List<?> eintraege = antwort.jsonPath().getList("eintraege");
        for (Object eintrag : eintraege) {
            if (eintrag instanceof Map<?, ?> map && dokumentId.toString().equals(map.get("id"))) {
                return (List<?>) map.get("warnungen");
            }
        }
        throw new AssertionError("Dokument fehlt im Eingangskorb: " + dokumentId);
    }

    private Object warnung(String code, List<?> warnungen) {
        return warnungen.stream().filter(eintrag -> eintrag instanceof Map<?, ?> map
                && code.equals(map.get("code"))).findFirst().orElse(null);
    }

    private List<String> warnungscodes(Response antwort, UUID dokumentId) {
        return warnungen(antwort, dokumentId).stream()
                .filter(eintrag -> eintrag instanceof Map<?, ?>)
                .map(eintrag -> ((Map<?, ?>) eintrag).get("code").toString()).toList();
    }

    private <T> Messung<T> messen(Supplier<T> abfrage) throws Exception {
        return messen(MANDANT, abfrage);
    }

    private <T> Messung<T> messen(MandantCode mandant, Supplier<T> abfrage) throws Exception {
        return worker.submit(() -> {
            ListenAbfragenMessung.direkteAbfrageStarten();
            try {
                T ergebnis = kontext.mit(mandant, () -> QuarkusTransaction.requiringNew().call(abfrage::get));
                return new Messung<>(ergebnis, ListenAbfragenMessung.direkteAbfrageAnzahl());
            } finally {
                ListenAbfragenMessung.direkteAbfrageBeenden();
            }
        }).get(60, TimeUnit.SECONDS);
    }

    private <T> Messung<T> messenRessource(Function<String, Antwort<T>> anfrage) throws Exception {
        String id = UUID.randomUUID().toString();
        Antwort<T> antwort = worker.submit(() -> anfrage.apply(id)).get(60, TimeUnit.SECONDS);
        return new Messung<>(antwort.ergebnis(), antwort.abfragen());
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
                                ? verbindungBeobachten(verbindung) : ergebnis;
                    });
        }

        private Connection verbindungBeobachten(Connection original) {
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                        if (Set.of("prepareStatement", "prepareCall", "createStatement").contains(method.getName())) {
                            String sql = args != null && args.length > 0 && args[0] instanceof String text ? text : "";
                            ListenAbfragenMessung.zaehlenInAktiverAnfrage(sql);
                        }
                        return aufrufen(original, method, args);
                    });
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
