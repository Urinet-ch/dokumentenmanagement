package ch.urinet.archiv.steuer;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerMarkierungRepository;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerUebersicht;
import ch.urinet.archiv.steuer.adapter.out.sicherheit.SteuerSichtfilterPlatzhalter;
import ch.urinet.archiv.steuer.application.SteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage.Zeile;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerMarkierungStatus;
import io.agroal.api.AgroalDataSource;
import org.apache.commons.csv.CSVFormat;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Und;
import io.cucumber.java.de.Wenn;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.restassured.response.Response;
import io.restassured.http.ContentType;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;

public class SteuerUebersichtSchritte {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Instant ZEIT = Instant.parse("2026-01-01T00:00:00Z");
    private final UUID dokument = UUID.randomUUID();
    private int jahr;
    private ExecutorService worker;
    private List<Zeile> ergebnis;
    private Response restAntwort;
    private SteuerkategorienAbfrageKonfiguration original;
    private boolean dokumentAngelegt;

    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject Instance<EntityManager> em;
    @Inject JdbcSteuerMarkierungRepository markierungen;
    @Inject JdbcSteuerUebersicht uebersicht;
    @Inject SteuerkategorienAbfrageKonfiguration kategorien;

    @Before("@steuer-uebersicht")
    public void vorbereiten() throws SQLException {
        worker = Executors.newSingleThreadExecutor();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            for (String code : List.of(MANDANT.wert(), "vhf-gsk")) {
                abfrage.setString(1, code);
                try (ResultSet ergebnis = abfrage.executeQuery()) {
                    if (!ergebnis.next()) provisionierung.anlegen(code, null, null);
                }
            }
        }
        jahr = im(() -> ((Number) em.get().createNativeQuery("""
                select g from generate_series(2477, 9999) g
                where not exists (select 1 from steuer_markierung_version v where v.steuerjahr = g)
                  and not exists (select 1 from m_vhf_gsk.steuer_markierung_version v where v.steuerjahr = g)
                  and not exists (select 1 from steuer_jahresfreigabe f where f.jahr = g)
                  and not exists (select 1 from m_vhf_gsk.steuer_jahresfreigabe f where f.jahr = g)
                order by g limit 1
                """).getSingleResult()).intValue());
        original = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(freigeschaltet(), SteuerkategorienAbfrageKonfiguration.class);
    }

    @After("@steuer-uebersicht")
    public void beenden() throws SQLException {
        try {
            if (dokumentAngelegt) Testdokumente.loeschen(datenbank.get(), MANDANT.wert(), List.of(dokument));
        } finally {
            if (original != null) QuarkusMock.installMockForType(original, SteuerkategorienAbfrageKonfiguration.class);
            if (worker != null) worker.shutdown();
        }
    }

    @Angenommen("ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres")
    public void dokumentAnlegen() {
        im(() -> {
            em.get().createNativeQuery("""
                    insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, partner_name,
                                          vertraulichkeit, bestaetigt, bestaetigt_von)
                    values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, :jahr, 'Partner A',
                            'NORMAL', now(), 'test')
                    """).setParameter("id", dokument).setParameter("datum", LocalDate.of(jahr - 1, 12, 31))
                    .setParameter("jahr", jahr).executeUpdate();
            return null;
        });
        dokumentAngelegt = true;
    }

    @Und("zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert")
    public void markieren() {
        im(() -> {
            for (String wert : List.of("12.34", "3.66", "100.00", "200.00")) {
                SteuerMarkierung markierung = SteuerMarkierung.neu(UUID.randomUUID(), dokument, jahr,
                        new SteuerKategorie("FIRMA_A", "Firma A", SteuerBereich.FIRMA, "v1"),
                        new BigDecimal(wert), "CHF", SteuerBetragQuelle.MANUELL, true, "Teilbetrag", "test", ZEIT);
                markierungen.anlegen(markierung);
                if (!wert.equals("100.00")) {
                    markierungen.versionAnhaengen(markierung.statusSetzen(
                            wert.equals("200.00") ? SteuerMarkierungStatus.ABGELEHNT
                                    : SteuerMarkierungStatus.BESTAETIGT, "test", ZEIT.plusSeconds(1)), 1);
                }
            }
            return null;
        });
    }

    @Wenn("ich die Steuerübersicht für das Geschäftsjahr lese")
    public void lesen() {
        ergebnis = im(() -> service("inhaber").laden(jahr));
        restAntwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuer/uebersicht/" + jahr);
    }

    private SteuerUebersicht service(String rolle) {
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> {
                    if ("hasRole".equals(methode.getName())) return rolle.equals(args[0]);
                    throw new UnsupportedOperationException(methode.getName());
                });
        return new SteuerUebersicht(new SteuerSichtfilterPlatzhalter(identitaet), freigeschaltet(), uebersicht, null);
    }

    private SteuerkategorienAbfrageKonfiguration freigeschaltet() {
        return new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return "FIRMA_A".equals(code)
                        ? Optional.of(new SteuerKategorie("FIRMA_A", "Firma A", SteuerBereich.FIRMA, "v1"))
                        : Optional.empty();
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return code.equals("FIRMA_A") ? Optional.of(Vertraulichkeit.NORMAL) : Optional.empty();
            }
        };
    }

    @Dann("enthält sie nur die beiden bestätigten Werte und ihre SQL-Summen")
    public void summenPruefen() {
        restAntwort.then().statusCode(200)
                .body("size()", equalTo(2))
                .body("[0].dokumentId", equalTo(dokument.toString()))
                .body("[0].dokumentPfad", equalTo("/dokument/" + dokument))
                .body("[0].partner", equalTo("Partner A"))
                .body("[0].datum", equalTo((jahr - 1) + "-12-31"))
                .body("[0].kategorieCode", equalTo("FIRMA_A"))
                .body("[0].betrag", anyOf(equalTo("12.34"), equalTo("3.66")))
                .body("[0].waehrung", equalTo("CHF"))
                .body("[0].kategorieSumme", equalTo("16.00"))
                .body("[0].jahresSumme", equalTo("16.00"));
        assertThat(ergebnis).hasSize(2).allSatisfy(zeile -> {
            assertThat(zeile.kategorieSumme()).isEqualByComparingTo("16.00");
            assertThat(zeile.jahresSumme()).isEqualByComparingTo("16.00");
            assertThat(zeile.datum()).isEqualTo(LocalDate.of(jahr - 1, 12, 31));
            assertThat(zeile.dokumentId()).isEqualTo(dokument);
            assertThat(zeile.partner()).isEqualTo("Partner A");
        });
        assertThat(im(() -> uebersicht.laden(jahr - 1))).noneMatch(z -> z.dokumentId().equals(dokument));
    }

    @Und("CSV und XLSX enthalten dieselben bestätigten Zeilen samt Dokumentreferenz")
    public void tabellenexportMitUebersichtVergleichen() throws IOException {
        byte[] csv = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv").then().statusCode(200)
                .extract().asByteArray();
        assertThat(csv).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        var records = CSVFormat.DEFAULT.builder().setDelimiter(';').get()
                .parse(new StringReader(new String(csv, StandardCharsets.UTF_8).substring(1))).getRecords();
        assertThat(records).hasSize(ergebnis.size() + 1);
        for (Zeile zeile : ergebnis) {
            String datum = DateTimeFormatter.ofPattern("dd.MM.uuuu").format(zeile.datum());
            assertThat(records).anySatisfy(record -> {
                assertThat(record.get(0)).isEqualTo(Integer.toString(jahr));
                assertThat(record.get(1)).isEqualTo(zeile.kategorieCode());
                assertThat(record.get(2)).isEqualTo(zeile.kategorieName());
                assertThat(record.get(3)).isEqualTo(datum);
                assertThat(record.get(4)).isEqualTo(zeile.partner());
                assertThat(record.get(5)).isEqualTo(zeile.betrag().toPlainString());
                assertThat(record.get(6)).isEqualTo(zeile.waehrung());
                assertThat(record.get(7)).isEqualTo("BESTAETIGT");
                assertThat(record.get(8)).isEqualTo("/dokument/" + zeile.dokumentId());
            });
        }

        byte[] xlsx = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + jahr + "/export/xlsx").then().statusCode(200)
                .extract().asByteArray();
        String arbeitsmappe = xlsxInhalt(xlsx);
        assertThat(arbeitsmappe.split("<row r=").length - 1).isEqualTo(ergebnis.size() + 1);
        for (Zeile zeile : ergebnis) {
            assertThat(arbeitsmappe).contains(Integer.toString(jahr), zeile.kategorieCode(),
                    zeile.kategorieName(), DateTimeFormatter.ofPattern("dd.MM.uuuu").format(zeile.datum()),
                    zeile.partner(), zeile.betrag().toPlainString(), zeile.waehrung(), "BESTAETIGT",
                    "/dokument/" + zeile.dokumentId());
        }
        assertThat(arbeitsmappe).doesNotContain("100.00", "200.00");
    }

    @Und("geänderte Belegangaben erscheinen in der Übersicht")
    public void belegAendern() {
        var historien = im(() -> ergebnis.stream().map(z -> markierungen.historie(z.markierungId())).toList());
        im(() -> {
            em.get().createNativeQuery("update dokument set partner_name = 'Partner B', datum = :datum where id = :id")
                    .setParameter("datum", LocalDate.of(jahr, 1, 1)).setParameter("id", dokument).executeUpdate();
            return null;
        });
        assertThat(im(() -> uebersicht.laden(jahr))).allSatisfy(zeile -> {
            assertThat(zeile.partner()).isEqualTo("Partner B");
            assertThat(zeile.datum()).isEqualTo(LocalDate.of(jahr, 1, 1));
        });
        assertThat(im(() -> ergebnis.stream().map(z -> markierungen.historie(z.markierungId())).toList()))
                .isEqualTo(historien);
    }

    @Und("ohne vollständiges Steuerrecht werden keine Summen geliefert")
    public void sichtVerweigert() {
        assertThatThrownBy(() -> im(() -> service("treuhaender").laden(jahr)))
                .isInstanceOf(FachFehler.class);
        for (String benutzer : List.of("treuhaender-urinet", "mitarbeiter-urinet", "geschaeftsstelle-vhf-gsk")) {
            given().auth().oauth2(Testanmeldung.token(benutzer))
                    .get("/api/v1/steuer/uebersicht/" + jahr).then().statusCode(403);
        }
    }

    @Und("eine aktive Jahresfreigabe erlaubt dem Treuhänder die Übersicht und Exporte")
    public void treuhaenderMitFreigabe() {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).contentType(ContentType.JSON)
                .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-urinet")))
                .post("/api/v1/steuer/jahresfreigaben").then().statusCode(204);
        String token = Testanmeldung.token("treuhaender-urinet");
        given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr)
                .then().statusCode(200).body("size()", equalTo(2));
        String csv = given().auth().oauth2(token).get("/api/v1/steuerjahre/" + jahr + "/export/csv")
                .then().statusCode(200).extract().asString();
        assertThat(csv).contains("Partner B");
        given().auth().oauth2(token).get("/api/v1/steuerjahre/" + jahr + "/export/xlsx")
                .then().statusCode(200);
    }

    @Und("ein anderer Mandant sieht und ändert weder die Übersicht noch die Markierungen")
    public void mandantenIsolation() throws IOException {
        String fremder = Testanmeldung.token("inhaber-vhf-gsk");
        UUID markierung = ergebnis.getFirst().markierungId();
        given().auth().oauth2(fremder).get("/api/v1/steuer/uebersicht/" + jahr)
                .then().statusCode(200).body("size()", equalTo(0));
        String partner = ergebnis.getFirst().partner();
        String csv = given().auth().oauth2(fremder)
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv").then().statusCode(200)
                .extract().asString();
        assertThat(csv).doesNotContain(partner);
        byte[] xlsx = given().auth().oauth2(fremder)
                .get("/api/v1/steuerjahre/" + jahr + "/export/xlsx").then().statusCode(200)
                .extract().asByteArray();
        assertThat(xlsxInhalt(xlsx)).doesNotContain(partner);
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung)
                .then().statusCode(200);
        Map<String, Object> angaben = Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A",
                "betrag", "12.34", "waehrung", "CHF", "betragQuelle", "MANUELL",
                "teilbetrag", true, "begruendung", "Synthetisch");
        Map<String, Object> mehrfach = Map.of("markierungen", List.of(
                Map.of("markierungId", markierung, "etag", "\"2\"")), "steuerjahr", jahr,
                "begruendung", "Korrektur");
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen";
        String einzel = basis + "/" + markierung;
        given().auth().oauth2(fremder).get(basis).then().statusCode(404);
        given().auth().oauth2(fremder).contentType(ContentType.JSON).body(angaben)
                .post(basis).then().statusCode(404);
        given().auth().oauth2(fremder).get(einzel).then().statusCode(404);
        given().auth().oauth2(fremder).get(einzel + "/historie").then().statusCode(404);
        given().auth().oauth2(fremder).header("If-Match", "\"2\"").contentType(ContentType.JSON)
                .body(angaben).patch(einzel).then().statusCode(404);
        given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                .post(einzel + "/bestaetigen").then().statusCode(404);
        given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                .post(einzel + "/ablehnen").then().statusCode(404);
        given().auth().oauth2(fremder).contentType(ContentType.JSON).body(mehrfach)
                .patch(basis + "/mehrfach").then().statusCode(404);
        Map<String, Object> auswahl = Map.of("markierungen", List.of(Map.of(
                "dokumentId", dokument, "markierungId", markierung, "etag", "\"2\"")), "steuerjahr", jahr,
                "begruendung", "Fremder Mandant");
        given().auth().oauth2(fremder).contentType(ContentType.JSON).body(auswahl)
                .patch("/api/v1/steuer/uebersicht/" + jahr + "/mehrfach").then().statusCode(412);
        assertThat(im(() -> markierungen.historie(markierung))).hasSize(2);
        String inhaber = Testanmeldung.token("inhaber-urinet");
        Map<String, Object> ohneGrund = Map.of("markierungen", auswahl.get("markierungen"), "steuerjahr", jahr);
        given().auth().oauth2(inhaber).contentType(ContentType.JSON).body(ohneGrund)
                .patch("/api/v1/steuer/uebersicht/" + jahr + "/mehrfach").then().statusCode(422);
        assertThat(im(() -> markierungen.historie(markierung))).hasSize(2);
        given().auth().oauth2(inhaber).contentType(ContentType.JSON).body(auswahl)
                .patch("/api/v1/steuer/uebersicht/" + jahr + "/mehrfach").then().statusCode(204);
        assertThat(im(() -> markierungen.historie(markierung))).hasSize(3);
        Number protokolle = im(() -> (Number) em.get().createNativeQuery("""
                select count(*) from zugriff_protokoll
                where dokument_id = :dokument and aktion = 'STEUER_MARKIERUNG_AENDERN'
                  and details ->> 'steuerMarkierungId' = :markierung
                """).setParameter("dokument", dokument).setParameter("markierung", markierung.toString())
                .getSingleResult());
        assertThat(protokolle.intValue()).isEqualTo(1);
    }

    private String xlsxInhalt(byte[] xlsx) throws IOException {
        StringBuilder inhalt = new StringBuilder();
        Path temporär = Files.createTempFile("steuerexport-test-", ".xlsx");
        try {
            Files.write(temporär, xlsx);
            try (ZipFile zip = new ZipFile(temporär.toFile(), StandardCharsets.UTF_8)) {
                var eintraege = zip.entries();
                while (eintraege.hasMoreElements()) {
                    try (var quelle = zip.getInputStream(eintraege.nextElement())) {
                        inhalt.append(new String(quelle.readAllBytes(), StandardCharsets.UTF_8));
                    }
                }
            }
        } finally {
            Files.deleteIfExists(temporär);
        }
        return inhalt.toString();
    }

    private <T> T im(Supplier<T> arbeit) {
        try {
            return worker.submit(() -> kontext.mit(MANDANT,
                    () -> QuarkusTransaction.requiringNew().call(arbeit::get))).get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException laufzeit ? laufzeit : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }
}
