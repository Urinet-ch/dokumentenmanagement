package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.konfiguration.adapter.out.configuration.SteuerkategorienAbfrageKonfiguration;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.application.SteuerMappeProtokoll;
import ch.urinet.archiv.steuer.application.SteuerMappeRepository;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SteuerMappeProtokollRollbackTest {
    @Inject AgroalDataSource datenbank;
    @Inject MandantProvisionierung provisionierung;
    @Inject SteuerMappeProtokoll protokoll;
    @Inject SteuerkategorienAbfrageKonfiguration kategorien;

    @Test
    void protokollfehlerRolltMappenauftragZurueck() throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        int jahr;
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("""
                     select jahr from generate_series(9000, 9999) jahr
                     where not exists (select 1 from m_urinet.steuer_mappe where steuerjahr = jahr)
                     order by jahr limit 1
                     """);
             var r = s.executeQuery()) {
            assertThat(r.next()).isTrue();
            jahr = r.getInt(1);
        }

        SteuerMappeProtokoll original = ClientProxy.unwrap(protokoll);
        SteuerkategorienAbfrageKonfiguration originaleKategorien = ClientProxy.unwrap(kategorien);
        QuarkusMock.installMockForType(new SteuerkategorienAbfrageKonfiguration(null) {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }
        }, SteuerkategorienAbfrageKonfiguration.class);
        QuarkusMock.installMockForType(new SteuerMappeProtokoll(null) {
            @Override
            public void schreiben(Benutzer benutzer, int steuerjahr, UUID mappe, ProtokollAktion aktion, String vorgang,
                                  List<SteuerMappeRepository.Quelle> quellen, Optional<IpAdresse> ip) {
                throw new IllegalStateException("synthetischer Protokollfehler");
            }
        }, SteuerMappeProtokoll.class);
        try {
            given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .post("/api/v1/steuerjahre/" + jahr + "/mappen").then().statusCode(500);
        } finally {
            QuarkusMock.installMockForType(original, SteuerMappeProtokoll.class);
            QuarkusMock.installMockForType(originaleKategorien, SteuerkategorienAbfrageKonfiguration.class);
        }
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "select count(*) from m_urinet.steuer_mappe where steuerjahr = ?")) {
            s.setInt(1, jahr);
            try (var r = s.executeQuery()) {
                assertThat(r.next()).isTrue();
                assertThat(r.getInt(1)).isZero();
            }
        }
    }
}
