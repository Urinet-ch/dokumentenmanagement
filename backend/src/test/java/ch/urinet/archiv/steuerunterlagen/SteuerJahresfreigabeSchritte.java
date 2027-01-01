package ch.urinet.archiv.steuerunterlagen;

import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import io.restassured.response.Response;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

/** REST- und Mandantentrennungs-Gegenproben für Jahresfreigaben mit synthetischen Identitäten. */
public class SteuerJahresfreigabeSchritte {

    private static final String PFAD = "/api/v1/steuer/jahresfreigaben";

    private record Testfreigabe(String inhaber, int jahr, String treuhaenderId) {
    }

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    IdentitaetsDienst identitaet;

    private String treuhaenderId;
    private Response antwort;
    private final List<Testfreigabe> angelegteFreigaben = new ArrayList<>();
    private boolean treuhaenderGesperrt;
    private long protokollStand;
    private long urinet2024FreigabenVorher;
    private long vhfGsk2024FreigabenVorher;

    @Angenommen("eine synthetische Jahresfreigabe für das Jahr {int}")
    public void synthetischeFreigabe(int jahr) throws SQLException {
        assertThat(jahr).isBetween(1, 9999);
        treuhaenderId = Testanmeldung.sub("treuhaender-urinet");
        urinet2024FreigabenVorher = anzahl(new MandantCode("urinet"), 2024);
        vhfGsk2024FreigabenVorher = anzahl(new MandantCode("vhf-gsk"), 2024);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select coalesce(max(id), 0) from m_urinet.zugriff_protokoll");
             ResultSet zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            protokollStand = zeile.getLong(1);
        }
    }

    @Angenommen("eine unbekannte Treuhänder-Kennung")
    public void unbekannteKennung() {
        treuhaenderId = "unbekannt-" + UUID.randomUUID();
    }

    @Angenommen("die Benutzerkennung von «{word}» als Freigabeziel")
    public void benutzerkennungAlsZiel(String benutzer) {
        treuhaenderId = Testanmeldung.sub(benutzer);
    }

    @Angenommen("der synthetische Treuhänder aus «{word}» ist das Freigabeziel")
    public void treuhaenderAusMandant(String mandant) {
        treuhaenderId = switch (mandant) {
            case "urinet" -> Testanmeldung.sub("treuhaender-urinet");
            case "vhf-gsk" -> Testanmeldung.sub("treuhaender-vhf-gsk");
            default -> throw new IllegalArgumentException("Unbekannter Testmandant");
        };
    }

    @Wenn("«{word}» das Jahr {int} für den synthetischen Treuhänder freigibt")
    public void freigeben(String benutzer, int jahr) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .contentType("application/json")
                .body("{\"jahr\":" + jahr + ",\"treuhaenderId\":\"" + treuhaenderId + "\"}")
                .post(PFAD);
        if (antwort.statusCode() == 204 && istInhaber(benutzer)) {
            Testfreigabe angelegt = new Testfreigabe(benutzer, jahr, treuhaenderId);
            if (!angelegteFreigaben.contains(angelegt)) {
                angelegteFreigaben.add(angelegt);
            }
        }
    }

    @Wenn("«{word}» die Jahresfreigabe für das Jahr {int} widerruft")
    public void widerrufen(String benutzer, int jahr) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer))
                .post(PFAD + "/" + jahr + "/" + treuhaenderId + "/widerrufen");
        if (antwort.statusCode() == 204 && istInhaber(benutzer)) {
            angelegteFreigaben.remove(new Testfreigabe(benutzer, jahr, treuhaenderId));
        }
    }

    @Wenn("«{word}» die aktiven Jahresfreigaben abfragt")
    public void aktiveFreigabenAbfragen(String benutzer) {
        antwort = given().auth().oauth2(Testanmeldung.token(benutzer)).get(PFAD);
    }

    @Wenn("ohne Anmeldung die aktiven Jahresfreigaben abgefragt werden")
    public void aktiveFreigabenOhneAnmeldungAbfragen() {
        antwort = given().get(PFAD);
    }

    @Wenn("der synthetische Treuhänder im Identitätsdienst gesperrt wird")
    public void treuhaenderSperren() {
        identitaet.aktivieren("urinet", treuhaenderId, false);
        treuhaenderGesperrt = true;
        assertThat(identitaet.benutzerLesen("urinet", treuhaenderId).aktiv()).isFalse();
    }

    @Wenn("der synthetische Treuhänder wieder aktiviert wird")
    public void treuhaenderAktivieren() {
        identitaet.aktivieren("urinet", treuhaenderId, true);
        treuhaenderGesperrt = false;
        assertThat(identitaet.benutzerLesen("urinet", treuhaenderId).aktiv()).isTrue();
    }

    @Wenn("der synthetische Treuhänder seine Treuhänderrolle verliert")
    public void treuhaenderRolleEntfernen() {
        identitaet.rolleSetzen("urinet", treuhaenderId, Rolle.MITARBEITER);
        assertThat(identitaet.benutzerLesen("urinet", treuhaenderId).rollen())
                .doesNotContain(Rolle.TREUHAENDER);
    }

    @Dann("antwortet die Jahresfreigabe mit HTTP {int}")
    public void statusPruefen(int status) {
        assertThat(antwort).isNotNull();
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(status);
    }

    @Dann("enthält die Antwort die aktive Freigabe für das Jahr {int}")
    public void aktiveFreigabePruefen(int jahr) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Map<String, Object>> zeilen = antwort.jsonPath().getList("$");
        List<Map<String, Object>> treffer = zeilen.stream()
                .filter(zeile -> treuhaenderId.equals(zeile.get("treuhaenderId"))
                        && Integer.valueOf(jahr).equals(zeile.get("jahr")))
                .toList();
        assertThat(treffer).hasSize(1);
        assertThat(treffer.getFirst().get("freigegebenAm")).isNotNull();
    }

    @Dann("enthält die Antwort keine aktive Freigabe für das Jahr {int}")
    public void aktiveFreigabeFehlt(int jahr) {
        assertThat(antwort.statusCode()).as(antwort.asString()).isEqualTo(200);
        List<Map<String, Object>> zeilen = antwort.jsonPath().getList("$");
        assertThat(zeilen).noneMatch(zeile -> treuhaenderId.equals(zeile.get("treuhaenderId"))
                && Integer.valueOf(jahr).equals(zeile.get("jahr")));
    }

    @Dann("liegt diese Jahresfreigabe ausschliesslich im eigenen Mandantenschema")
    public void mandantenschemaPruefen() throws SQLException {
        MandantCode code = new MandantCode("urinet");
        assertThat(anzahl(code, 2025)).isPositive();
        String andererMandant = code.wert().equals("urinet") ? "vhf-gsk" : "urinet";
        assertThat(anzahl(new MandantCode(andererMandant), 2025)).isZero();
    }

    @Dann("bleibt die Jahresfreigabe im Jahr {int} je Mandant getrennt")
    public void freigabeJeMandantGetrennt(int jahr) throws SQLException {
        MandantCode urinet = new MandantCode("urinet");
        MandantCode vhfGsk = new MandantCode("vhf-gsk");
        assertThat(anzahl(urinet, 2025)).isPositive();
        assertThat(letzteFreigabeAktiv(urinet, 2025)).isTrue();
        assertThat(anzahl(urinet, jahr)).isEqualTo(urinet2024FreigabenVorher);
        assertThat(anzahl(vhfGsk, 2025)).isZero();
        assertThat(anzahl(vhfGsk, jahr)).isEqualTo(vhfGsk2024FreigabenVorher + 1);
        assertThat(letzteFreigabeAktiv(vhfGsk, jahr)).isFalse();
    }

    @Dann("Freigabe und Widerruf stehen im Zugriffsprotokoll")
    public void freigabeUndWiderrufProtokolliert() throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("""
                     select count(*) from m_urinet.zugriff_protokoll
                     where id > ? and aktion = 'AENDERN' and benutzer = ?
                     """)) {
            abfrage.setLong(1, protokollStand);
            abfrage.setString(2, Testanmeldung.sub("inhaber-urinet"));
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getLong(1)).isEqualTo(2);
            }
        }
    }

    @After
    public void testfreigabeWiderrufen() {
        assertAll("Jahresfreigabe zurücksetzen",
                () -> {
                    if (treuhaenderGesperrt) treuhaenderAktivieren();
                },
                () -> {
                    for (Testfreigabe freigabe : List.copyOf(angelegteFreigaben)) {
                        Response widerruf = given().auth().oauth2(Testanmeldung.token(freigabe.inhaber()))
                                .post(PFAD + "/" + freigabe.jahr() + "/" + freigabe.treuhaenderId() + "/widerrufen");
                        assertThat(widerruf.statusCode()).as(widerruf.asString()).isEqualTo(204);
                    }
                    angelegteFreigaben.clear();
                },
                () -> {
                    if (treuhaenderId != null) fremdeWiderrufszeileLoeschen(2024);
                });
    }

    private static boolean istInhaber(String benutzer) {
        return benutzer.startsWith("inhaber-");
    }

    // Die Tabelle ist append-only; nur die Testzeile im fremden Mandanten wird mit abgeschaltetem Trigger entfernt.
    private void fremdeWiderrufszeileLoeschen(int jahr) {
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (var anweisung = verbindung.createStatement()) {
                anweisung.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from m_vhf_gsk.steuer_jahresfreigabe where jahr = ? and treuhaender_id = ?")) {
                    loeschen.setInt(1, jahr);
                    loeschen.setString(2, treuhaenderId);
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Testdaten konnten nicht bereinigt werden", e);
        }
    }

    private long anzahl(MandantCode mandant, int jahr) throws SQLException {
        String sql = "select count(*) from " + mandant.schema()
                + ".steuer_jahresfreigabe where mandant = ? and jahr = ? and treuhaender_id = ?";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setString(1, mandant.wert());
            abfrage.setInt(2, jahr);
            abfrage.setString(3, treuhaenderId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Zählabfrage lieferte keine Zeile");
                }
                return zeile.getLong(1);
            }
        }
    }

    private boolean letzteFreigabeAktiv(MandantCode mandant, int jahr) throws SQLException {
        String sql = "select widerrufen_am from " + mandant.schema()
                + ".steuer_jahresfreigabe where jahr = ? and treuhaender_id = ? order by id desc limit 1";
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setInt(1, jahr);
            abfrage.setString(2, treuhaenderId);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Jahresfreigabe fehlt im Mandantenschema");
                }
                return zeile.getTimestamp(1) == null;
            }
        }
    }
}
