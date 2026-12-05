package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Ende-zu-Ende-Gegenproben der Jahresfreigabe an den Dokument-, Such- und Wissensendpunkten. */
public class DokumentJahresfreigabeEndpunktSchritte {

    private record Cleanup(String sql, Object wert) {
    }

    private static final String MANDANT = "urinet";
    private static final String SCHEMA = new MandantCode(MANDANT).schema();
    private static final String TREUHAENDER = Testanmeldung.sub("treuhaender-urinet");
    private static final int JAHR_1 = 2025;
    private static final int JAHR_2 = 2026;
    private static final int ABLAGEJAHR = 2026;

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    AblagePort ablage;

    private UUID dokument2025;
    private UUID dokument2026;
    private UUID wissensseite;
    private String suchbegriff;
    private String wissenspfad;
    private int konfigurationsversion;
    private boolean freigegeben;
    private boolean vorbereitet;

    @Angenommen("eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet")
    public void vorbereiten() throws SQLException {
        dokument2025 = UUID.randomUUID();
        dokument2026 = UUID.randomUUID();
        wissensseite = UUID.randomUUID();
        suchbegriff = "I916D" + UUID.randomUUID().toString().replace("-", "");
        wissenspfad = "i916d/" + UUID.randomUUID();
        konfigurationsversion = privatKonfigurationAnlegen();
        vorbereitet = true;
        dokument2025 = dokumentAnlegen(JAHR_1);
        dokument2026 = dokumentAnlegen(JAHR_2);
        dateiAnlegen(dokument2025);
        quelleUndSeiteAnlegen();
    }

    @Wenn("der Inhaber das Jahr {int} freigibt")
    public void freigeben(int jahr) {
        assertThat(jahr).isEqualTo(JAHR_1);
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType("application/json")
                .body("{\"jahr\":" + jahr + ",\"treuhaenderId\":\"" + TREUHAENDER + "\"}")
                .post("/api/v1/steuer/jahresfreigaben");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        freigegeben = true;
    }

    @Wenn("der Inhaber das Jahr {int} widerruft")
    public void widerrufen(int jahr) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .post("/api/v1/steuer/jahresfreigaben/" + jahr + "/" + TREUHAENDER + "/widerrufen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        freigegeben = false;
    }

