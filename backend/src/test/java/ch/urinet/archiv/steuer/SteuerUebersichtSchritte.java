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
import io.quarkus.arc.ClientProxy;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;
import io.restassured.response.Response;
import io.restassured.http.ContentType;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertAll;

public class SteuerUebersichtSchritte {
    private record ApiFehler(String type, String title, String detail, String fehlercode) { }

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final MandantCode VERBAND = new MandantCode("vhf-gsk");
    private static final MandantCode PRIVAT = new MandantCode("steuer-privat");
    private static final Instant ZEIT = Instant.parse("2026-01-01T00:00:00Z");
    private final UUID dokument = UUID.randomUUID();
    private int jahr;
    private boolean jahresfreigabeAktiv;
    private String erwarteterPartner = "Partner A";
    private ExecutorService worker;
    private List<Zeile> ergebnis;
    private Response restAntwort;
    private SteuerkategorienAbfrageKonfiguration original;
    private UUID unbestaetigtesDokument;
    private UUID nichtArchiviertesDokument;
    private UUID nurImMandanten;
    private Response dokumentInhaber;
    private Response dokumentMitarbeiter;
    private Response unbestaetigterExport;
    private Response unbestaetigtAnlegen;
    private Response treuhaenderUebersicht;
    private Response treuhaenderCsv;
    private Response treuhaenderXlsx;
    private final Map<String, Long> verweigerungenVorher = new java.util.HashMap<>();

    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject Instance<EntityManager> em;
    @Inject JdbcSteuerMarkierungRepository markierungen;
    @Inject JdbcSteuerUebersicht uebersicht;
    @Inject SteuerkategorienAbfrageKonfiguration kategorien;

