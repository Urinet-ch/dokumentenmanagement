package ch.urinet.archiv.steuer;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.steuer.adapter.out.configuration.SteuerkategorienAbfragePlatzhalter;
import ch.urinet.archiv.steuer.adapter.out.persistence.JdbcSteuerExportAbfrage;
import ch.urinet.archiv.steuer.application.SteuerExportAbfrage;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import ch.urinet.archiv.steuer.application.SteuerkategorienAbfrage;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.junit.QuarkusMock;
import jakarta.inject.Inject;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

public class SteuerExportAuditSchritte {
    private static final String PARTNER = "SYNTHETISCHER_TESTPARTNER_594";
    private static final String BETRAG = "9876543.21";

    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;
    @Inject SteuerkategorienAbfrage kategorien;
    @Inject SteuerExportAbfrage abfrage;
    private SteuerkategorienAbfrage kategorienOriginal;
    private SteuerExportAbfrage abfrageOriginal;
    private LogMitschnitt logs;
    private int jahr;
    private Instant start;

    @Angenommen("ein synthetischer Steuerexport für den angemeldeten Inhaber ist vorbereitet")
    public void vorbereiten() throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) {
                provisionierung.anlegen("urinet", null, null);
            }
        }
        kategorienOriginal = ClientProxy.unwrap(kategorien);
        abfrageOriginal = ClientProxy.unwrap(abfrage);
        jahr = java.util.concurrent.ThreadLocalRandom.current().nextInt(9000, 9999);
        QuarkusMock.installMockForType(new SteuerkategorienAbfragePlatzhalter() {
            @Override
            public boolean steuerfunktionAktiv() {
                return true;
            }
        }, SteuerkategorienAbfrage.class);
        QuarkusMock.installMockForType(new JdbcSteuerExportAbfrage(null) {
            @Override
            public List<SteuerExportZeile> laden(int j, String k) {
                return List.of(new SteuerExportZeile(j, "CODE", "Test", LocalDate.of(2026, 1, 1), PARTNER,
                        new BigDecimal(BETRAG), "CHF", "BESTAETIGT", UUID.randomUUID(), true, "Teilposition"));
            }
        }, SteuerExportAbfrage.class);
        logs = LogMitschnitt.starten();
    }

    @Wenn("der Inhaber den Steuerexport als CSV herunterlädt")
    public void herunterladen() {
        start = Instant.now();
        given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                .get("/api/v1/steuerjahre/" + jahr + "/export/csv").then().statusCode(200);
    }

    @Dann("hält das Zugriffsprotokoll Benutzer, Zeitpunkt, Jahr und Ergebnis ohne Beleginhalt fest")
    public void protokollPruefen() throws Exception {
        List<String> ergebnisse = new ArrayList<>();
        List<UUID> kennungen = new ArrayList<>();
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("""
                     select benutzer, zeit, details->>'grund', dokument_id, details::text
                     from m_urinet.zugriff_protokoll
                     where aktion = 'EXPORTIEREN' and details->>'grund' like ? and zeit >= ?
                     """)) {
            s.setString(1, "steuerjahr=" + jahr + ";ergebnis=%");
            s.setObject(2, java.time.OffsetDateTime.ofInstant(start, java.time.ZoneOffset.UTC));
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

    @After("@spec-11 and @req-5.4")
    public void aufraeumen() {
        if (logs != null) {
            logs.close();
        }
        if (kategorienOriginal != null) {
            QuarkusMock.installMockForType(kategorienOriginal, SteuerkategorienAbfrage.class);
        }
        if (abfrageOriginal != null) {
            QuarkusMock.installMockForType(abfrageOriginal, SteuerExportAbfrage.class);
        }
    }
}