    @Dann("sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:")
    public void zugriffePruefen(DataTable tabelle) {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            int jahr = Integer.parseInt(zeile.get("jahr"));
            UUID dokument = jahr == JAHR_1 ? dokument2025 : dokument2026;
            String benutzer = benutzer(zeile.get("benutzer"));
            boolean erwartet = "ja".equals(zeile.get("sichtbar"));
            boolean sichtbar = switch (zeile.get("zugriff")) {
                case "direkt" -> direktSichtbar(benutzer, dokument);
                case "liste" -> listeSichtbar(benutzer, dokument);
                case "suche_zaehler" -> sucheSichtbar(benutzer, dokument);
                case "wissensseite" -> wissensseiteSichtbar(benutzer, dokument);
                case "wissensquelle" -> quelleSichtbar(benutzer, dokument);
                case "datei" -> dateiSichtbar(benutzer, dokument);
                default -> throw new IllegalArgumentException("Unbekannter Zugriff");
            };
            assertThat(sichtbar).as("%s für Jahr %s", zeile.get("zugriff"), jahr).isEqualTo(erwartet);
        }
    }

    @After("@req-2.32")
    public void aufraeumen() throws SQLException {
        if (freigegeben) {
            Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .post("/api/v1/steuer/jahresfreigaben/" + JAHR_1 + "/" + TREUHAENDER + "/widerrufen");
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
            freigegeben = false;
        }
        if (!vorbereitet) {
            return;
        }
        transaktionMitTriggernAus(
                new Cleanup("delete from " + SCHEMA + ".wissensseite_quelle where seite_id = ?", wissensseite),
                new Cleanup("delete from " + SCHEMA + ".wissensseite_dokument where seite_id = ?", wissensseite),
                new Cleanup("delete from " + SCHEMA + ".wissensseite where id = ?", wissensseite));
        Testdokumente.loeschen(datenbank.get(), MANDANT, List.of(dokument2025, dokument2026));
        if (konfigurationsversion > 0) {
            transaktionMitTriggernAus(new Cleanup("delete from " + SCHEMA
                    + ".konfiguration_version where version = ?", konfigurationsversion));
        }
        ablage.loeschenEingang(new MandantCode(MANDANT), ABLAGEJAHR, dokument2025);
    }

    private void transaktionMitTriggernAus(Cleanup... befehle) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement sql = verbindung.createStatement()) {
                sql.execute("set local session_replication_role = replica");
                for (Cleanup befehl : befehle) {
                    try (PreparedStatement loeschen = verbindung.prepareStatement(befehl.sql())) {
                        loeschen.setObject(1, befehl.wert());
                        loeschen.executeUpdate();
                    }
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

    private int privatKonfigurationAnlegen() throws SQLException {
        String sql = """
                with aktuell as (
                    select quelle, inhalt from %s.konfiguration_version order by version desc limit 1
                ), geaendert as (
                    select quelle, jsonb_set(inhalt, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true) as inhalt
                    from aktuell
                )
                insert into %s.konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                select (select max(version) + 1 from %s.konfiguration_version), 'synthetischer-test',
                       'I916D-Sichtpruefung', quelle, inhalt,
                       encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from geaendert
                returning version
                """.formatted(SCHEMA, SCHEMA, SCHEMA);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             ResultSet zeile = abfrage.executeQuery()) {
            if (!zeile.next()) {
                throw new IllegalStateException("Mandantenkonfiguration fehlt");
            }
            return zeile.getInt(1);
        }
    }

    private UUID dokumentAnlegen(int jahr) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(MANDANT, null, "NORMAL", true,
                        Testanmeldung.sub("inhaber-urinet"), null, "ARCHIVIERT"));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "update " + SCHEMA + ".dokument set titel = ?, volltext = ? where id = ?")) {
            befehl.setString(1, suchbegriff);
            befehl.setString(2, suchbegriff);
            befehl.setObject(3, id);
            befehl.executeUpdate();
        }
        markierungAnlegen(id, jahr);
        Testdokumente.alsWissensquelleMarkieren(datenbank.get(), MANDANT, id);
        return id;
    }

    private void markierungAnlegen(UUID dokument, int jahr) throws SQLException {
        UUID markierung = UUID.randomUUID();
        String insertMarkierung = "insert into " + SCHEMA
                + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) values (?, ?, ?, now())";
        String insertVersion = "insert into " + SCHEMA + ".steuer_markierung_version (markierung_id, version, "
                + "steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, status, status_vorher, "
                + "betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, begruendung, konfigurationsversion, "
                + "geaendert_von, zeit_utc) values (?, 1, ?, 'I916D_TEST', 'Synthetische Kategorie', 'PRIVAT', "
                + "'BESTAETIGT', null, 0.00, 'CHF', 'MANUELL', false, 'Synthetischer Test', '1', ?, now())";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement markierungEintrag = verbindung.prepareStatement(insertMarkierung);
             PreparedStatement versionsEintrag = verbindung.prepareStatement(insertVersion)) {
            String akteur = Testanmeldung.sub("inhaber-urinet");
            markierungEintrag.setObject(1, markierung);
            markierungEintrag.setObject(2, dokument);
            markierungEintrag.setString(3, akteur);
            markierungEintrag.executeUpdate();
            versionsEintrag.setObject(1, markierung);
            versionsEintrag.setInt(2, jahr);
            versionsEintrag.setString(3, akteur);
            versionsEintrag.executeUpdate();
        }
    }

    private void dateiAnlegen(UUID dokument) throws SQLException {
        byte[] inhalt = "synthetische PDF/A-Datei".getBytes(StandardCharsets.UTF_8);
        AbgelegteDatei abgelegt = ablage.ablegenEingang(new MandantCode(MANDANT),
                DateiSchluessel.pdfa(ABLAGEJAHR, dokument), new java.io.ByteArrayInputStream(inhalt), inhalt.length);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update " + SCHEMA
                     + ".dokument set s3_pdfa = ?, s3_version_pdfa = ?, sha256_pdfa = ? where id = ?")) {
            befehl.setString(1, abgelegt.schluessel());
            befehl.setString(2, abgelegt.versionId());
            befehl.setString(3, abgelegt.sha256());
            befehl.setObject(4, dokument);
            befehl.executeUpdate();
        }
    }

    private void quelleUndSeiteAnlegen() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement seite = verbindung.prepareStatement("insert into " + SCHEMA
                    + ".wissensseite (id, pfad, typ, titel, beschreibung, tags, status, vertraulichkeit, "
                    + "vertraulichkeit_mindest, inhalt, version, erzeugt_von, erzeugt_am, freigegeben_von, "
                    + "freigegeben_am) values (?, ?, 'Synthese', 'Synthetischer Titel', 'Synthetische Beschreibung', "
                    + "'{}', 'AKTIV', 'NORMAL', 'NORMAL', 'Synthetischer Inhalt.', 1, ?, now(), ?, now())")) {
                String akteur = Testanmeldung.sub("inhaber-urinet");
                seite.setObject(1, wissensseite);
                seite.setString(2, wissenspfad);
                seite.setString(3, akteur);
                seite.setString(4, akteur);
                seite.executeUpdate();
            }
            try (PreparedStatement quelle = verbindung.prepareStatement("insert into " + SCHEMA
                    + ".wissensseite_quelle (seite_id, schluessel, dokument_id, seite_von, auszug) "
                    + "values (?, 'synthetische-quelle', ?, 1, 'Synthetischer Auszug')")) {
                quelle.setObject(1, wissensseite);
                quelle.setObject(2, dokument2025);
                quelle.executeUpdate();
            }
            try (PreparedStatement verknuepfung = verbindung.prepareStatement("insert into " + SCHEMA
                    + ".wissensseite_dokument (seite_id, dokument_id) values (?, ?)")) {
                verknuepfung.setObject(1, wissensseite);
                verknuepfung.setObject(2, dokument2025);
                verknuepfung.executeUpdate();
            }
        }
    }

    private boolean direktSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/dokumente/" + dokument);
        return antwort.statusCode() == 200;
    }

    private boolean listeSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/dokumente?groesse=100");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        return ids(antwort, "treffer.id").contains(dokument.toString());
    }

    private boolean sucheSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/dokumente?modus=volltext&q=" + suchbegriff);
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.jsonPath().getLong("gesamt")).isEqualTo(
                ids(antwort, "treffer.id").contains(dokument.toString()) ? 1 : 0);
        return ids(antwort, "treffer.id").contains(dokument.toString());
    }

    private boolean wissensseiteSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/wissensseiten?pfad=" + wissenspfad);
        if (antwort.statusCode() == 404) {
            return false;
        }
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<String> quellen = antwort.jsonPath().getList("quellen.dokumentId", String.class);
        assertThat(quellen).contains(dokument.toString());
        return quellen.contains(dokument.toString());
    }

    private boolean quelleSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/wissen/quellen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        return antwort.jsonPath().getList("dokumentId", String.class).contains(dokument.toString());
    }

    private boolean dateiSichtbar(String benutzer, UUID dokument) {
        Response antwort = anfrage(benutzer, "/api/v1/dokumente/" + dokument + "/datei");
        if (antwort.statusCode() == 404) {
            return false;
        }
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(antwort.header("Location")).isNull();
        assertThat(antwort.asString()).isEqualTo("synthetische PDF/A-Datei");
        return true;
    }

    private static Response anfrage(String benutzer, String pfad) {
        return given().auth().oauth2(Testanmeldung.token(benutzer)).get(pfad);
    }

    private static List<String> ids(Response antwort, String pfad) {
        List<String> ids = antwort.jsonPath().getList(pfad);
        return ids == null ? List.of() : new ArrayList<>(ids);
    }

    private static String benutzer(String name) {
        return switch (name) {
            case "synthetischer-treuhaender" -> "treuhaender-urinet";
            default -> throw new IllegalArgumentException("Unbekannter synthetischer Testbenutzer");
        };
    }
}
