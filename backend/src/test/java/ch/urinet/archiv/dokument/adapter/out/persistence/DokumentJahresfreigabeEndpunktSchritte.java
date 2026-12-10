package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.TestAblage;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.ki.chat.TestChatAgent;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.konfiguration.application.KonfigurationCache;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.StapelRundlaufPdf;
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
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Ende-zu-Ende-Gegenproben der Jahresfreigabe an den Dokument-, Such- und Wissensendpunkten. */
public class DokumentJahresfreigabeEndpunktSchritte {

    private record Cleanup(String sql, Object wert) {
    }

    private record Stapelbereich(UUID dokument, int von, int bis) {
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

    @Inject
    KonfigurationCache konfigurationCache;

    @Inject
    TestChatAgent chatAgent;

    private UUID dokument2025;
    private UUID dokument2026;
    private UUID dokumentOhneMarkierung;
    private UUID wissensseite;
    private String suchbegriff;
    private String wissenspfad;
    private int konfigurationsversion;
    private boolean freigegeben;
    private boolean freigegeben2026;
    private boolean vorbereitet;
    private boolean unzugeordneteInhaltsseite;
    private UUID stapel;
    private String stapelSchluessel;
    private String stapelPruefsumme;
    private long stapelGroesse;
    private UUID parallelLauf;
    private final UUID quelle2025 = UUID.randomUUID();
    private final UUID quelle2026 = UUID.randomUUID();
    private final UUID lauf2025 = UUID.randomUUID();
    private final UUID lauf2026 = UUID.randomUUID();
    private final UUID quelleOhneMarkierung = UUID.randomUUID();
    private final UUID laufOhneMarkierung = UUID.randomUUID();
    private final UUID quelleOhneDokument = UUID.randomUUID();
    private final UUID laufOhneDokument = UUID.randomUUID();
    private final String quellenCode = "i916e-" + UUID.randomUUID().toString().substring(0, 8);

