package ch.urinet.archiv.dokumentart;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.application.KonfigurationVerwaltung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.ProblemDetails;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Schritte zu Req 9.1, 9.4, 9.5 und 2.17 über {@code /api/v1/dokumentarten}. Szenarien legen nur Arten mit dem Präfix
 * {@value #PRAEFIX} an; sie werden nach jedem Szenario in allen Mandanten gelöscht, die Seed-Arten bleiben unberührt.
 */
public class DokumentartVerwaltungSchritte {

    private static final String PFAD = "/api/v1/dokumentarten";
    private static final String PRAEFIX = "PROBE_DA_";
    private static final List<String> MANDANTEN = List.of("urinet", "vhf-gsk");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    KonfigurationVerwaltung konfiguration;

    @Inject
    MandantKontext kontext;

    private Response antwort;
    private boolean benutzt;
    private final List<UUID> dokumente = new ArrayList<>();

    @After
    public void aufraeumen() {
        assertAll("Dokumentarten zurücksetzen",
                () -> Testdokumente.loeschen(datenbank.get(), "urinet", dokumente),
                () -> {
                    if (benutzt) {
                        assertAll("Mandanten zurücksetzen", MANDANTEN.stream().<Executable>map(mandant -> () ->
                                mandantAufraeumen(mandant)));
                    }
                });
        dokumente.clear();
        benutzt = false;
    }

    private void mandantAufraeumen(String mandant) {
        String schema = new MandantCode(mandant).schema();
        assertAll("Mandant zurücksetzen",
                // Dokumente anderer Schritte mit einer Probe-Art zuerst (dokument_art_fk), egal in welcher Reihenfolge
                // die @After-Hooks laufen
                () -> Testdokumente.loeschenMitArt(datenbank.get(), mandant, PRAEFIX),
                () -> assertAll("Referenzen entfernen",
                        List.of("dateinamen_regel", "belegnummer_alias").stream().<Executable>map(tabelle -> () ->
                                mitPraefixAusfuehren("delete from " + schema + "." + tabelle + " where art like ?"))),
                () -> mitPraefixAusfuehren("delete from " + schema + ".dokumentart where code like ?"),
                () -> mitPraefixAusfuehren("update " + schema
                        + ".dokumentart set aktiv = true where not aktiv and code not like ?"),
                () -> {
                    try (Connection verbindung = datenbank.get().getConnection();
                         PreparedStatement version = verbindung.prepareStatement("""
                        with letzte as (
                            select version, inhalt from %s.konfiguration_version order by version desc limit 1
                        ), arten as (
                            select coalesce(jsonb_agg(a.wert || jsonb_build_object('aktiv', d.aktiv)
                                order by a.ordnung), '[]'::jsonb) as wert
                            from letzte, jsonb_array_elements(letzte.inhalt -> 'arten')
                                with ordinality as a(wert, ordnung)
                            join %s.dokumentart d on d.code = a.wert ->> 'code'
                        ), abbild as (
                            select letzte.version + 1 as version,
                                letzte.inhalt || jsonb_build_object('version', letzte.version + 1, 'arten', arten.wert) as inhalt
                            from letzte, arten where letzte.inhalt -> 'arten' is distinct from arten.wert
                        )
                        insert into %s.konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                        select version, 'test:dokumentart', 'Testarten aufräumen', 'APP', inhalt,
                            encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex') from abbild
                        """.formatted(schema, schema, schema))) {
                        version.executeUpdate();
                    }
                });
    }

    private void mitPraefixAusfuehren(String sql) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setString(1, PRAEFIX + "%");
            befehl.executeUpdate();
        }
    }

    @Wenn("die Dokumentart-Testdaten aufgeräumt werden")
    public void testdatenAufraeumen() throws SQLException {
        aufraeumen();
    }

    @Dann("ist die Art «{word}» in der aktuellen Konfiguration von «{word}» {word}")
    public void konfigurationAktiv(String code, String mandant, String zustand) {
        boolean aktiv = switch (zustand) {
            case "aktiv" -> true;
            case "inaktiv" -> false;
            default -> throw new IllegalArgumentException("Unbekannter Zustand: " + zustand);
        };
        var arten = CompletableFuture.supplyAsync(
                () -> kontext.mit(new MandantCode(mandant), () -> konfiguration.aktuell().arten())).join();
        assertThat(arten).anySatisfy(art -> {
            assertThat(art.code()).isEqualTo(code);
            assertThat(art.aktiv()).isEqualTo(aktiv);
        });
    }

    @Angenommen("für die Dokumentart «{word}» besteht ein synthetischer {word}")
    public void verweisAnlegen(String code, String typ) throws SQLException {
        benutzt = true;
        String sql = switch (typ) {
            case "Alias" -> "insert into m_urinet.belegnummer_alias (art, alias, belegnummer, erstellt_von, zeit) "
                    + "values (?, 'PROBE_ALIAS', 'PROBE_NUMMER', 'test', now())";
            case "Dateinamenregel" -> "insert into m_urinet.dateinamen_regel (nr, muster, art, felder) "
                    + "values (987654, '^probe$', ?, '{}'::jsonb)";
            default -> throw new IllegalArgumentException("Unbekannter Verweis: " + typ);
        };
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            einfuegen.setString(1, code);
            einfuegen.executeUpdate();
        }
    }

    @Wenn("«{word}» eine Dokumentart anlegt:")
    public void anlegen(String benutzer, String body) {
        benutzt = true;
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", etag(benutzer))
                .contentType(ContentType.JSON).body(body)
                .when().post(PFAD);
    }

    @Wenn("«{word}» die Dokumentart «{word}» ändert:")
    public void aendern(String benutzer, String code, String body) {
        benutzt = true;
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", etag(benutzer))
                .contentType(ContentType.JSON).body(body)
                .when().patch(PFAD + "/" + code);
    }

    @Wenn("«{word}» die Dokumentart «{word}» löscht")
    public void loeschen(String benutzer, String code) {
        benutzt = true;
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).header("If-Match", etag(benutzer))
                .when().delete(PFAD + "/" + code);
    }

    @Wenn("«{word}» die Dokumentarten auflistet")
    public void auflisten(String benutzer) {
        benutzt = true;
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(PFAD);
    }

    /** Legt im Mandanten {@code urinet} bestätigte Dokumente der Art an (Tabelle {@code dokument}, Aufgabe 2.2). */
    @Angenommen("die Dokumentart «{word}» hat {int} Dokument(e)")
    public void dokumente(String code, int anzahl) throws SQLException {
        benutzt = true;
        for (int i = 0; i < anzahl; i++) {
            dokumente.add(Testdokumente.anlegen(datenbank.get(),
                    new Testdokumente.Angaben("urinet", code, "NORMAL", true, "probe", null, "ARCHIVIERT")));
        }
    }

    /** Legt im Mandanten {@code urinet} ein verworfenes Dokument der Art an (Req 9.4: «auch verworfene»). */
    @Angenommen("die Dokumentart «{word}» hat nur 1 verworfenes Dokument")
    public void verworfenesDokument(String code) throws SQLException {
        benutzt = true;
        dokumente.add(Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben("urinet", code, "NORMAL", false, "probe", null, "VERWORFEN")));
    }

    @Dann("antwortet die Dokumentart-Verwaltung mit Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("antwortet die Dokumentart-Verwaltung mit Status {int} und Fehlercode «{word}»")
    public void fehlercode(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status)).as(antwort.asString()).isEqualTo(fehlercode);
    }

    /** Werte als Text: Listen wie {@code [finanz, vertrag]}, fehlende Werte als {@code null}. */
    @Dann("hat die Dokumentart in der Antwort diese Werte:")
    public void werte(DataTable tabelle) {
        pruefen(antwort.jsonPath().getMap(""), tabelle);
    }

    @Dann("enthält die Liste der Dokumentarten «{word}» mit diesen Werten:")
    public void listeMitWerten(String code, DataTable tabelle) {
        pruefen(art(code), tabelle);
    }

    @Dann("enthält die Liste der Dokumentarten «{word}» nicht")
    public void listeOhne(String code) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().<String>getList("code")).doesNotContain(code);
    }

    private Map<String, Object> art(String code) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Map<String, Object>> arten = antwort.jsonPath().getList("");
        return arten.stream().filter(a -> code.equals(a.get("code"))).findFirst()
                .orElseThrow(() -> new AssertionError("Art " + code + " fehlt in der Liste"));
    }

    private static void pruefen(Map<String, Object> art, DataTable tabelle) {
        for (Map.Entry<String, String> zeile : tabelle.asMap().entrySet()) {
            Object wert = art;
            for (String teil : zeile.getKey().split("\\.")) {
                wert = wert instanceof Map<?, ?> m ? m.get(teil) : null;
            }
            assertThat(String.valueOf(wert)).as(zeile.getKey()).isEqualTo(zeile.getValue());
        }
    }

    private String etag(String benutzer) {
        Response stand = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get(PFAD);
        assertThat(stand.statusCode()).as(stand.asString()).isEqualTo(200);
        return stand.getHeader("ETag");
    }
}
