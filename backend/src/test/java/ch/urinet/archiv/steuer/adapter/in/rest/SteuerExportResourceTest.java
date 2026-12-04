package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.steuer.application.SteuerExportAbfrage;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import ch.urinet.archiv.steuer.adapter.out.configuration.SteuerkategorienAbfragePlatzhalter;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerExportAbfrage;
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
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SteuerExportResourceTest {
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject SteuerkategorienAbfrage kategorien;
    @Inject SteuerExportAbfrage abfrage;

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
        SteuerExportAbfrage originalAbfrage = ClientProxy.unwrap(abfrage);
        int jahr = java.util.concurrent.ThreadLocalRandom.current().nextInt(9000, 9999);
        UUID dokument = UUID.randomUUID();
        QuarkusMock.installMockForType(new SteuerkategorienAbfragePlatzhalter() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }

        }, SteuerkategorienAbfrage.class);
        QuarkusMock.installMockForType(new JdbcSteuerExportAbfrage(null) {
            @Override
            public List<SteuerExportZeile> laden(int j, String k) {
                return List.of(new SteuerExportZeile(j, "CODE", "Test", LocalDate.of(2026, 1, 1), "=Testpartner",
                        new BigDecimal("12.34"), "CHF", "BESTAETIGT", dokument, true, "Teilposition"));
            }
        }, SteuerExportAbfrage.class);
        try {
            String pfad = "/api/v1/steuerjahre/" + jahr + "/export/";
            String inhaber = Testanmeldung.token("inhaber-urinet");
            String treuhaender = Testanmeldung.token("treuhaender-urinet");
            given().auth().oauth2(treuhaender).get(pfad + "csv").then().statusCode(403);
            byte[] csv = given().auth().oauth2(inhaber).get(pfad + "csv").then().statusCode(200)
                    .extract().asByteArray();
            assertThat(new String(csv, StandardCharsets.UTF_8)).contains("'=Testpartner", "12.34", "Teilposition");
            byte[] xlsx = given().auth().oauth2(inhaber).get(pfad + "xlsx").then().statusCode(200)
                    .extract().asByteArray();
            assertThat(xlsx).startsWith((byte) 'P', (byte) 'K');
            try (Connection c = datenbank.getConnection();
                 PreparedStatement s = c.prepareStatement("""
                         select details->>'grund', dokument_id from m_urinet.zugriff_protokoll
                         where aktion = 'EXPORTIEREN' and details->>'grund' like ?
                         """)) {
                s.setString(1, "steuerjahr=" + jahr + ";ergebnis=%");
                try (var r = s.executeQuery()) {
                    int gestartet = 0;
                    int abgeschlossen = 0;
                    while (r.next()) {
                        assertThat(r.getObject(2)).isNotNull();
                        assertThat(r.getString(1)).doesNotContain("Testpartner", "12.34");
                        if (r.getString(1).endsWith("GESTARTET")) {
                            gestartet++;
                        } else if (r.getString(1).endsWith("ABGESCHLOSSEN")) {
                            abgeschlossen++;
                        }
                    }
                    assertThat(gestartet).isEqualTo(2);
                    assertThat(abgeschlossen).isEqualTo(2);
                }
            }
        } finally {
            QuarkusMock.installMockForType(originalKategorien, SteuerkategorienAbfrage.class);
            QuarkusMock.installMockForType(originalAbfrage, SteuerExportAbfrage.class);
        }
    }
}
