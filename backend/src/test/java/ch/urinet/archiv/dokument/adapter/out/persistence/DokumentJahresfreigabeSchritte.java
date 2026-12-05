package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import io.agroal.api.AgroalDataSource;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** PostgreSQL-Gegenproben für alle allgemeinen Dokumentzugriffssichten im Privatmandanten. */
public class DokumentJahresfreigabeSchritte {

    private static final String TREUHAENDER = "synthetischer-treuhaender";

    @Inject
    Instance<AgroalDataSource> datenbank;

    private String schema;
    private UUID dokument2025;
    private UUID dokument2026;

    @Angenommen("eine private Dokument-Jahresfreigabe-Prüfung mit synthetischen Daten ist vorbereitet")
    public void vorbereiten() throws SQLException {
        schema = "test_i916_" + UUID.randomUUID().toString().replace("-", "");
        dokument2025 = UUID.randomUUID();
        dokument2026 = UUID.randomUUID();
        try (Connection verbindung = datenbank.get().getConnection(); Statement sql = verbindung.createStatement()) {
            sql.execute("create schema " + schema);
            sql.execute("set search_path to " + schema);
            sql.execute("create table dokument (id uuid primary key, status text, bestaetigt timestamptz, "
                    + "erstellt_von text, vertraulichkeit text, person_benutzer text)");
            sql.execute("create table konfiguration_version (version int primary key, inhalt jsonb not null)");
            sql.execute("create table steuer_markierung (id uuid primary key, dokument_id uuid not null)");
            sql.execute("create table steuer_markierung_version (markierung_id uuid, version int, steuerjahr int, "
                    + "status text)");
            sql.execute("create table steuer_jahresfreigabe (id bigserial primary key, jahr int, "
                    + "treuhaender_id text, widerrufen_am timestamptz)");
            sql.execute("create table wissensquelle_markierung (dokument_id uuid, beendet_am timestamptz)");
            sql.execute("create table dokument_datei (dokument_id uuid, rolle text, nr int, status text, "
                    + "s3_version text)");
            sql.execute("""
                    insert into konfiguration_version values
                        (1, '{"steuer":{"mandantenart":"PRIVAT"}}')
                    """);
            dokumentAnlegen(sql, dokument2025, 2025);
            dokumentAnlegen(sql, dokument2026, 2026);
        }
    }

    @Wenn("der Inhaber das Jahr {int} freigibt")
    public void freigeben(int jahr) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement sql = verbindung.prepareStatement(
                     "insert into " + schema + ".steuer_jahresfreigabe (jahr, treuhaender_id) values (?, ?)")) {
            sql.setInt(1, jahr);
            sql.setString(2, TREUHAENDER);
            sql.executeUpdate();
        }
    }

    @Wenn("der Inhaber das Jahr {int} widerruft")
    public void widerrufen(int jahr) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement sql = verbindung.prepareStatement(
                     "insert into " + schema + ".steuer_jahresfreigabe "
                             + "(jahr, treuhaender_id, widerrufen_am) values (?, ?, now())")) {
            sql.setInt(1, jahr);
            sql.setString(2, TREUHAENDER);
            sql.executeUpdate();
        }
    }

    @Dann("sieht der Treuhänder bei den allgemeinen Dokumentzugriffen:")
    public void zugriffePruefen(DataTable tabelle) throws SQLException {
        for (Map<String, String> zeile : tabelle.asMaps()) {
            int jahr = Integer.parseInt(zeile.get("jahr"));
            boolean erwartet = "ja".equals(zeile.get("sichtbar"));
            UUID id = jahr == 2025 ? dokument2025 : dokument2026;
            assertThat(sichtbar(zeile.get("zugriff"), id, zeile.get("benutzer")))
                    .as("%s für Jahr %s", zeile.get("zugriff"), jahr).isEqualTo(erwartet);
        }
    }

    @After("@req-2.32")
    public void aufraeumen() throws SQLException {
        if (schema != null) {
            try (Connection verbindung = datenbank.get().getConnection(); Statement sql = verbindung.createStatement()) {
                sql.execute("drop schema " + schema + " cascade");
            }
        }
    }

    private void dokumentAnlegen(Statement sql, UUID id, int jahr) throws SQLException {
        sql.execute("insert into dokument values ('" + id + "', 'ARCHIVIERT', now(), 'synthetisch', 'NORMAL', null)");
        UUID markierung = UUID.randomUUID();
        sql.execute("insert into steuer_markierung values ('" + markierung + "', '" + id + "')");
        sql.execute("insert into steuer_markierung_version values ('" + markierung
                + "', 1, " + jahr + ", 'BESTAETIGT')");
        sql.execute("insert into wissensquelle_markierung values ('" + id + "', null)");
        sql.execute("insert into dokument_datei values ('" + id + "', 'ORIGINAL', 1, 'AKTIV', 'synthetisch')");
    }

    private boolean sichtbar(String zugriff, UUID id, String treuhaenderId) throws SQLException {
        Sichtregel regel = Sichtregel.fuer(new Benutzer(treuhaenderId, Rolle.TREUHAENDER));
        String filter = VertraulichkeitFilter.sql(regel, "d").bedingung()
                .replace(":jahresfreigabeBenutzer", "?");
        String quelle = switch (zugriff) {
            case "direkt" -> "select count(*) from dokument d where d.id = '" + id + "' and " + filter;
            case "liste" -> "select count(*) from dokument d where d.id = '" + id
                    + "' and d.status = 'ARCHIVIERT' and " + filter;
            case "suche_zaehler" -> "select count(*) from dokument d where d.id = '" + id + "' and " + filter;
            case "wissensquelle" -> "select count(*) from dokument d join wissensquelle_markierung m "
                    + "on m.dokument_id = d.id where d.id = '" + id + "' and m.beendet_am is null and " + filter;
            case "datei" -> "select count(*) from dokument d join dokument_datei f on f.dokument_id = d.id "
                    + "where d.id = '" + id + "' and f.status = 'AKTIV' and f.s3_version is not null and " + filter;
            default -> throw new IllegalArgumentException("Unbekannter Zugriff: " + zugriff);
        };
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement sql = verbindung.prepareStatement("set search_path to " + schema)) {
            sql.execute();
            try (PreparedStatement abfrage = verbindung.prepareStatement(quelle)) {
                abfrage.setString(1, treuhaenderId);
                try (ResultSet ergebnis = abfrage.executeQuery()) {
                    if (!ergebnis.next()) {
                        throw new IllegalStateException("Zugriffsabfrage lieferte keine Zeile");
                    }
                    return ergebnis.getLong(1) > 0;
                }
            }
        }
    }
}
