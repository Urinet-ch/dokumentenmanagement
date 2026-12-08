package ch.urinet.archiv.steuer;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage.Zeile;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

public class SteuerExportAuditSchritte {
    private static final String PARTNER = "SYNTHETISCHER_TESTPARTNER_594";
    private static final String BETRAG = "9876543.21";

    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;
    @Inject SteuerkategorienAbfrage kategorien;
    @Inject JdbcSteuerUebersicht abfrage;
    private SteuerkategorienAbfrage kategorienOriginal;
    private JdbcSteuerUebersicht abfrageOriginal;
    private LogMitschnitt logs;
    private int jahr;
    private long protokollStand;
    private Instant start;
    private Response exportAntwort;
    private byte[] exportInhalt;

    @Angenommen("ein synthetischer Steuerexport für den angemeldeten Inhaber ist vorbereitet")
    public void vorbereiten() throws Exception {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        kategorienOriginal = ClientProxy.unwrap(kategorien);
        abfrageOriginal = ClientProxy.unwrap(abfrage);
        jahr = java.util.concurrent.ThreadLocalRandom.current().nextInt(9000, 9999);
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }
        }, SteuerkategorienAbfrage.class);
        QuarkusMock.installMockForType(new JdbcSteuerUebersicht(null) {
            @Override
            public List<Zeile> laden(int steuerjahr, String kategorie, int offset, int limit) {
                return List.of(new Zeile(UUID.randomUUID(), UUID.randomUUID(), 1,
                        LocalDate.of(2026, 1, 1), PARTNER, "CODE", "Test", new BigDecimal(BETRAG), "CHF",
                        new BigDecimal(BETRAG), new BigDecimal(BETRAG), true, "Teilposition"));
            }
        }, JdbcSteuerUebersicht.class);
        logs = LogMitschnitt.starten();
    }

    @Wenn("der Inhaber den Steuerexport als CSV herunterlädt")
    public void herunterladen() throws Exception {
        // Protokollzeit und Startstand aus PostgreSQL vermeiden Host-DB-Uhrversatz und alte append-only Einträge.
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement s = c.prepareStatement(
                     "select coalesce(max(id), 0), clock_timestamp() from m_urinet.zugriff_protokoll");
             var r = s.executeQuery()) {
            if (!r.next()) {
                throw new IllegalStateException("Startstand des Zugriffsprotokolls fehlt");
            }
            protokollStand = r.getLong(1);
            start = r.getObject(2, OffsetDateTime.class).toInstant();
        }
        exportAntwort = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv");
        exportInhalt = exportAntwort.then().statusCode(200).extract().asByteArray();
    }

    @Dann("enthält der Download nur den Tabelleninhalt und keinen gespeicherten Exportlink")
    public void direkterDownload() {
        assertThat(exportAntwort.getHeader("Location")).isNull();
        assertThat(exportAntwort.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(new String(exportInhalt, StandardCharsets.UTF_8)).contains(PARTNER, BETRAG)
                .doesNotContain("exportId", "http://", "https://");
    }

    @Dann("der Dateiname enthält weder Partner- noch Personendaten")
    public void dateinameOhnePersonendaten() {
        assertThat(exportAntwort.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"steuerunterlagen-" + jahr + ".csv\"")
                .doesNotContain(PARTNER, "inhaber");
    }

    @Dann("hält das Zugriffsprotokoll Benutzer, Zeitpunkt, Jahr und Ergebnis ohne Beleginhalt fest")
    public void protokollPruefen() throws Exception {
        List<String> ergebnisse = new ArrayList<>();
        List<UUID> kennungen = new ArrayList<>();
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement s = c.prepareStatement("""
                     select benutzer, zeit, details->>'grund', dokument_id, details::text
                     from m_urinet.zugriff_protokoll
                     where id > ? and aktion = 'EXPORTIEREN' and details->>'grund' like ? and zeit >= ?
                     """)) {
            s.setLong(1, protokollStand);
            s.setString(2, "steuerjahr=" + jahr + ";ergebnis=%");
            s.setObject(3, OffsetDateTime.ofInstant(start, java.time.ZoneOffset.UTC));
            try (var r = s.executeQuery()) {
                while (r.next()) {
                    assertThat(r.getString(1)).isEqualTo(Testanmeldung.sub("inhaber-urinet"));
                    assertThat(r.getTimestamp(2).toInstant()).isAfterOrEqualTo(start);
                    assertThat(r.getString(5)).doesNotContain(PARTNER, BETRAG);
                    ergebnisse.add(r.getString(3));
                    kennungen.add(r.getObject(4, UUID.class));
                }
            }
        }
        assertThat(ergebnisse).containsExactlyInAnyOrder("steuerjahr=" + jahr + ";ergebnis=GESTARTET",
                "steuerjahr=" + jahr + ";ergebnis=ABGESCHLOSSEN");
        assertThat(kennungen).hasSize(2).doesNotContainNull().allMatch(id -> id.equals(kennungen.getFirst()));
        assertThat(logs.volltext()).doesNotContain(PARTNER, BETRAG);
    }

    @After("@infra-steuer-export-testaufraeumen")
    public void aufraeumen() {
        assertAll("Steuerexport zurücksetzen",
                () -> { if (logs != null) logs.close(); },
                () -> {
                    if (kategorienOriginal != null) {
                        QuarkusMock.installMockForType(kategorienOriginal, SteuerkategorienAbfrage.class);
                    }
                },
                () -> {
                    if (abfrageOriginal != null) {
                        QuarkusMock.installMockForType(abfrageOriginal, JdbcSteuerUebersicht.class);
                    }
                });
    }
}