    @Before("@infra-steuer-uebersicht-testsetup")
    public void vorbereiten() throws SQLException {
        erwarteterPartner = "Partner A";
        worker = Executors.newSingleThreadExecutor();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            for (String code : List.of(MANDANT.wert(), VERBAND.wert(), PRIVAT.wert())) {
                abfrage.setString(1, code);
                try (ResultSet ergebnis = abfrage.executeQuery()) {
                    if (!ergebnis.next()) provisionierung.anlegen(code, null, null);
                }
            }
        }
        jahr = im(() -> ((Number) em.get().createNativeQuery("""
                select g from generate_series(2477, 9998) g
                where not exists (select 1 from steuer_markierung_version v where v.steuerjahr in (g, g + 1))
                  and not exists (select 1 from m_vhf_gsk.steuer_markierung_version v where v.steuerjahr in (g, g + 1))
                  and not exists (select 1 from steuer_jahresfreigabe f where f.jahr in (g - 1, g, g + 1))
                  and not exists (select 1 from m_vhf_gsk.steuer_jahresfreigabe f where f.jahr in (g - 1, g, g + 1))
                  and not exists (select 1 from m_steuer_privat.steuer_markierung_version v where v.steuerjahr in (g, g + 1))
                  and not exists (select 1 from m_steuer_privat.steuer_jahresfreigabe f where f.jahr in (g - 1, g, g + 1))
                order by g limit 1
                """).getSingleResult()).intValue());
        original = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(freigeschaltet(), SteuerkategorienAbfrageKonfiguration.class);
    }

    @After("@infra-steuer-uebersicht-testaufraeumen")
    public void beenden() {
        assertAll("Steuerübersicht zurücksetzen",
                () -> { if (jahresfreigabeAktiv) treuhaenderFreigabeWiderrufen(); },
                () -> Testdokumente.loeschen(datenbank.get(), MANDANT.wert(),
                        Stream.of(dokument, unbestaetigtesDokument, nichtArchiviertesDokument, nurImMandanten)
                                .filter(Objects::nonNull).toList()),
                () -> Testdokumente.loeschen(datenbank.get(), VERBAND.wert(), List.of(dokument)),
                () -> Testdokumente.loeschen(datenbank.get(), PRIVAT.wert(), List.of(dokument)),
                () -> {
                    if (original != null) {
                        QuarkusMock.installMockForType(original, SteuerkategorienAbfrageKonfiguration.class);
                    }
                },
                () -> { if (worker != null) worker.shutdown(); });
    }

    @Angenommen("ein archivierter Firmenbeleg liegt vor der Kalenderjahresgrenze seines Geschäftsjahres")
    public void dokumentAnlegen() {
        for (var fall : List.of(
                new MandantenBeleg(MANDANT, "Partner A", "FIRMA_A", "Firma A", SteuerBereich.FIRMA),
                new MandantenBeleg(VERBAND, "Partner V", "FIRMA_A", "Firma A", SteuerBereich.FIRMA),
                new MandantenBeleg(PRIVAT, "Partner P", "PRIVAT_A", "Privat A", SteuerBereich.PRIVAT))) {
            im(fall.mandant(), () -> {
                em.get().createNativeQuery("""
                    insert into dokument (id, quelle, erstellt_von, status, datum, geschaeftsjahr, partner_name,
                                          vertraulichkeit, bestaetigt, bestaetigt_von)
                    values (:id, 'GENERATOR', 'test', 'ARCHIVIERT', :datum, :jahr, :partner,
                            'NORMAL', now(), 'test')
                    """).setParameter("id", dokument).setParameter("datum", LocalDate.of(jahr - 1, 12, 31))
                    .setParameter("partner", fall.partner())
                    .setParameter("jahr", jahr).executeUpdate();
                return null;
            });
        }
    }

    @Und("dieselbe Datei hat im Folgejahr eine bestätigte Markierung einer anderen Kategorie und einen unbestätigten Betrag")
    public void weitereKategorieImFolgejahr() {
        im(() -> {
            SteuerMarkierung bestaetigt = SteuerMarkierung.neu(UUID.randomUUID(), dokument, jahr + 1,
                    new SteuerKategorie("FIRMA_B", "Firma B", SteuerBereich.FIRMA, "v1"),
                    new BigDecimal("9.99"), "CHF", SteuerBetragQuelle.MANUELL, true, "Teilbetrag", "test", ZEIT);
            markierungen.anlegen(bestaetigt);
            markierungen.versionAnhaengen(bestaetigt.statusSetzen(SteuerMarkierungStatus.BESTAETIGT,
                    "test", ZEIT.plusSeconds(1)), 1);
            SteuerMarkierung unbestaetigt = SteuerMarkierung.neu(UUID.randomUUID(), dokument, jahr + 1,
                    new SteuerKategorie("FIRMA_B", "Firma B", SteuerBereich.FIRMA, "v1"),
                    new BigDecimal("999.00"), "CHF", SteuerBetragQuelle.MANUELL, true, "Teilbetrag", "test", ZEIT);
            markierungen.anlegen(unbestaetigt);
            return null;
        });
    }

    @Und("zwei bestätigte Teilbeträge sowie unbestätigte und abgelehnte Werte sind markiert")
    public void markieren() {
        for (var fall : List.of(
                new MandantenBeleg(MANDANT, "Partner A", "FIRMA_A", "Firma A", SteuerBereich.FIRMA),
                new MandantenBeleg(VERBAND, "Partner V", "FIRMA_A", "Firma A", SteuerBereich.FIRMA),
                new MandantenBeleg(PRIVAT, "Partner P", "PRIVAT_A", "Privat A", SteuerBereich.PRIVAT))) {
            List<String> betraege = switch (fall.mandant().wert()) {
                case "urinet" -> List.of("12.34", "3.66", "100.00", "200.00");
                case "vhf-gsk" -> List.of("21.11", "22.22", "300.00", "400.00");
                default -> List.of("31.11", "32.22", "500.00", "600.00");
            };
            im(fall.mandant(), () -> {
                for (String wert : betraege) {
                    boolean kiVorschlag = List.of("100.00", "300.00", "500.00").contains(wert);
                    SteuerMarkierung markierung = SteuerMarkierung.neu(UUID.randomUUID(), dokument, jahr,
                            new SteuerKategorie(fall.kategorieCode(), fall.kategorieName(), fall.bereich(), "v1"),
                            new BigDecimal(wert), "CHF",
                            kiVorschlag ? SteuerBetragQuelle.KI_VORSCHLAG : SteuerBetragQuelle.MANUELL,
                            true, "Teilbetrag", "test", ZEIT);
                    markierungen.anlegen(markierung);
                    if (!List.of("100.00", "300.00", "500.00").contains(wert)) {
                        markierungen.versionAnhaengen(markierung.statusSetzen(
                                List.of("200.00", "400.00", "600.00").contains(wert)
                                        ? SteuerMarkierungStatus.ABGELEHNT : SteuerMarkierungStatus.BESTAETIGT,
                                "test", ZEIT.plusSeconds(1)), 1);
                    }
                }
                return null;
            });
        }
    }

    @Wenn("ich die Steuerübersicht für das Geschäftsjahr lese")
    public void lesen() {
        ergebnis = im(() -> uebersicht.laden(jahr, null, 0, 100));
        restAntwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuer/uebersicht/" + jahr);
    }

    private SteuerkategorienAbfrageKonfiguration freigeschaltet() {
        return new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

            @Override
            public Optional<SteuerKategorie> aktiveKategorie(String code) {
                return switch (code) {
                    case "FIRMA_A" -> Optional.of(
                            new SteuerKategorie("FIRMA_A", "Firma A", SteuerBereich.FIRMA, "v1"));
                case "FIRMA_B" -> Optional.of(
                            new SteuerKategorie("FIRMA_B", "Firma B", SteuerBereich.FIRMA, "v1"));
                    case "PRIVAT_A" -> Optional.of(
                            new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1"));
                    default -> Optional.empty();
                };
            }

            @Override
            public Optional<Vertraulichkeit> mindestVertraulichkeit(String code) {
                return List.of("FIRMA_A", "FIRMA_B", "PRIVAT_A").contains(code)
                        ? Optional.of(Vertraulichkeit.NORMAL) : Optional.empty();
            }
        };
    }

    @Dann("enthält sie nur die beiden bestätigten Werte und ihre SQL-Summen")
    public void summenPruefen() {
        restAntwort.then().statusCode(200)
                .body("zeilen.size()", equalTo(2))
                .body("zeilen[0].dokumentId", equalTo(dokument.toString()))
                .body("zeilen[0].dokumentPfad", equalTo("/dokument/" + dokument))
                .body("zeilen[0].partner", equalTo("Partner A"))
                .body("zeilen[0].datum", equalTo((jahr - 1) + "-12-31"))
                .body("zeilen[0].kategorieCode", equalTo("FIRMA_A"))
                .body("zeilen[0].betrag", anyOf(equalTo("12.34"), equalTo("3.66")))
                .body("zeilen[0].waehrung", equalTo("CHF"))
                .body("zeilen[0].kategorieSumme", equalTo("16.00"))
                .body("zeilen[0].jahresSumme", equalTo("16.00"));
        assertThat(ergebnis).hasSize(2).allSatisfy(zeile -> {
            assertThat(zeile.kategorieSumme()).isEqualByComparingTo("16.00");
            assertThat(zeile.jahresSumme()).isEqualByComparingTo("16.00");
            assertThat(zeile.datum()).isEqualTo(LocalDate.of(jahr - 1, 12, 31));
            assertThat(zeile.dokumentId()).isEqualTo(dokument);
            assertThat(zeile.partner()).isEqualTo("Partner A");
        });
        assertThat(im(() -> uebersicht.laden(jahr - 1, null, 0, 100))).noneMatch(z -> z.dokumentId().equals(dokument));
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
        erwarteterPartner = "Partner B";
        var historien = im(() -> ergebnis.stream().map(z -> markierungen.historie(z.markierungId())).toList());
        im(() -> {
            em.get().createNativeQuery("update dokument set partner_name = 'Partner B', datum = :datum where id = :id")
                    .setParameter("datum", LocalDate.of(jahr, 1, 1)).setParameter("id", dokument).executeUpdate();
            return null;
        });
        assertThat(im(() -> uebersicht.laden(jahr, null, 0, 100))).allSatisfy(zeile -> {
            assertThat(zeile.partner()).isEqualTo("Partner B");
            assertThat(zeile.datum()).isEqualTo(LocalDate.of(jahr, 1, 1));
        });
        assertThat(im(() -> ergebnis.stream().map(z -> markierungen.historie(z.markierungId())).toList()))
                .isEqualTo(historien);
    }

    @Und("ohne vollständiges Steuerrecht werden keine Summen geliefert")
    public void sichtVerweigert() {
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen";
        String export = "/api/v1/steuerjahre/" + jahr + "/export/";
        for (String benutzer : List.of("mitarbeiter-urinet", "geschaeftsstelle-vhf-gsk")) {
            String token = Testanmeldung.token(benutzer);
            Response uebersichtAntwort = given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr);
            assertThat(uebersichtAntwort.statusCode()).isEqualTo(403);
            assertThat(uebersichtAntwort.asString()).doesNotContain(dokument.toString(), "Partner A", "12.34",
                    "3.66", "16.00");
            Response markierungenAntwort = given().auth().oauth2(token).get(basis);
            assertThat(markierungenAntwort.statusCode()).isEqualTo(403);
            assertThat(markierungenAntwort.asString()).doesNotContain(dokument.toString(), "Partner A", "12.34",
                    "3.66", "16.00");
            Response anlegenAntwort = given().auth().oauth2(token).contentType(ContentType.JSON)
                    .body(Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A", "betrag", "1.00",
                            "waehrung", "CHF", "betragQuelle", "DOKUMENT", "teilbetrag", false))
                    .post(basis);
            assertThat(anlegenAntwort.statusCode()).isEqualTo(403);
            assertThat(anlegenAntwort.asString()).doesNotContain(dokument.toString(), "Partner A", "12.34",
                    "3.66", "16.00");
            Response csvAntwort = given().auth().oauth2(token).get(export + "csv");
            assertThat(csvAntwort.statusCode()).isEqualTo(403);
            assertThat(csvAntwort.asString()).doesNotContain(dokument.toString(), "Partner A", "12.34",
                    "3.66", "16.00");
            Response xlsxAntwort = given().auth().oauth2(token).get(export + "xlsx");
            assertThat(xlsxAntwort.statusCode()).isEqualTo(403);
            assertThat(xlsxAntwort.asString()).doesNotContain(dokument.toString(), "Partner A", "12.34",
                    "3.66", "16.00");
        }
    }

    @Und("eine aktive Jahresfreigabe erlaubt dem Treuhänder die Übersicht und Exporte")
    public void treuhaenderMitFreigabe() {
        jahresfreigabeErteilen();
        String token = Testanmeldung.token("treuhaender-urinet");
        String uebersichtPfad = "/api/v1/steuer/uebersicht/" + jahr;
        String exportPfad = "/api/v1/steuerjahre/" + jahr + "/export/";
        Response uebersichtAntwort = given().auth().oauth2(token).header("X-Mandant", "vhf-gsk")
                .get(uebersichtPfad);
        uebersichtAntwort.then().statusCode(200).body("zeilen.size()", equalTo(2));
        assertThat(uebersichtAntwort.asString()).contains(erwarteterPartner).doesNotContain("Partner V");
        String csv = given().auth().oauth2(token).header("X-Mandant", "vhf-gsk")
                .get(exportPfad + "csv").then().statusCode(200).extract().asString();
        assertThat(csv).contains(erwarteterPartner).doesNotContain("Partner V");
        byte[] xlsx = given().auth().oauth2(token).header("X-Mandant", "vhf-gsk")
                .get(exportPfad + "xlsx").then().statusCode(200).extract().asByteArray();
        assertThat(xlsxInhalt(xlsx)).contains(erwarteterPartner).doesNotContain("Partner V");
        Response anderesJahr = given().auth().oauth2(token)
                .get("/api/v1/steuer/uebersicht/" + (jahr - 1));
        assertThat(anderesJahr.statusCode()).isEqualTo(403);
        keineSteuerdaten(anderesJahr);
        for (String format : List.of("csv", "xlsx")) {
            Response exportAnderesJahr = given().auth().oauth2(token)
                    .get("/api/v1/steuerjahre/" + (jahr - 1) + "/export/" + format);
            assertThat(exportAnderesJahr.statusCode()).isEqualTo(403);
            keineSteuerdaten(exportAnderesJahr);
        }
    }

    @Wenn("der Inhaber diese Jahresfreigabe widerruft")
    public void treuhaenderFreigabeWiderrufen() {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .post("/api/v1/steuer/jahresfreigaben/" + jahr + "/"
                        + Testanmeldung.sub("treuhaender-urinet") + "/widerrufen")
                .then().statusCode(204);
        jahresfreigabeAktiv = false;
    }

    @Und("das Folgejahr enthält nur die bestätigte andere Kategorie, auch im Export")
    public void folgejahrEnthaeltNurBestaetigteKategorie() {
        Response uebersichtAntwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuer/uebersicht/" + (jahr + 1));
        uebersichtAntwort.then().statusCode(200)
                .body("zeilen.size()", equalTo(1))
                .body("zeilen[0].kategorieCode", equalTo("FIRMA_B"))
                .body("zeilen[0].betrag", equalTo("9.99"))
                .body("zeilen[0].kategorieSumme", equalTo("9.99"))
                .body("zeilen[0].jahresSumme", equalTo("9.99"));
        assertThat(uebersichtAntwort.asString()).doesNotContain("999.00", "FIRMA_A");

        String csv = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + (jahr + 1) + "/export/csv")
                .then().statusCode(200).extract().asString();
        assertThat(csv).contains("FIRMA_B", "9.99").doesNotContain("999.00", "FIRMA_A");
        assertThat(csv.lines().toList()).hasSize(2);

        jahresfreigabeErteilen();
        String token = Testanmeldung.token("treuhaender-urinet");
        given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr).then().statusCode(200);
        Response uebersichtOhneFreigabe = given().auth().oauth2(token)
                .get("/api/v1/steuer/uebersicht/" + (jahr + 1));
        uebersichtOhneFreigabe.then().statusCode(403);
        keineSteuerdaten(uebersichtOhneFreigabe);
        for (String format : List.of("csv", "xlsx")) {
            Response exportOhneFreigabe = given().auth().oauth2(token)
                    .get("/api/v1/steuerjahre/" + (jahr + 1) + "/export/" + format);
            exportOhneFreigabe.then().statusCode(403);
            keineSteuerdaten(exportOhneFreigabe);
        }
    }

    @Dann("erhält der Treuhänder ohne gültige Jahresfreigabe weder Übersicht noch Export")
    public void treuhaenderOhneFreigabe() {
        String token = Testanmeldung.token("treuhaender-urinet");
        Response uebersicht = given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr);
        assertThat(uebersicht.statusCode()).isEqualTo(403);
        keineSteuerdaten(uebersicht);
        for (String format : List.of("csv", "xlsx")) {
            Response export = given().auth().oauth2(token)
                    .get("/api/v1/steuerjahre/" + jahr + "/export/" + format);
            assertThat(export.statusCode()).isEqualTo(403);
            keineSteuerdaten(export);
        }
    }

    private void keineSteuerdaten(Response antwort) {
        assertThat(antwort.asString()).doesNotContain(dokument.toString(), "Partner A", "Partner B", "Partner V",
                "12.34", "3.66", "16.00", "FIRMA_B", "9.99", "999.00");
    }

    @Wenn("Mitarbeiter und Treuhänder ohne Jahresfreigabe Steuerzugriffe versuchen")
    public void verweigerteSteuerzugriffe() {
        for (String benutzer : List.of("mitarbeiter-urinet", "treuhaender-urinet")) {
            for (String aktion : List.of("A32", "A33", "A37")) {
                verweigerungenVorher.put(benutzer + aktion, anzahlVerweigerungen(benutzer, aktion));
            }
            String token = Testanmeldung.token(benutzer);
            given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr).then().statusCode(403);
            for (String format : List.of("csv", "xlsx")) {
                given().auth().oauth2(token).get("/api/v1/steuerjahre/" + jahr + "/export/" + format)
                        .then().statusCode(403);
            }
            given().auth().oauth2(token).contentType(ContentType.JSON)
                    .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-urinet")))
                    .post("/api/v1/steuer/jahresfreigaben").then().statusCode(403);
        }
    }

    @Dann("werden die Verweigerungen mit der jeweiligen Aktion protokolliert")
    public void verweigerungenProtokolliert() {
        for (String benutzer : List.of("mitarbeiter-urinet", "treuhaender-urinet")) {
            for (String aktion : List.of("A32", "A33", "A37")) {
                long neu = anzahlVerweigerungen(benutzer, aktion) - verweigerungenVorher.get(benutzer + aktion);
                assertThat(neu).as(benutzer + " " + aktion).isEqualTo(aktion.equals("A33") ? 2 : 1);
            }
        }
    }

    private long anzahlVerweigerungen(String benutzer, String aktion) {
        return im(() -> ((Number) em.get().createNativeQuery("""
                select count(*) from zugriff_protokoll
                where benutzer = :benutzer and aktion = 'VERWEIGERT' and details ->> 'grund' = :aktion
                """).setParameter("benutzer", Testanmeldung.sub(benutzer))
                .setParameter("aktion", aktion).getSingleResult()).longValue());
    }

    @Angenommen("ein Inhaber hat das Steuerjahr freigegeben")
    public void steuerjahrFreigeben() {
        dokumentAnlegen();
        markieren();
        jahresfreigabeErteilen();
    }

    private void jahresfreigabeErteilen() {
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).contentType(ContentType.JSON)
                .body(Map.of("jahr", jahr, "treuhaenderId", Testanmeldung.sub("treuhaender-urinet")))
                .post("/api/v1/steuer/jahresfreigaben").then().statusCode(204);
        jahresfreigabeAktiv = true;
    }

    @Wenn("der Treuhänder die Steuerübersicht und den Export dieses Jahres abruft")
    public void treuhaenderRuftSteuerdatenAb() {
        String token = Testanmeldung.token("treuhaender-urinet");
        treuhaenderUebersicht = given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + jahr);
        treuhaenderCsv = given().auth().oauth2(token).get("/api/v1/steuerjahre/" + jahr + "/export/csv");
        treuhaenderXlsx = given().auth().oauth2(token).get("/api/v1/steuerjahre/" + jahr + "/export/xlsx");
    }

    @Dann("darf der Treuhänder lesen, aber keine Steuermarkierung ändern oder bestätigen")
    public void treuhaenderDarfNurLesen() throws IOException {
        String token = Testanmeldung.token("treuhaender-urinet");
        treuhaenderUebersicht.then().statusCode(200).body("zeilen.size()", equalTo(2))
                .body("zeilen[0].dokumentId", equalTo(dokument.toString()))
                .body("zeilen[0].jahresSumme", equalTo("16.00"));
        assertThat(treuhaenderCsv.then().statusCode(200).extract().asString())
                .contains(erwarteterPartner, dokument.toString(), "12.34", "3.66")
                .doesNotContain("100.00", "200.00");
        assertThat(xlsxInhalt(treuhaenderXlsx.then().statusCode(200).extract().asByteArray()))
                .contains(erwarteterPartner, dokument.toString(), "12.34", "3.66")
                .doesNotContain("100.00", "200.00");
        given().auth().oauth2(token).get("/api/v1/steuer/uebersicht/" + (jahr - 1)).then().statusCode(403);
        UUID markierung = im(() -> markierungen.fuerDokument(dokument).stream()
                .filter(m -> m.status() == SteuerMarkierungStatus.BESTAETIGT).findFirst().orElseThrow().id());
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung;
        given().auth().oauth2(token).header("If-Match", "\"2\"").contentType(ContentType.JSON)
                .body(Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A", "betrag", "10.00",
                        "waehrung", "CHF", "betragQuelle", "MANUELL", "teilbetrag", true,
                        "begruendung", "Synthetische Korrektur"))
                .patch(basis).then().statusCode(403);
        given().auth().oauth2(token).header("If-Match", "\"2\"")
                .post(basis + "/bestaetigen").then().statusCode(403);
    }

    @Dann("darf der Inhaber Markierungen anlegen, lesen, bestätigen, ändern und ablehnen")
    public void inhaberDarfAlleSteueraktionen() {
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen";
        String token = Testanmeldung.token("inhaber-urinet");
        Map<String, Object> angaben = Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A",
                "betrag", "9.50", "waehrung", "CHF", "betragQuelle", "MANUELL",
                "teilbetrag", true, "begruendung", "Synthetische Steuerprüfung");
        Response angelegt = given().auth().oauth2(token).contentType(ContentType.JSON).body(angaben)
                .post(basis).then().statusCode(201).extract().response();
        String neueMarkierungId = angelegt.path("id");
        String etag = angelegt.getHeader("ETag");
        assertThat(neueMarkierungId).isNotBlank();
        given().auth().oauth2(token).get(basis).then().statusCode(200);
        given().auth().oauth2(token).get(basis + "/" + neueMarkierungId)
                .then().statusCode(200).body("status", equalTo("VORGESCHLAGEN"));

        Response bestaetigt = given().auth().oauth2(token).header("If-Match", etag)
                .post(basis + "/" + neueMarkierungId + "/bestaetigen")
                .then().statusCode(200).extract().response();
        assertThat(bestaetigt.getHeader("ETag")).isNotBlank();
        Response geaendert = given().auth().oauth2(token).header("If-Match", bestaetigt.getHeader("ETag"))
                .contentType(ContentType.JSON)
                .body(Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A",
                        "betrag", "10.00", "waehrung", "CHF", "betragQuelle", "MANUELL",
                        "teilbetrag", true, "begruendung", "Synthetische Korrektur"))
                .patch(basis + "/" + neueMarkierungId)
                .then().statusCode(200).body("status", equalTo("VORGESCHLAGEN"))
                .extract().response();
        assertThat(geaendert.getHeader("ETag")).isNotBlank();
        Response abgelehnt = given().auth().oauth2(token).header("If-Match", geaendert.getHeader("ETag"))
                .post(basis + "/" + neueMarkierungId + "/ablehnen")
                .then().statusCode(200).extract().response();
        assertThat(abgelehnt.getHeader("ETag")).isNotBlank();
        given().auth().oauth2(token).get(basis + "/" + neueMarkierungId + "/historie")
                .then().statusCode(200).body("size()", equalTo(4))
                .body("[0].status", equalTo("VORGESCHLAGEN"))
                .body("[1].status", equalTo("BESTAETIGT"))
                .body("[2].status", equalTo("VORGESCHLAGEN"))
                .body("[3].status", equalTo("ABGELEHNT"));

        UUID markierungId = UUID.fromString(neueMarkierungId);
        var historie = im(() -> markierungen.historie(markierungId));
        Map<String, Object> mehrfach = Map.of("markierungen", List.of(
                Map.of("markierungId", markierungId, "etag", abgelehnt.getHeader("ETag"))),
                "steuerjahr", jahr, "begruendung", "Synthetische Korrektur");
        Map<String, Object> auswahl = Map.of("markierungen", List.of(Map.of(
                "dokumentId", dokument, "markierungId", markierungId, "etag", abgelehnt.getHeader("ETag"))),
                "steuerjahr", jahr, "begruendung", "Synthetische Korrektur");
        for (String benutzer : List.of("mitarbeiter-urinet", "treuhaender-urinet",
                "geschaeftsstelle-vhf-gsk", "ohne-rolle-urinet")) {
            String ohneRecht = Testanmeldung.token(benutzer);
            given().auth().oauth2(ohneRecht).get(basis).then().statusCode(403);
            given().auth().oauth2(ohneRecht).get(basis + "/" + markierungId + "/historie").then().statusCode(403);
            given().auth().oauth2(ohneRecht).contentType(ContentType.JSON).body(angaben)
                    .post(basis).then().statusCode(403);
            given().auth().oauth2(ohneRecht).contentType(ContentType.JSON).body(mehrfach)
                    .patch(basis + "/mehrfach").then().statusCode(403);
            given().auth().oauth2(ohneRecht).header("If-Match", abgelehnt.getHeader("ETag"))
                    .contentType(ContentType.JSON).body(angaben)
                    .patch(basis + "/" + markierungId).then().statusCode(403);
            for (String aktion : List.of("bestaetigen", "ablehnen")) {
                given().auth().oauth2(ohneRecht).header("If-Match", abgelehnt.getHeader("ETag"))
                        .post(basis + "/" + markierungId + "/" + aktion).then().statusCode(403);
            }

            given().auth().oauth2(ohneRecht).contentType(ContentType.JSON).body(auswahl)
                    .patch("/api/v1/steuer/uebersicht/" + jahr + "/mehrfach").then().statusCode(403);
        }
        assertThat(im(() -> markierungen.historie(markierungId))).isEqualTo(historie);
    }

    @Und("nur der Inhaber kann die Verfügbarkeit der Steuerfunktion abfragen")
    public void steuerfunktionVerfuegbarkeit() {
        String pfad = "/api/v1/steuer/uebersicht/verfuegbar";
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).get(pfad)
                .then().statusCode(200).body("aktiv", equalTo(true));
        given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet")).get(pfad)
                .then().statusCode(403);
    }

    @Angenommen("ein unbestätigtes Dokument mit einem Steuervorschlag liegt vor")
    public void unbestaetigtesDokumentAnlegen() throws SQLException {
        unbestaetigtesDokument = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(MANDANT.wert(), null, "NORMAL", false,
                        Testanmeldung.sub("inhaber-urinet"), null, "ARCHIVIERT"));
        nichtArchiviertesDokument = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(MANDANT.wert(), null, "NORMAL", false,
                        Testanmeldung.sub("inhaber-urinet"), null, "NEU"));
        im(() -> {
            markierungen.anlegen(SteuerMarkierung.neu(UUID.randomUUID(), unbestaetigtesDokument, jahr,
                    new SteuerKategorie("FIRMA_A", "Firma A", SteuerBereich.FIRMA, "v1"),
                    new BigDecimal("987.65"), "CHF", SteuerBetragQuelle.DOKUMENT, false, null,
                    "test", ZEIT));
            return null;
        });
    }

    @Wenn("der Inhaber und ein Mitarbeiter das Dokument lesen und den Tabellenexport abrufen")
    public void unbestaetigtLesenUndExportieren() {
        dokumentInhaber = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + unbestaetigtesDokument);
        dokumentMitarbeiter = given().auth().oauth2(Testanmeldung.token("mitarbeiter-urinet"))
                .get("/api/v1/dokumente/" + unbestaetigtesDokument);
        unbestaetigtAnlegen = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType(ContentType.JSON)
                .body(Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A",
                        "betrag", "1.00", "waehrung", "CHF", "betragQuelle", "DOKUMENT",
                        "teilbetrag", false))
                .post("/api/v1/dokumente/" + nichtArchiviertesDokument + "/steuer-markierungen");
        unbestaetigterExport = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv");
    }

    @Dann("bleibt das Dokument für den Mitarbeiter unsichtbar und für den Inhaber PERSONAL")
    public void personalSchutzBleibt() {
        dokumentInhaber.then().statusCode(200).body("vertraulichkeit", equalTo("PERSONAL"));
        dokumentMitarbeiter.then().statusCode(404);
        unbestaetigtAnlegen.then().statusCode(409);
    }

    @Und("der Export enthält keine unbestätigte Markierung")
    public void unbestaetigteMarkierungWirdNichtExportiert() {
        String csv = unbestaetigterExport.then().statusCode(200).extract().asString();
        assertThat(csv).doesNotContain(unbestaetigtesDokument.toString(), "987.65");
    }

    @Und("ein anderer Mandant sieht und ändert weder die Übersicht noch die Markierungen")
    public void mandantenIsolation() throws SQLException {
        String fremder = Testanmeldung.token("inhaber-vhf-gsk");
        String privat = Testanmeldung.token("inhaber-steuer-privat");
        UUID markierung = ergebnis.getFirst().markierungId();
        given().auth().oauth2(fremder).get("/api/v1/steuer/uebersicht/" + jahr)
                .then().statusCode(200).body("zeilen.size()", equalTo(2))
                .body("zeilen[0].partner", equalTo("Partner V"));
        given().auth().oauth2(privat).get("/api/v1/steuer/uebersicht/" + jahr)
                .then().statusCode(200).body("zeilen.size()", equalTo(2))
                .body("zeilen[0].partner", equalTo("Partner P"));
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung)
                .then().statusCode(200);
        UUID fremdeMarkierung = im(VERBAND,
                () -> markierungen.fuerDokument(dokument).stream()
                        .filter(m -> m.status() == SteuerMarkierungStatus.BESTAETIGT).findFirst().orElseThrow().id());
        UUID privateMarkierung = im(PRIVAT,
                () -> markierungen.fuerDokument(dokument).stream()
                        .filter(m -> m.status() == SteuerMarkierungStatus.BESTAETIGT).findFirst().orElseThrow().id());
        Response fremdeMarkierungFremder = given().auth().oauth2(fremder)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung);
        Response unbekannteMarkierungFremder = given().auth().oauth2(fremder)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + UUID.randomUUID());
        assertWieUnbekannt(fremdeMarkierungFremder, unbekannteMarkierungFremder, markierung);
        Response fremdeMarkierungPrivat = given().auth().oauth2(privat)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + markierung);
        Response unbekannteMarkierungPrivat = given().auth().oauth2(privat)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + UUID.randomUUID());
        assertWieUnbekannt(fremdeMarkierungPrivat, unbekannteMarkierungPrivat, markierung);
        Response unbekannteMarkierungId = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + UUID.randomUUID());
        assertWieUnbekannt(given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + fremdeMarkierung),
                unbekannteMarkierungId, fremdeMarkierung);
        Response unbekanntePrivateMarkierungId = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + UUID.randomUUID());
        assertWieUnbekannt(given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + privateMarkierung),
                unbekanntePrivateMarkierungId, privateMarkierung);
        given().auth().oauth2(fremder)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + fremdeMarkierung)
                .then().statusCode(200);
        given().auth().oauth2(privat)
                .get("/api/v1/dokumente/" + dokument + "/steuer-markierungen/" + privateMarkierung)
                .then().statusCode(200);
        Map<String, Object> angaben = Map.of("steuerjahr", jahr, "kategorieCode", "FIRMA_A",
                "betrag", "12.34", "waehrung", "CHF", "betragQuelle", "MANUELL",
                "teilbetrag", true, "begruendung", "Synthetisch");
        Map<String, Object> mehrfach = Map.of("markierungen", List.of(
                Map.of("markierungId", markierung, "etag", "\"2\"")), "steuerjahr", jahr,
                "begruendung", "Korrektur");
        String basis = "/api/v1/dokumente/" + dokument + "/steuer-markierungen";
        String einzel = basis + "/" + markierung;
        nurImMandanten = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(MANDANT.wert(), null, "NORMAL", true, "test", null, "ARCHIVIERT"));
        String nurHier = "/api/v1/dokumente/" + nurImMandanten + "/steuer-markierungen";
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).get(nurHier).then().statusCode(200);
        UUID unbekanntesDokument = UUID.randomUUID();
        String unbekannterPfad = "/api/v1/dokumente/" + unbekanntesDokument + "/steuer-markierungen";
        assertWieUnbekannt(given().auth().oauth2(fremder).get(nurHier),
                given().auth().oauth2(fremder).get(unbekannterPfad), nurImMandanten);
        assertWieUnbekannt(given().auth().oauth2(fremder).contentType(ContentType.JSON).body(angaben)
                        .post(nurHier),
                given().auth().oauth2(fremder).contentType(ContentType.JSON).body(angaben).post(unbekannterPfad),
                nurImMandanten);
        List<String> fremdeDokumentMarkierungen = given().auth().oauth2(fremder).get(basis)
                .then().statusCode(200).extract().jsonPath().getList("id");
        List<String> privateDokumentMarkierungen = given().auth().oauth2(privat).get(basis)
                .then().statusCode(200).extract().jsonPath().getList("id");
        assertThat(fremdeDokumentMarkierungen).contains(fremdeMarkierung.toString())
                .doesNotContain(markierung.toString());
        assertThat(privateDokumentMarkierungen).contains(privateMarkierung.toString())
                .doesNotContain(markierung.toString());
        assertWieUnbekannt(given().auth().oauth2(fremder).get(einzel),
                given().auth().oauth2(fremder).get(basis + "/" + UUID.randomUUID()), markierung);
        assertWieUnbekannt(given().auth().oauth2(fremder).get(einzel + "/historie"),
                given().auth().oauth2(fremder).get(basis + "/" + UUID.randomUUID() + "/historie"), markierung);
        assertWieUnbekannt(given().auth().oauth2(fremder).header("If-Match", "\"2\"").contentType(ContentType.JSON)
                        .body(angaben).patch(einzel),
                given().auth().oauth2(fremder).header("If-Match", "\"2\"").contentType(ContentType.JSON)
                        .body(angaben).patch(basis + "/" + UUID.randomUUID()), markierung);
        assertWieUnbekannt(given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                        .post(einzel + "/bestaetigen"),
                given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                        .post(basis + "/" + UUID.randomUUID() + "/bestaetigen"), markierung);
        assertWieUnbekannt(given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                        .post(einzel + "/ablehnen"),
                given().auth().oauth2(fremder).header("If-Match", "\"2\"")
                        .post(basis + "/" + UUID.randomUUID() + "/ablehnen"), markierung);
        given().auth().oauth2(fremder).contentType(ContentType.JSON).body(mehrfach)
                .patch(basis + "/mehrfach").then().statusCode(404);
        Map<String, Object> auswahl = Map.of("markierungen", List.of(Map.of(
                "dokumentId", dokument, "markierungId", markierung, "etag", "\"2\"")), "steuerjahr", jahr,
                "begruendung", "Fremder Mandant");
        String mehrfachPfad = "/api/v1/steuer/uebersicht/" + jahr + "/mehrfach";
        Map<String, Object> unbekannteAuswahl = Map.of("markierungen", List.of(Map.of(
                "dokumentId", UUID.randomUUID(), "markierungId", UUID.randomUUID(), "etag", "\"2\"")),
                "steuerjahr", jahr, "begruendung", "Fremder Mandant");
        assertWieUnbekannt(given().auth().oauth2(fremder).contentType(ContentType.JSON).body(auswahl)
                        .patch(mehrfachPfad),
                given().auth().oauth2(fremder).contentType(ContentType.JSON).body(unbekannteAuswahl)
                        .patch(mehrfachPfad), dokument, markierung);
        assertThat(im(() -> markierungen.historie(markierung))).hasSize(2);

        String exportA = export("inhaber-urinet");
        String exportB = export("inhaber-vhf-gsk");
        String exportPrivat = export("inhaber-steuer-privat");
        assertThat(exportA).contains("Partner B", "12.34", "3.66")
                .doesNotContain("Partner V", "Partner P", "100.00", "200.00", "21.11", "31.11");
        assertThat(exportB).contains("Partner V", "21.11", "22.22")
                .doesNotContain("Partner B", "Partner P", "12.34", "31.11");
        assertThat(exportPrivat).contains("Partner P", "31.11", "32.22")
                .doesNotContain("Partner B", "Partner V", "12.34", "21.11");
        String xlsxA = exportXlsx("inhaber-urinet");
        String xlsxB = exportXlsx("inhaber-vhf-gsk");
        String xlsxPrivat = exportXlsx("inhaber-steuer-privat");
        assertThat(xlsxA).contains("Partner B", "12.34", "3.66")
                .doesNotContain("Partner V", "Partner P", "21.11", "31.11");
        assertThat(xlsxB).contains("Partner V", "21.11", "22.22")
                .doesNotContain("Partner B", "Partner P", "12.34", "31.11");
        assertThat(xlsxPrivat).contains("Partner P", "31.11", "32.22")
                .doesNotContain("Partner B", "Partner V", "12.34", "21.11");
        assertThat(im(VERBAND, () -> markierungen.historie(fremdeMarkierung))).hasSize(2);
        assertThat(im(PRIVAT, () -> markierungen.historie(privateMarkierung))).hasSize(2);
    }

    private static void assertWieUnbekannt(Response fremd, Response unbekannt, UUID... fremdeIds) {
        assertThat(fremd.statusCode()).isIn(403, 404);
        assertThat(fremd.statusCode()).isEqualTo(unbekannt.statusCode());
        assertThat(apiFehler(fremd)).isEqualTo(apiFehler(unbekannt));
        for (UUID id : fremdeIds) {
            assertThat(fremd.asString()).doesNotContain(id.toString());
        }
    }

    private static ApiFehler apiFehler(Response antwort) {
        return new ApiFehler(antwort.jsonPath().getString("type"), antwort.jsonPath().getString("title"),
                antwort.jsonPath().getString("detail"), antwort.jsonPath().getString("fehlercode"));
    }

    @Und("eine Mehrfachänderung protokolliert jede Markierung einzeln")
    public void mehrfachaenderungProtokollieren() {
        String token = Testanmeldung.token("inhaber-urinet");
        var auswahl = ergebnis.stream().map(zeile -> Map.of(
                "dokumentId", dokument, "markierungId", zeile.markierungId(), "etag", "\"2\"")).toList();
        String pfad = "/api/v1/steuer/uebersicht/" + jahr + "/mehrfach";
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("markierungen", auswahl, "steuerjahr", jahr))
                .patch(pfad).then().statusCode(422);
        for (Zeile zeile : ergebnis) {
            assertThat(im(() -> markierungen.historie(zeile.markierungId()))).hasSize(2);
        }
        given().auth().oauth2(token).contentType(ContentType.JSON)
                .body(Map.of("markierungen", auswahl, "steuerjahr", jahr, "begruendung", "Korrektur"))
                .patch(pfad).then().statusCode(204);
        for (Zeile zeile : ergebnis) {
            assertThat(im(() -> markierungen.historie(zeile.markierungId()))).hasSize(3);
            Number protokolle = im(() -> (Number) em.get().createNativeQuery("""
                    select count(*) from zugriff_protokoll
                    where dokument_id = :dokument and aktion = 'STEUER_MARKIERUNG_AENDERN'
                      and details ->> 'steuerMarkierungId' = :markierung
                    """).setParameter("dokument", dokument)
                    .setParameter("markierung", zeile.markierungId().toString()).getSingleResult());
            assertThat(protokolle.intValue()).isEqualTo(1);
        }
    }

    private <T> T im(Supplier<T> arbeit) {
        return im(MANDANT, arbeit);
    }

    private <T> T im(MandantCode mandant, Supplier<T> arbeit) {
        try {
            return worker.submit(() -> kontext.mit(mandant,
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

    private String export(String benutzer) {
        return given().auth().oauth2(Testanmeldung.token(benutzer))
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv")
                .then().statusCode(200).extract().asString();
    }

    private String exportXlsx(String benutzer) {
        byte[] inhalt = given().auth().oauth2(Testanmeldung.token(benutzer))
                .get("/api/v1/steuerjahre/" + jahr + "/export/xlsx")
                .then().statusCode(200).extract().asByteArray();
        return xlsxInhalt(inhalt);
    }

    private String xlsxInhalt(byte[] inhalt) {
        Path datei = null;
        try {
            datei = Files.createTempFile("steuerexport-test-", ".xlsx");
            Files.write(datei, inhalt);
            try (ZipFile zip = new ZipFile(datei.toFile());
                 var blatt = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml"))) {
                return new String(blatt.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Synthetischer XLSX-Export ist ungültig", e);
        } finally {
            if (datei != null) {
                try {
                    Files.delete(datei);
                } catch (IOException e) {
                    throw new IllegalStateException("Synthetische XLSX-Testdatei konnte nicht entfernt werden", e);
                }
            }
        }
    }

    private record MandantenBeleg(MandantCode mandant, String partner, String kategorieCode,
                                  String kategorieName, SteuerBereich bereich) { }
}
