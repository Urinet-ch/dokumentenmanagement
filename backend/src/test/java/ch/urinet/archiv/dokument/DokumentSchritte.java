package ch.urinet.archiv.dokument;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Schritte zu Aufgabe 2.2 (Req 1.4, 2.3, 2.8–2.10, 2.21, 2.24, 9.5, 10.1, 10.3). Dokumente entstehen per JDBC
 * ({@link Testdokumente}) und werden nach jedem Szenario samt Dateien, Belegnummern und Fassungen gelöscht.
 */
public class DokumentSchritte {

    private record Ort(String mandant, UUID id) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, Ort> dokumente = new LinkedHashMap<>();
    private final Map<String, Boolean> privatmandanten = new LinkedHashMap<>();
    private Response antwort;
    private SQLException datenbankFehler;

    @After
    public void aufraeumen() throws SQLException {
        Map<String, List<UUID>> jeMandant = new HashMap<>();
        dokumente.values().forEach(o -> jeMandant.computeIfAbsent(o.mandant(), m -> new ArrayList<>()).add(o.id()));
        for (Map.Entry<String, List<UUID>> eintrag : jeMandant.entrySet()) {
            Testdokumente.loeschen(datenbank.get(), eintrag.getKey(), eintrag.getValue());
        }
        dokumente.clear();
        for (Map.Entry<String, Boolean> eintrag : privatmandanten.entrySet()) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement befehl = verbindung.prepareStatement(
                         "update public.mandant set privatmandant = ? where code = ?")) {
                befehl.setBoolean(1, eintrag.getValue());
                befehl.setString(2, eintrag.getKey());
                befehl.executeUpdate();
            }
        }
        privatmandanten.clear();
    }

    @Angenommen("der Mandant «{word}» ist als Privatmandant markiert")
    public void privatmandant(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select privatmandant from public.mandant where code = ?");
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update public.mandant set privatmandant = true where code = ?")) {
            abfrage.setString(1, mandant);
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).as("Mandant " + mandant).isTrue();
                privatmandanten.putIfAbsent(mandant, zeile.getBoolean(1));
            }
            aendern.setString(1, mandant);
            assertThat(aendern.executeUpdate()).isEqualTo(1);
        }
    }

    @Angenommen("das Dokument «{word}» hat das bestätigte Belegdatum «{word}»")
    public void belegdatum(String name, String datum) throws SQLException {
        Ort ort = dokumente.get(name);
        assertThat(ort).as("Dokument " + name).isNotNull();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "update " + new MandantCode(ort.mandant()).schema() + ".dokument set datum = ? where id = ?")) {
            befehl.setObject(1, LocalDate.parse(datum));
            befehl.setObject(2, ort.id());
            assertThat(befehl.executeUpdate()).isEqualTo(1);
        }
    }

    @Angenommen("im Mandanten «{word}» liegen diese Dokumente:")
    public void dokumenteAnlegen(String mandant, DataTable tabelle) throws SQLException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            String person = zeile.get("person");
            UUID id = Testdokumente.anlegen(datenbank.get(), new Testdokumente.Angaben(mandant, zeile.get("art"),
                    zeile.get("vertraulichkeit"), "ja".equals(zeile.get("bestaetigt")),
                    Testanmeldung.sub(zeile.get("erfasser")), person == null ? null : Testanmeldung.sub(person),
                    zeile.get("status")));
            dokumente.put(zeile.get("name"), new Ort(mandant, id));
            if (zeile.get("dateiname") != null) {
                dateinameSetzen(mandant, id, UploadSchritte.name(zeile.get("dateiname")));
            }
        }
    }

    @Wenn("«{word}» das Dokument «{word}» liest")
    public void lesen(String benutzer, String name) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/dokumente/" + id(name));
    }

    @Dann("sehen die Benutzer die Dokumente so:")
    public void sichtbarkeit(DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            lesen(zeile.get("benutzer"), zeile.get("dokument"));
            String fall = zeile.get("benutzer") + " → " + zeile.get("dokument") + " (" + zeile.get("grund") + ")";
            int status = Integer.parseInt(zeile.get("status"));
            if (status == 200) {
                assertThat(antwort.statusCode()).as(fall).isEqualTo(200);
                assertThat(antwort.<String>path("id")).as(fall).isEqualTo(id(zeile.get("dokument")).toString());
            } else {
                assertThat(ProblemDetails.pruefen(antwort, status)).as(fall).isEqualTo("NICHT_GEFUNDEN");
            }
        }
    }

    /** Req 3.11: Spalte {@code dateiname} ({@code null} heisst fehlend oder JSON-null) bzw. 404 nach der Sichtregel. */
    @Dann("sehen die Benutzer den Dateinamen so:")
    public void dateinamenSichtbarkeit(DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            lesen(zeile.get("benutzer"), zeile.get("dokument"));
            String fall = zeile.get("benutzer") + " → " + zeile.get("dokument");
            int status = Integer.parseInt(zeile.get("status"));
            if (status == 200) {
                assertThat(antwort.statusCode()).as(fall).isEqualTo(200);
                assertThat(antwort.<String>path("dateiname")).as(fall).isEqualTo(zeile.get("dateiname"));
            } else {
                assertThat(ProblemDetails.pruefen(antwort, status)).as(fall).isEqualTo("NICHT_GEFUNDEN");
                assertThat(antwort.asString()).as(fall).doesNotContain(".pdf");
            }
        }
    }

    @Dann("nennt der Eingangskorb beim Dokument «{word}» keinen Dateinamen")
    public void eingangskorbOhneDateiname(String name) {
        eingangskorbDateiname(name, null);
    }

    @Dann("nennt der Eingangskorb beim Dokument «{word}» den Dateinamen {string}")
    public void eingangskorbDateiname(String name, String dateiname) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Map<String, Object>> eintraege = antwort.jsonPath().getList("eintraege");
        Map<String, Object> eintrag = eintraege.stream().filter(e -> id(name).toString().equals(e.get("id")))
                .findFirst().orElseThrow(() -> new AssertionError("Dokument " + name + " fehlt im Eingangskorb"));
        assertThat(eintrag.get("dateiname")).isEqualTo(dateiname);
    }

    @Wenn("«{word}» den Eingangskorb abruft")
    public void eingangskorb(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).when().get("/api/v1/eingangskorb");
    }

    @Wenn("«{word}» den Eingangskorb mit Seite {int} und Grösse {int} abruft")
    public void eingangskorbSeite(String benutzer, int seite, int groesse) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).queryParam("seite", seite)
                .queryParam("groesse", groesse).when().get("/api/v1/eingangskorb");
    }

    @Dann("liefert der Eingangskorb die Gesamtzahl {int} und diese Dokumente:")
    public void eingangskorbInhalt(int gesamt, List<String> namen) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(gesamt);
        assertThat(antwort.jsonPath().<String>getList("eintraege.id"))
                .containsExactlyInAnyOrderElementsOf(namen.stream().map(n -> id(n).toString()).toList());
    }

    @Dann("liefert der Eingangskorb die Gesamtzahl {int} und {int} Dokument(e)")
    public void eingangskorbAnzahl(int gesamt, int anzahl) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(gesamt);
        assertThat(antwort.jsonPath().<String>getList("eintraege")).hasSize(anzahl);
    }

    @Dann("antwortet der Dokument-Endpunkt mit Status {int}")
    public void status(int status) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("antwortet der Dokument-Endpunkt mit Status {int} und Fehlercode «{word}»")
    public void fehlercode(int status, String fehlercode) {
        assertThat(ProblemDetails.pruefen(antwort, status, "felder")).as(antwort.asString()).isEqualTo(fehlercode);
    }

    /** Werte als Text; {@code null} heisst fehlend oder JSON-null. */
    @Dann("hat das Dokument in der Antwort diese Werte:")
    public void werte(Map<String, String> erwartet) {
        Map<String, Object> dokument = antwort.jsonPath().getMap("");
        erwartet.forEach((feld, wert) -> assertThat(String.valueOf(dokument.get(feld))).as(feld)
                .isEqualTo(wert == null ? "null" : wert));
    }

    @Dann("trägt die Antwort das ETag der Version des Dokuments")
    public void etag() {
        assertThat(antwort.header("ETag")).isEqualTo("\"" + antwort.<Integer>path("version") + "\"");
    }

    @Wenn("«{word}» die Zusatzfelder des Dokuments «{word}» auf {string} setzt")
    public void zusatz(String benutzer, String name, String zusatz) throws SQLException {
        zusatzSetzen(benutzer, name, version(name), zusatz, null);
    }

    @Wenn("«{word}» die Zusatzfelder des Dokuments «{word}» mit dem Grund {string} auf {string} setzt")
    public void zusatzMitGrund(String benutzer, String name, String grund, String zusatz) throws SQLException {
        zusatzSetzen(benutzer, name, version(name), zusatz, grund);
    }

    @Wenn("«{word}» die Zusatzfelder des Dokuments «{word}» mit der Version {int} auf {string} setzt")
    public void zusatzMitVersion(String benutzer, String name, int version, String zusatz) {
        zusatzSetzen(benutzer, name, version, zusatz, null);
    }

    @Angenommen("«{word}» hat die Zusatzfelder des Dokuments «{word}» mit einem Grund geändert")
    public void zusatzGeaendert(String benutzer, String name) throws SQLException {
        zusatzMitGrund(benutzer, name, "Korrektur", "{}");
        status(200);
    }

    @Dann("hat das Dokument «{word}» {int} Fassung(en) in dokument_version")
    public void fassungen(String name, int anzahl) throws SQLException {
        assertThat(fassungenLesen(name)).hasSize(anzahl);
    }

    /** {@code geaendert_von} als Testbenutzer, {@code zusatz} aus der gesicherten Fassung, {@code gesetzt} = nicht null. */
    @Dann("hält die letzte Fassung des Dokuments «{word}» fest:")
    public void letzteFassung(String name, Map<String, String> erwartet) throws SQLException {
        List<Map<String, String>> fassungen = fassungenLesen(name);
        assertThat(fassungen).isNotEmpty();
        Map<String, String> letzte = fassungen.getLast();
        erwartet.forEach((feld, wert) -> {
            switch (feld) {
                case "geaendert_von" -> assertThat(letzte.get(feld)).as(feld).isEqualTo(Testanmeldung.sub(wert));
                case "zeit" -> assertThat(letzte.get(feld)).as(feld).isNotNull();
                default -> assertThat(letzte.get(feld)).as(feld).isEqualTo("null".equals(wert) ? null : wert);
            }
        });
    }

    /**
     * Stellt den Wettlauf nach (Review #106): Eine Fassung mit der aktuellen Version entsteht so, wie wenn ein
     * paralleler PATCH sie nach dem Lesen des Dokuments sichert, bevor die Versionsliste gelesen wird.
     */
    @Angenommen("in dokument_version von «{word}» steht schon eine Fassung mit der aktuellen Version")
    public void fassungMitAktuellerVersion(String name) throws SQLException {
        Ort ort = dokumente.get(name);
        ausfuehren("insert into " + schema(ort) + ".dokument_version (dokument_id, version, daten, geaendert_von, "
                + "grund) values (?, ?, '{}'::jsonb, 'probe-parallel', 'Wettlauf')", ort.id(), version(name));
        assertThat((Throwable) datenbankFehler).as("Datenbankfehler").isNull();
    }

    /** Versionsnummern aus {@code versionen} der Antwort, neueste zuerst, mit Komma getrennt. */
    @Dann("nennt die Antwort die Fassungen {string}")
    public void fassungenDerAntwort(String erwartet) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Integer> versionen = antwort.jsonPath().getList("versionen.version", Integer.class);
        assertThat(String.join(",", versionen.stream().map(String::valueOf).toList())).isEqualTo(erwartet);
    }

    @Dann("verweigert die Datenbank von «{word}» {word} auf dokument_version")
    public void nurEinfuegen(String mandant, String befehl) {
        String tabelle = new MandantCode(mandant).schema() + ".dokument_version";
        String sql = switch (befehl) {
            case "UPDATE" -> "update " + tabelle + " set grund = 'geändert'";
            case "DELETE" -> "delete from " + tabelle;
            case "TRUNCATE" -> "truncate " + tabelle;
            default -> throw new IllegalArgumentException(befehl);
        };
        assertThatThrownBy(() -> {
            try (Connection verbindung = datenbank.get().getConnection(); Statement anweisung = verbindung.createStatement()) {
                anweisung.execute(sql);
            }
        }).isInstanceOf(SQLException.class).hasMessageContaining("dokument_version: nur Einfügen erlaubt");
    }

    /**
     * Req 16.11, Rücksprung: Insert ({@code DOKUMENT_ANLEGEN} vor 4.10, ohne {@code dateiname}) und Titel-Update des
     * Vorgänger-Releases gegen das Schema mit Changeset 015.
     */
    @Wenn("das Vorgänger-Release im Mandanten «{word}» das Dokument «{word}» mit dem Titel «{}» anlegt")
    public void vorgaengerAnlegen(String mandant, String name, String titel) throws SQLException {
        UUID id = UUID.randomUUID();
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement anlegen = verbindung.prepareStatement("insert into " + schema + ".dokument "
                     + "(id, eingang, quelle, vertraulichkeit, erstellt_von, status, hinweis) "
                     + "values (?, now(), 'UPLOAD', 'PERSONAL', ?, 'NEU', null)");
             PreparedStatement aendern = verbindung.prepareStatement("update " + schema
                     + ".dokument set titel = ? where id = ?")) {
            anlegen.setObject(1, id);
            anlegen.setString(2, Testanmeldung.sub("inhaber-" + mandant));
            anlegen.executeUpdate();
            aendern.setString(1, titel);
            aendern.setObject(2, id);
            aendern.executeUpdate();
        }
        dokumente.put(name, new Ort(mandant, id));
    }

    /** Req 16.11: Trefferbedingung und Rang der Suche vor 4.10 laufen gegen das neue {@code volltext_tsv}. */
    @Dann("findet die Suche des Vorgänger-Releases mit «{}» das Dokument «{word}» ohne Dateinamen")
    public void vorgaengerSuche(String begriff, String name) throws SQLException {
        Ort ort = dokumente.get(name);
        String schema = new MandantCode(ort.mandant()).schema();
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement suchen = verbindung.prepareStatement("select d.id, d.dateiname, "
                     + "ts_rank_cd(d.volltext_tsv, websearch_to_tsquery('german', ?)) as rang from " + schema
                     + ".dokument d where d.volltext_tsv @@ websearch_to_tsquery('german', ?) and d.id = ?")) {
            suchen.setString(1, begriff);
            suchen.setString(2, begriff);
            suchen.setObject(3, ort.id());
            try (ResultSet treffer = suchen.executeQuery()) {
                assertThat(treffer.next()).as("Treffer").isTrue();
                assertThat(treffer.getString("dateiname")).as("dateiname").isNull();
                assertThat(treffer.getFloat("rang")).as("Rang").isPositive();
            }
        }
    }

    private void dateinameSetzen(String mandant, UUID id, String dateiname) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement setzen = verbindung.prepareStatement("update " + new MandantCode(mandant).schema()
                     + ".dokument set dateiname = ? where id = ?")) {
            setzen.setString(1, dateiname);
            setzen.setObject(2, id);
            setzen.executeUpdate();
        }
    }

    @Angenommen("das Dokument «{word}» hat das Original mit der Prüfsumme «{word}»")
    public void originalVorhanden(String name, String zeichen) {
        originalAnlegen(name, zeichen);
        dannAngenommen();
    }

    @Wenn("das Dokument «{word}» ein Original mit der Prüfsumme «{word}» erhält")
    public void originalAnlegen(String name, String zeichen) {
        Ort ort = dokumente.get(name);
        ausfuehren("insert into " + schema(ort) + ".dokument_datei (dokument_id, nr, rolle, sha256) "
                + "values (?, 1, 'ORIGINAL', ?)", ort.id(), zeichen.repeat(64));
    }

    /** Verwerfen setzt den Status von Dokument und Dateien (design.md «Verwerfen»). */
    @Wenn("das Dokument «{word}» verworfen ist")
    public void verwerfen(String name) {
        Ort ort = dokumente.get(name);
        ausfuehren("update " + schema(ort) + ".dokument_datei set status = 'VERWORFEN' where dokument_id = ?", ort.id());
        dannAngenommen();
        ausfuehren("update " + schema(ort) + ".dokument set status = 'VERWORFEN' where id = ?", ort.id());
        dannAngenommen();
    }

    @Angenommen("das Dokument «{word}» hat die eigene Belegnummer «{word}» der Art «{word}»")
    public void belegnummerVorhanden(String name, String nummer, String art) {
        belegnummer(name, nummer, art);
        dannAngenommen();
    }

    @Wenn("das Dokument «{word}» die eigene Belegnummer «{word}» der Art «{word}» erhält")
    public void belegnummer(String name, String nummer, String art) {
        Ort ort = dokumente.get(name);
        ausfuehren("insert into " + schema(ort) + ".belegnummer_eigen (art, belegnummer, dokument_id) "
                + "values (?, ?, ?)", art, nummer, ort.id());
    }

    @Dann("nimmt die Datenbank es an")
    public void dannAngenommen() {
        assertThat((Throwable) datenbankFehler).as("Datenbankfehler").isNull();
    }

    @Dann("weist die Datenbank es mit «{word}» ab")
    public void abgewiesen(String bedingung) {
        assertThat((Throwable) datenbankFehler).isNotNull();
        assertThat(datenbankFehler.getMessage()).contains(bedingung);
    }

    private void zusatzSetzen(String benutzer, String name, int version, String zusatz, String grund) {
        String koerper = "{\"zusatz\": " + zusatz
                + (grund == null ? "" : ", \"grund\": \"" + grund + "\"") + "}";
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).contentType(ContentType.JSON)
                .header("If-Match", "\"" + version + "\"").body(koerper)
                .when().patch("/api/v1/dokumente/" + id(name));
    }

    private int version(String name) throws SQLException {
        Ort ort = dokumente.get(name);
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung
                .prepareStatement("select version from " + schema(ort) + ".dokument where id = ?")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                return zeile.getInt(1);
            }
        }
    }

    private List<Map<String, String>> fassungenLesen(String name) throws SQLException {
        Ort ort = dokumente.get(name);
        List<Map<String, String>> fassungen = new ArrayList<>();
        try (Connection verbindung = datenbank.get().getConnection(); PreparedStatement abfrage = verbindung
                .prepareStatement("select dokument_id, version, geaendert_von, grund, zeit, "
                        + "daten -> 'dokument' ->> 'zusatz', daten -> 'dokument' ->> 'id' from " + schema(ort)
                        + ".dokument_version where dokument_id = ? order by id")) {
            abfrage.setObject(1, ort.id());
            try (ResultSet zeile = abfrage.executeQuery()) {
                while (zeile.next()) {
                    Map<String, String> fassung = new HashMap<>();
                    fassung.put("dokument_id", zeile.getString(1));
                    fassung.put("version", zeile.getString(2));
                    fassung.put("geaendert_von", zeile.getString(3));
                    fassung.put("grund", zeile.getString(4));
                    fassung.put("zeit", zeile.getString(5));
                    fassung.put("zusatz", zeile.getString(6));
                    assertThat(zeile.getString(7)).isEqualTo(ort.id().toString());
                    fassungen.add(fassung);
                }
            }
        }
        return fassungen;
    }

    private void ausfuehren(String sql, Object... parameter) {
        datenbankFehler = null;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement anweisung = verbindung.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                anweisung.setObject(i + 1, parameter[i]);
            }
            anweisung.executeUpdate();
        } catch (SQLException e) {
            datenbankFehler = e;
        }
    }

    private UUID id(String name) {
        if (dokumente.containsKey(name)) {
            return dokumente.get(name).id();
        }
        return Testdokumente.NAMEN.get(name);
    }

    private static String schema(Ort ort) {
        return new MandantCode(ort.mandant()).schema();
    }
}