    @Angenommen("eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet")
    public void vorbereiten() throws Exception {
        for (int jahr : List.of(JAHR_1, JAHR_2)) {
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select widerrufen_am is null from " + SCHEMA
                                 + ".steuer_jahresfreigabe where jahr = ? and treuhaender_id = ? "
                                 + "order by id desc limit 1")) {
                abfrage.setInt(1, jahr);
                abfrage.setString(2, TREUHAENDER);
                try (ResultSet ergebnis = abfrage.executeQuery()) {
                    if (ergebnis.next() && ergebnis.getBoolean(1)) {
                        widerrufen(jahr);
                    }
                }
            }
        }
        dokument2025 = UUID.randomUUID();
        dokument2026 = UUID.randomUUID();
        wissensseite = UUID.randomUUID();
        suchbegriff = "I916D" + UUID.randomUUID().toString().replace("-", "");
        wissenspfad = "i916d/" + UUID.randomUUID();
        konfigurationsversion = privatKonfigurationAnlegen();
        konfigurationCache.invalidieren(new MandantCode(MANDANT));
        vorbereitet = true;
        unzugeordneteInhaltsseite = false;
        parallelLauf = null;
        dokument2025 = dokumentAnlegen(JAHR_1);
        dokument2026 = dokumentAnlegen(JAHR_2);
        dokumentOhneMarkierung = Testdokumente.anlegen(datenbank.get(),
                new Testdokumente.Angaben(MANDANT, null, "NORMAL", true,
                        Testanmeldung.sub("inhaber-urinet"), null, "ARCHIVIERT"));
        markierungAnlegen(dokument2025, JAHR_2, "VORGESCHLAGEN");
        dateiAnlegen(dokument2025);
        quelleUndSeiteAnlegen();
        stapelUndQuellenAnlegen();
    }

    @Wenn("der Inhaber das Jahr {int} freigibt")
    public void freigeben(int jahr) {
        assertThat(jahr).isIn(JAHR_1, JAHR_2);
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .contentType("application/json")
                .body("{\"jahr\":" + jahr + ",\"treuhaenderId\":\"" + TREUHAENDER + "\"}")
                .post("/api/v1/steuer/jahresfreigaben");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        if (jahr == JAHR_1) freigegeben = true;
        else freigegeben2026 = true;
    }

    @Angenommen("der Testagent verwendet das für 2025 markierte Dokument")
    public void chatDokument() {
        chatAgent.folge(List.of(new ChatEreignis.WerkzeugStart("dokument_zeigen"),
                new ChatEreignis.WerkzeugErgebnis("dokument_zeigen", Map.of(),
                        List.of(new ChatEreignis.QuellDokument(dokument2025, "Synthetischer Titel")),
                        Optional.empty()), new ChatEreignis.Text("Antwort eins"), new ChatEreignis.Ende(10, 2)));
    }

    @Wenn("das erste Dokument zusätzlich für das Jahr {int} bestätigt markiert wird")
    public void weiteresJahrMarkieren(int jahr) throws SQLException {
        markierungAnlegen(dokument2025, jahr);
    }

    @Angenommen("die letzte Inhaltsseite ist keinem Dokument zugeordnet")
    public void letzteInhaltsseiteNichtZugeordnet() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement p = c.prepareStatement("update " + SCHEMA
                     + ".stapel_seite set dokument_id = null, seite_im_dokument = null "
                     + "where stapel_id = ? and nr = 4")) {
            p.setObject(1, stapel);
            assertThat(p.executeUpdate()).isEqualTo(1);
        }
        unzugeordneteInhaltsseite = true;
    }

    @Wenn("für die sichtbare Quelle 2025 ein neuer Quelllauf gestartet wird")
    public void quellenlaufParallelStarten() throws SQLException {
        parallelLauf = UUID.randomUUID();
        try (Connection c = datenbank.get().getConnection()) {
            try (PreparedStatement p = c.prepareStatement("insert into " + SCHEMA
                    + ".quelle_lauf (id, quelle_id, art, status, gefunden, neu, gestartet) "
                    + "values (?, ?, 'ECHT', 'LAEUFT', 0, 0, now())")) {
                p.setObject(1, parallelLauf);
                p.setObject(2, quelle2025);
                p.executeUpdate();
            }
            try (PreparedStatement p = c.prepareStatement("update " + SCHEMA
                    + ".quelle set letzter_lauf = ? where id = ?")) {
                p.setObject(1, parallelLauf);
                p.setObject(2, quelle2025);
                assertThat(p.executeUpdate()).isEqualTo(1);
            }
        }
    }

    @Dann("sind die Quellläufe der Quelle 2025 verborgen")
    public void quelllaeufeParallelVerborgen() {
        assertThat(anfrage("treuhaender-urinet",
                "/api/v1/quellen/" + quellenCode + "-a/laeufe").statusCode()).isEqualTo(404);
    }

    @Dann("die A25-Stapelliste und das Protokoll bleiben verborgen, solange nicht alle Dokumente sichtbar sind")
    public void stapelSichtbarkeitPruefen() {
        boolean vollstaendigSichtbar = freigegeben && freigegeben2026 && !unzugeordneteInhaltsseite;
        Response liste = anfrage("treuhaender-urinet", "/api/v1/stapel");
        assertThat(liste.statusCode()).as(liste.asString()).isEqualTo(200);
        if (!vollstaendigSichtbar) {
            assertThat(ids(liste, "id")).doesNotContain(stapel.toString());
            assertThat(anfrage("treuhaender-urinet", "/api/v1/stapel/" + stapel).statusCode()).isEqualTo(404);
            return;
        }
        assertThat(ids(liste, "id")).containsExactly(stapel.toString());
        assertThat(liste.jsonPath().getInt("[0].dokumente")).isEqualTo(2);
        assertThat(liste.jsonPath().getInt("[0].seiten")).isEqualTo(4);
        assertThat(liste.jsonPath().getString("[0].sha256")).isEqualTo(stapelPruefsumme);
        assertThat(liste.jsonPath().getLong("[0].groesse")).isEqualTo(stapelGroesse);

        Response protokoll = anfrage("treuhaender-urinet", "/api/v1/stapel/" + stapel);
        assertThat(protokoll.statusCode()).as(protokoll.asString()).isEqualTo(200);
        assertThat(ids(protokoll, "dokumente.id")).containsExactlyInAnyOrder(
                dokument2025.toString(), dokument2026.toString());
        assertThat(protokoll.jsonPath().getList("seiten")).hasSize(4);
        assertThat(protokoll.jsonPath().getInt("stapel.dokumente")).isEqualTo(2);
        assertThat(protokoll.jsonPath().getInt("stapel.seiten")).isEqualTo(4);
        assertThat(protokoll.jsonPath().getString("stapel.sha256")).isEqualTo(stapelPruefsumme);
        assertThat(protokoll.jsonPath().getLong("stapel.groesse")).isEqualTo(stapelGroesse);
    }

    @Wenn("der Inhaber das Jahr {int} widerruft")
    public void widerrufen(int jahr) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .post("/api/v1/steuer/jahresfreigaben/" + jahr + "/" + TREUHAENDER + "/widerrufen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
        if (jahr == JAHR_1) freigegeben = false;
        else freigegeben2026 = false;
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
                case "stapelseite" -> stapelseiteSichtbar(benutzer, jahr);
                case "register" -> registerSichtbar(benutzer, jahr);
                case "quelllaeufe" -> quelllaeufeSichtbar(benutzer, jahr);
                default -> throw new IllegalArgumentException("Unbekannter Zugriff");
            };
            assertThat(sichtbar).as("%s für Jahr %s", zeile.get("zugriff"), jahr).isEqualTo(erwartet);
        }
    }

    @After("@infra-jahresfreigabe-endpunkt-testaufraeumen")
    public void aufraeumen() {
        assertAll("Jahresfreigabe-Szenario zurücksetzen",
                () -> {
                    if (freigegeben) {
                        testfreigabeWiderrufen(JAHR_1);
                        freigegeben = false;
                    }
                },
                () -> {
                    if (freigegeben2026) {
                        testfreigabeWiderrufen(JAHR_2);
                        freigegeben2026 = false;
                    }
                },
                () -> {
                    if (vorbereitet) {
                        assertAll("Testdaten entfernen",
                                () -> transaktionMitTriggernAus(
                                        new Cleanup("delete from " + SCHEMA + ".wissensseite_quelle where seite_id = ?", wissensseite),
                                        new Cleanup("delete from " + SCHEMA + ".wissensseite_dokument where seite_id = ?", wissensseite),
                                        new Cleanup("delete from " + SCHEMA + ".wissensseite where id = ?", wissensseite)),
                                () -> {
                                    if (stapel != null) {
                                        transaktionMitTriggernAus(new Cleanup("delete from " + SCHEMA
                                                + ".stapel_seite where stapel_id = ?", stapel));
                                    }
                                },
                                () -> Testdokumente.loeschen(datenbank.get(), MANDANT,
                                        Stream.of(dokument2025, dokument2026, dokumentOhneMarkierung)
                                                .filter(Objects::nonNull).toList()),
                                () -> transaktionMitTriggernAus(
                                        new Cleanup("delete from " + SCHEMA + ".quelle_lauf where id = ?", lauf2025),
                                        new Cleanup("delete from " + SCHEMA + ".quelle_lauf where id = ?", lauf2026),
                                        new Cleanup("delete from " + SCHEMA + ".quelle_lauf where id = ?", laufOhneMarkierung),
                                        new Cleanup("delete from " + SCHEMA + ".quelle_lauf where id = ?", laufOhneDokument),
                                        new Cleanup("delete from " + SCHEMA + ".quelle_lauf where id = ?", parallelLauf),
                                        new Cleanup("delete from " + SCHEMA + ".quelle where id = ?", quelle2025),
                                        new Cleanup("delete from " + SCHEMA + ".quelle where id = ?", quelle2026),
                                        new Cleanup("delete from " + SCHEMA + ".quelle where id = ?", quelleOhneMarkierung),
                                        new Cleanup("delete from " + SCHEMA + ".quelle where id = ?", quelleOhneDokument)),
                                () -> {
                                    if (stapel != null) {
                                        transaktionMitTriggernAus(new Cleanup("delete from " + SCHEMA
                                                + ".stapel where id = ?", stapel));
                                    }
                                },
                                () -> {
                                    if (stapelSchluessel != null) {
                                        TestAblage.loeschen(MANDANT, stapelSchluessel, stapelSchluessel::equals);
                                    }
                                },
                                () -> {
                                    if (konfigurationsversion > 0) {
                                        transaktionMitTriggernAus(new Cleanup("delete from " + SCHEMA
                                                + ".konfiguration_version where version = ?", konfigurationsversion));
                                    }
                                },
                                () -> {
                                    if (konfigurationsversion > 0) konfigurationCache.invalidieren(new MandantCode(MANDANT));
                                },
                                () -> {
                                    if (dokument2025 != null) {
                                        ablage.loeschenEingang(new MandantCode(MANDANT), ABLAGEJAHR, dokument2025);
                                    }
                                });
                    }
                });
    }

    private void testfreigabeWiderrufen(int jahr) {
        Response antwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .post("/api/v1/steuer/jahresfreigaben/" + jahr + "/" + TREUHAENDER + "/widerrufen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(204);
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
        markierungAnlegen(dokument, jahr, "BESTAETIGT");
    }

    private void markierungAnlegen(UUID dokument, int jahr, String status) throws SQLException {
        UUID markierung = UUID.randomUUID();
        String insertMarkierung = "insert into " + SCHEMA
                + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) values (?, ?, ?, now())";
        String insertVersion = "insert into " + SCHEMA + ".steuer_markierung_version (markierung_id, version, "
                + "steuerjahr, kategorie_code, kategorie_name, kategorie_bereich, status, status_vorher, "
                + "betrag_uebernommen, waehrung, betrag_quelle, teilbetrag, begruendung, konfigurationsversion, "
                + "geaendert_von, zeit_utc) values (?, 1, ?, 'I916D_TEST', 'Synthetische Kategorie', 'PRIVAT', "
                + "?, null, 0.00, 'CHF', 'MANUELL', false, 'Synthetischer Test', '1', ?, now())";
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
            versionsEintrag.setString(3, status);
            versionsEintrag.setString(4, akteur);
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

    private void stapelUndQuellenAnlegen() throws Exception {
        UUID stapelId = UUID.randomUUID();
        byte[] pdf = StapelRundlaufPdf.erzeugen();
        String schluessel = "eingang/stapel/" + stapelId + ".pdf";
        String version = TestAblage.ablegen(MANDANT, schluessel, pdf);
        stapelSchluessel = schluessel;
        stapelPruefsumme = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        stapelGroesse = pdf.length;
        try (Connection c = datenbank.get().getConnection()) {
            try (PreparedStatement p = c.prepareStatement("""
                    insert into %s.stapel (id, profil, eingang, sha256, groesse, s3_schluessel, s3_version,
                        seiten, inhalt, trenn, ordner, leer, dokumente, status, bilanz_ok, empfangen)
                    values (?, 'STAPEL', 'SFTP', ?, ?, ?, ?, 4, 4, 0, 0, 0, 2, 'GETRENNT', true, now())
                    """.formatted(SCHEMA))) {
                p.setObject(1, stapelId);
                p.setString(2, stapelPruefsumme);
                p.setLong(3, pdf.length);
                p.setString(4, schluessel);
                p.setString(5, version);
                p.executeUpdate();
                stapel = stapelId;
            }
            for (int nr = 1; nr <= 4; nr++) {
                boolean erstesDokument = nr <= 2;
                try (PreparedStatement p = c.prepareStatement("""
                        insert into %s.stapel_seite (stapel_id, nr, typ, tinte_anteil, tinte_anteil_genau,
                            knapp_leer, dokument_id, seite_im_dokument)
                        values (?, ?, 'INHALT', 0, 0, false, ?, ?)
                        """.formatted(SCHEMA))) {
                    p.setObject(1, stapel);
                    p.setInt(2, nr);
                    p.setObject(3, erstesDokument ? dokument2025 : dokument2026);
                    p.setInt(4, erstesDokument ? nr : nr - 2);
                    p.executeUpdate();
                }
            }
            for (Stapelbereich zuordnung : List.of(new Stapelbereich(dokument2025, 1, 2),
                    new Stapelbereich(dokument2026, 3, 4))) {
                try (PreparedStatement p = c.prepareStatement("""
                        update %s.dokument set stapel_id = ?, stapel_von = ?, stapel_bis = ? where id = ?
                        """.formatted(SCHEMA))) {
                    p.setObject(1, stapel);
                    p.setInt(2, zuordnung.von());
                    p.setInt(3, zuordnung.bis());
                    p.setObject(4, zuordnung.dokument());
                    assertThat(p.executeUpdate()).isEqualTo(1);
                }
            }
            quelleAnlegen(c, quelle2025, lauf2025, dokument2025, quellenCode + "-a");
            quelleAnlegen(c, quelle2026, lauf2026, dokument2026, quellenCode + "-b");
            quelleAnlegen(c, quelleOhneMarkierung, laufOhneMarkierung, dokumentOhneMarkierung,
                    quellenCode + "-c");
            quelleAnlegen(c, quelleOhneDokument, laufOhneDokument, null, quellenCode + "-d");
        }
    }

    private void quelleAnlegen(Connection c, UUID quelle, UUID lauf, UUID dokument, String code) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("insert into " + SCHEMA
                + ".quelle (id, code, name, typ) values (?, ?, 'Synthetische Quelle', 'DRIVE')")) {
            p.setObject(1, quelle);
            p.setString(2, code);
            p.executeUpdate();
        }
        try (PreparedStatement p = c.prepareStatement("insert into " + SCHEMA
                + ".quelle_lauf (id, quelle_id, art, status, gefunden, neu, gestartet) "
                + "values (?, ?, 'ECHT', 'FERTIG', 1, 1, now())")) {
            p.setObject(1, lauf);
            p.setObject(2, quelle);
            p.executeUpdate();
        }
        if (dokument != null) {
            try (PreparedStatement p = c.prepareStatement("update " + SCHEMA
                    + ".dokument set quelle_lauf_id = ? where id = ?")) {
                p.setObject(1, lauf);
                p.setObject(2, dokument);
                p.executeUpdate();
            }
        }
    }

    private boolean stapelseiteSichtbar(String benutzer, int jahr) {
        boolean vollstaendigSichtbar = freigegeben && freigegeben2026 && !unzugeordneteInhaltsseite;
        for (int nummer = 1; nummer <= 4; nummer++) {
            Response antwort = anfrage(benutzer,
                    "/api/v1/stapel/" + stapel + "/seiten/" + nummer + "/vorschau");
            if (!vollstaendigSichtbar) {
                assertThat(antwort.statusCode()).isEqualTo(404);
                continue;
            }
            assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
            assertThat(antwort.contentType()).startsWith("image/png");
        }
        return vollstaendigSichtbar;
    }

    private boolean registerSichtbar(String benutzer, int jahr) {
        Response antwort = anfrage(benutzer, "/api/v1/quellen");
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        assertThat(ids(antwort, "code")).doesNotContain(quellenCode + "-c", quellenCode + "-d");
        assertThat(anfrage(benutzer, "/api/v1/quellen/" + quellenCode + "-c/laeufe").statusCode())
                .isEqualTo(404);
        assertThat(anfrage(benutzer, "/api/v1/quellen/" + quellenCode + "-d/laeufe").statusCode())
                .isEqualTo(404);
        return ids(antwort, "code").contains(quellenCode + (jahr == JAHR_1 ? "-a" : "-b"));
    }

    private boolean quelllaeufeSichtbar(String benutzer, int jahr) {
        Response antwort = anfrage(benutzer, "/api/v1/quellen/" + quellenCode
                + (jahr == JAHR_1 ? "-a" : "-b") + "/laeufe");
        if (antwort.statusCode() == 404) return false;
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        return ids(antwort, "id").contains((jahr == JAHR_1 ? lauf2025 : lauf2026).toString());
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
