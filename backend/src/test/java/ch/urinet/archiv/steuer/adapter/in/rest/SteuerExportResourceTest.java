package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage.Zeile;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SteuerExportResourceTest {
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject SteuerkategorienAbfrage kategorien;
    @Inject JdbcSteuerUebersicht abfrage;
    @Inject SteuerExportProtokoll protokoll;

    @Test
    void exportUndAuditNurFuerSichtbareRolle() throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        SteuerkategorienAbfrage originalKategorien = ClientProxy.unwrap(kategorien);
        JdbcSteuerUebersicht originalAbfrage = ClientProxy.unwrap(abfrage);
        SteuerExportProtokoll originalProtokoll = ClientProxy.unwrap(protokoll);
        int jahr = java.util.concurrent.ThreadLocalRandom.current().nextInt(9000, 9998);
        UUID dokument = UUID.randomUUID();
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

        }, SteuerkategorienAbfrage.class);
        UUID markierung = UUID.randomUUID();
        QuarkusMock.installMockForType(new JdbcSteuerUebersicht(null) {
            @Override
            public List<Zeile> laden(int steuerjahr, String kategorie, int offset, int limit) {
                return List.of(new Zeile(markierung, dokument, 1, LocalDate.of(2026, 1, 1), "=Testpartner", "CODE",
                        "Test", new BigDecimal("12.34"), "CHF", new BigDecimal("12.34"), new BigDecimal("12.34"),
                        true, "Teilposition"));
            }
        }, JdbcSteuerUebersicht.class);
        try {
            String pfad = "/api/v1/steuerjahre/" + jahr + "/export/";
            String inhaber = Testanmeldung.token("inhaber-urinet");
            long protokollStand;
            Instant start;
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement(
                         "select coalesce(max(id), 0), clock_timestamp() from m_urinet.zugriff_protokoll");
                 var r = s.executeQuery()) {
                if (!r.next()) {
                    throw new IllegalStateException("Startstand des Zugriffsprotokolls fehlt");
                }
                protokollStand = r.getLong(1);
                start = r.getObject(2, OffsetDateTime.class).toInstant();
            }
            for (String rolle : List.of("mitarbeiter-urinet", "treuhaender-urinet", "geschaeftsstelle-vhf-gsk")) {
                String token = Testanmeldung.token(rolle);
                given().auth().oauth2(token).get(pfad + "csv").then().statusCode(403);
                given().auth().oauth2(token).get(pfad + "xlsx").then().statusCode(403);
            }
            byte[] csv = given().auth().oauth2(inhaber).header("X-Real-Ip", "192.0.2.17")
                    .get(pfad + "csv").then().statusCode(200)
                    .extract().asByteArray();
            assertThat(new String(csv, StandardCharsets.UTF_8)).contains("'=Testpartner", "12.34", "Teilposition");
            byte[] xlsx = given().auth().oauth2(inhaber).header("X-Real-Ip", "192.0.2.17")
                    .get(pfad + "xlsx").then().statusCode(200)
                    .extract().asByteArray();
            assertThat(xlsx).startsWith((byte) 'P', (byte) 'K');
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("""
                         select details->>'grund', dokument_id, ip::text from m_urinet.zugriff_protokoll
                         where id > ? and aktion = 'EXPORTIEREN' and benutzer = ? and details->>'grund' like ?
                           and zeit >= ?
                         """)) {
                s.setLong(1, protokollStand);
                s.setString(2, Testanmeldung.sub("inhaber-urinet"));
                s.setString(3, "steuerjahr=" + jahr + ";ergebnis=%");
                s.setObject(4, OffsetDateTime.ofInstant(start, ZoneOffset.UTC));
                try (var r = s.executeQuery()) {
                    int gestartet = 0;
                    int abgeschlossen = 0;
                    List<String> auditzeilen = new ArrayList<>();
                    while (r.next()) {
                        auditzeilen.add(r.getString(1) + " ip=" + r.getString(3));
                        assertThat(r.getObject(2)).isNotNull();
                        assertThat(r.getString(3)).as("IP der Auditzeile %s", r.getString(1))
                                .isEqualTo("192.0.2.17/32");
                        assertThat(r.getString(1)).doesNotContain("Testpartner", "12.34");
                        if (r.getString(1).endsWith("GESTARTET")) {
                            gestartet++;
                        } else if (r.getString(1).endsWith("ABGESCHLOSSEN")) {
                            abgeschlossen++;
                        }
                    }
                    assertThat(gestartet).as("Auditzeilen: %s", auditzeilen).isEqualTo(2);
                    assertThat(abgeschlossen).as("Auditzeilen: %s", auditzeilen).isEqualTo(2);
                }
            }
            int fehlerjahr = jahr + 1;
            QuarkusMock.installMockForType(new JdbcSteuerUebersicht(null) {
                @Override
                public List<Zeile> laden(int steuerjahr, String kategorie, int offset, int limit) {
                    if (steuerjahr == fehlerjahr) {
                        throw new FachFehler(Fehlercode.STEUER_UEBERSICHT_ZU_GROSS);
                    }
                    throw new IllegalStateException("Synthetischer Abfragefehler");
                }
            }, JdbcSteuerUebersicht.class);
            for (String format : List.of("csv", "xlsx")) {
                given().auth().oauth2(inhaber).header("X-Real-Ip", "192.0.2.17")
                        .queryParam("kategorie", "GROSSE_KATEGORIE")
                        .get("/api/v1/steuerjahre/" + fehlerjahr + "/export/" + format).then().statusCode(413);
                given().auth().oauth2(inhaber).header("X-Real-Ip", "192.0.2.17")
                        .get("/api/v1/steuerjahre/" + (fehlerjahr + 1) + "/export/" + format).then().statusCode(500);
            }
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("""
                         select dokument_id, details->>'grund', ip::text from m_urinet.zugriff_protokoll
                         where id > ? and aktion = 'EXPORTIEREN' and benutzer = ?
                           and details->>'grund' like ? and zeit >= ?
                         order by dokument_id, details->>'grund'
                         """)) {
                for (int gesuchtesJahr : List.of(fehlerjahr, fehlerjahr + 1)) {
                    s.setLong(1, protokollStand);
                    s.setString(2, Testanmeldung.sub("inhaber-urinet"));
                    s.setString(3, "steuerjahr=" + gesuchtesJahr + ";ergebnis=%");
                    s.setObject(4, OffsetDateTime.ofInstant(start, ZoneOffset.UTC));
                    try (var r = s.executeQuery()) {
                        int anzahl = 0;
                        while (r.next()) {
                            UUID id = (UUID) r.getObject(1);
                            assertThat(id).isNotNull();
                            assertThat(r.getString(2)).endsWith("FEHLGESCHLAGEN");
                            assertThat(r.getString(3)).isEqualTo("192.0.2.17/32");
                            assertThat(r.next()).isTrue();
                            assertThat(r.getObject(1)).isEqualTo(id);
                            assertThat(r.getString(2)).endsWith("GESTARTET");
                            assertThat(r.getString(3)).isEqualTo("192.0.2.17/32");
                            anzahl++;
                        }
                        assertThat(anzahl).isEqualTo(2);
                    }
                }
            }
            QuarkusMock.installMockForType(new SteuerExportProtokoll(null) {
                @Override
                public void schreiben(UUID id, int steuerjahr, String benutzer, Optional<String> rolle,
                                      Optional<IpAdresse> ip, String ergebnis) {
                    if ("FEHLGESCHLAGEN".equals(ergebnis)) {
                        throw new IllegalStateException("Synthetischer Protokollfehler");
                    }
                }
            }, SteuerExportProtokoll.class);
            given().auth().oauth2(inhaber).header("X-Real-Ip", "192.0.2.17")
                    .get("/api/v1/steuerjahre/" + fehlerjahr + "/export/csv").then().statusCode(500);
        } finally {
            QuarkusMock.installMockForType(originalKategorien, SteuerkategorienAbfrage.class);
            QuarkusMock.installMockForType(originalAbfrage, JdbcSteuerUebersicht.class);
            QuarkusMock.installMockForType(originalProtokoll, SteuerExportProtokoll.class);
        }
    }
}
