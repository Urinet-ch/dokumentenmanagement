package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class PanacheKlassifizierungTest {

    private static final AtomicInteger DATEI_NUMMER = new AtomicInteger();
    private final List<UUID> urinetDokumente = new ArrayList<>();
    private final List<UUID> vhfDokumente = new ArrayList<>();

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    PanacheKlassifizierung klassifizierung;

    @BeforeEach
    void mandantenSicherstellen() throws SQLException {
        for (String code : List.of("urinet", "vhf-gsk")) {
            try (Connection verbindung = datenbank.getConnection();
                 PreparedStatement abfrage = verbindung.prepareStatement(
                         "select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, code);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(code, null, null);
                    }
                }
            }
        }
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        auftraegeLoeschen("urinet", urinetDokumente);
        auftraegeLoeschen("vhf-gsk", vhfDokumente);
        sperrenLoeschen("urinet", urinetDokumente);
        sperrenLoeschen("vhf-gsk", vhfDokumente);
        Testdokumente.loeschen(datenbank, "urinet", urinetDokumente);
        Testdokumente.loeschen(datenbank, "vhf-gsk", vhfDokumente);
    }

    @Test
    void abholungIstMandantengebundenLiefertQrWerteUndNieDasOriginal() throws Exception {
        UUID urinet = dokumentAnlegen("urinet", "application/pdf");
        UUID vhf = dokumentAnlegen("vhf-gsk", "application/pdf");

        List<Abholung> urinetAbholung = abholen("urinet", "urinet-token");
        assertThat(urinetAbholung).extracting(Abholung::dokumentId).containsExactly(urinet);
        assertThat(urinetAbholung.getFirst().qrDaten())
                .contains("qr", "CH9300762011623852957", "Testfirma AG");

        assertThat(imMandant("vhf-gsk", () -> klassifizierung.sperreLaden(
                "urinet-token", urinetAbholung.getFirst().sperre(), true))).isEmpty();
        assertThat(abholen("vhf-gsk", "vhf-token")).extracting(Abholung::dokumentId).containsExactly(vhf);
    }

    @Test
    void abgelaufeneSperreWirdNeuErteiltAberNieVerlaengert() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        UUID abgelaufeneSperre = sperreAnlegen("urinet", dokument, "alt", "OFFEN", -20, -10);

        List<Abholung> abgeholt = abholen("urinet", "neu");

        assertThat(abgeholt).hasSize(1);
        assertThat(abgeholt.getFirst().sperre()).isNotEqualTo(abgelaufeneSperre);
        assertThat(sperrRest("urinet", abgeholt.getFirst().sperre()))
                .isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10));
        assertThat(sperrStatus("urinet", abgelaufeneSperre)).isEqualTo("ABGELAUFEN");
    }

    @Test
    void dritteAbgelaufeneSperreEntferntDokumentAusDerAbholung() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dokument, "alt-" + i, "ABGELAUFEN", -20, -10);
        }

        assertThat(abholen("urinet", "token")).isEmpty();
    }

    @Test
    void dritterAblaufZeigtDenHinweisAuchVorDerNaechstenAbholung() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        sperreAnlegen("urinet", dokument, "alt-eins", "ABGELAUFEN", -20, -10);
        sperreAnlegen("urinet", dokument, "alt-zwei", "ABGELAUFEN", -20, -10);
        sperreAnlegen("urinet", dokument, "alt-drei", "OFFEN", -20, -10);

        assertThat(imMandant("urinet", () -> klassifizierung.gescheiterte(List.of(dokument))))
                .containsExactly(dokument);
    }

    @Test
    void statusDerLokalenKlassifizierungIstMandantengebunden() throws Exception {
        UUID wartet = dokumentAnlegen("urinet", "application/pdf");
        UUID ohneErgebnis = dokumentAnlegen("urinet", "application/pdf");
        UUID onlineAngefordert = dokumentAnlegen("urinet", "application/pdf");
        UUID lokalVorbereitet = dokumentAnlegen("urinet", "application/pdf");
        UUID fremderMandant = dokumentAnlegen("vhf-gsk", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", ohneErgebnis, "fehlversuch-" + i, "ABGELAUFEN", -20, -10);
        }
        onlineAnfordern("urinet", onlineAngefordert);
        lokalenVorschlagSetzen("urinet", lokalVorbereitet);

        assertThat(zustaende("urinet", List.of(wartet, ohneErgebnis, onlineAngefordert, lokalVorbereitet,
                fremderMandant)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        wartet, Klassifizierungszustand.WARTET,
                        ohneErgebnis, Klassifizierungszustand.OHNE_ERGEBNIS,
                        onlineAngefordert, Klassifizierungszustand.ONLINE_ANGEFORDERT,
                        lokalVorbereitet, Klassifizierungszustand.LOKAL_VORBEREITET));
        assertThat(zustaende("vhf-gsk", List.of(wartet, fremderMandant)))
                .containsExactly(Map.entry(fremderMandant, Klassifizierungszustand.WARTET));
    }

    @Test
    void zustandBeruecksichtigtOffeneSperrenVersuchsgrenzeUndNachbearbeiteteVorschlaege() throws Exception {
        UUID gueltigeSperre = dokumentAnlegen("urinet", "application/pdf");
        UUID abgelaufeneSperre = dokumentAnlegen("urinet", "application/pdf");
        UUID dritterVersuch = dokumentAnlegen("urinet", "application/pdf");
        UUID nachbearbeitet = dokumentAnlegen("urinet", "application/pdf");
        UUID onlineDanach = dokumentAnlegen("urinet", "application/pdf");

        sperreAnlegen("urinet", gueltigeSperre, "aktiv", "OFFEN", 0, 10);
        sperreAnlegen("urinet", abgelaufeneSperre, "fehlversuch-eins", "ABGELAUFEN", -20, -10);
        sperreAnlegen("urinet", abgelaufeneSperre, "abgelaufen-offen", "OFFEN", -20, -1);
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dritterVersuch, "fehlversuch-" + i, "ABGELAUFEN", -20, -10);
        }
        lokalenVorschlagSetzen("urinet", nachbearbeitet);
        onlineAnfordern("urinet", onlineDanach);
        vorschlagSetzen("urinet", onlineDanach);

        assertThat(zustaende("urinet", List.of(gueltigeSperre, abgelaufeneSperre, dritterVersuch,
                nachbearbeitet, onlineDanach)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        gueltigeSperre, Klassifizierungszustand.WARTET,
                        abgelaufeneSperre, Klassifizierungszustand.WARTET,
                        dritterVersuch, Klassifizierungszustand.OHNE_ERGEBNIS,
                        nachbearbeitet, Klassifizierungszustand.LOKAL_VORBEREITET,
                        onlineDanach, Klassifizierungszustand.ONLINE_ANGEFORDERT));
    }

    @Test
    void gleichzeitigeAbholungenErhaltenVerschiedeneDokumenteUndMaximalFuenfJeLauf() throws Exception {
        for (int i = 0; i < 8; i++) {
            dokumentAnlegen("urinet", "application/pdf");
        }

        var erste = CompletableFuture.supplyAsync(() -> abholen("urinet", "token-eins"));
        var zweite = CompletableFuture.supplyAsync(() -> abholen("urinet", "token-zwei"));
        List<Abholung> alle = new ArrayList<>(erste.get(30, TimeUnit.SECONDS));
        alle.addAll(zweite.get(30, TimeUnit.SECONDS));

        assertThat(alle).hasSize(8);
        assertThat(alle).extracting(Abholung::dokumentId).doesNotHaveDuplicates();
        assertThat(alle).extracting(Abholung::dokumentId).containsExactlyInAnyOrderElementsOf(urinetDokumente);
    }

    @Test
    void gleichzeitigGesperrtesDokumentWirdUebersprungenStattAmTeilindexZuScheitern() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        UUID fremd = sperreAnlegen("urinet", dokument, "andere-abholung", "ABGELAUFEN", -20, -10);
        String schema = new MandantCode("urinet").schema();
        try (Connection andere = datenbank.getConnection()) {
            // Die andere Abholung öffnet ihre Sperre, ohne das Dokument zu sperren (keine Änderung am Fremdschlüssel),
            // und committet erst, nachdem diese Abholung ihren Schnappschuss genommen hat.
            andere.setAutoCommit(false);
            try (PreparedStatement oeffnen = andere.prepareStatement("update " + schema + ".klassifizierung_sperre "
                    + "set status = 'OFFEN', ablauf = clock_timestamp() + interval '10 minutes' where id = ?")) {
                oeffnen.setObject(1, fremd);
                assertThat(oeffnen.executeUpdate()).isEqualTo(1);
            }
            var abholung = CompletableFuture.supplyAsync(() -> abholen("urinet", "token"));
            Thread.sleep(500);
            andere.commit();

            assertThat(abholung.get(30, TimeUnit.SECONDS)).isEmpty();
        }
        assertThat(sperrStatus("urinet", fremd)).isEqualTo("OFFEN");
    }

    private UUID dokumentAnlegen(String mandant, String mime) throws SQLException {
        UUID id = Testdokumente.anlegen(datenbank,
                new Testdokumente.Angaben(mandant, null, "NORMAL", false, "probe", null, "EINGANGSKORB"));
        (mandant.equals("urinet") ? urinetDokumente : vhfDokumente).add(id);
        String schema = new MandantCode(mandant).schema();
        String sha256 = "%064x".formatted(DATEI_NUMMER.incrementAndGet());
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement dokument = verbindung.prepareStatement("update " + schema + ".dokument set "
                     + "lokal_bereitgestellt_am = clock_timestamp(), volltext = 'synthetischer Volltext', "
                     + "qr_daten = '{\"qr\":{\"iban\":\"CH9300762011623852957\"},"
                     + "\"qrCode\":{\"zahlungsempfaenger\":\"Testfirma AG\"}}'::jsonb, "
                     + "konfiguration_version = 1, seiten = 2 where id = ?");
             PreparedStatement datei = verbindung.prepareStatement("insert into " + schema + ".dokument_datei "
                     + "(dokument_id, nr, rolle, sha256, s3_schluessel, mime, groesse) "
                     + "values (?, 1, 'ORIGINAL', ?, 'test/original', ?, 1)")) {
            dokument.setObject(1, id);
            dokument.executeUpdate();
            datei.setObject(1, id);
            datei.setString(2, sha256);
            datei.setString(3, mime);
            datei.executeUpdate();
        }
        return id;
    }

    private UUID sperreAnlegen(String mandant, UUID dokument, String token, String status,
                               int erstelltVorMinuten, int ablaufVorMinuten) throws SQLException {
        UUID sperre = UUID.randomUUID();
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("insert into " + schema
                     + ".klassifizierung_sperre (id, dokument_id, token_id, dokument_version, erstellt, ablauf, status)"
                     + " values (?, ?, ?, 0, clock_timestamp() + (? * interval '1 minute'), "
                     + "clock_timestamp() + (? * interval '1 minute'), ?)")) {
            befehl.setObject(1, sperre);
            befehl.setObject(2, dokument);
            befehl.setString(3, token);
            befehl.setInt(4, erstelltVorMinuten);
            befehl.setInt(5, ablaufVorMinuten);
            befehl.setString(6, status);
            befehl.executeUpdate();
        }
        return sperre;
    }

    private void onlineAnfordern(String mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(
                     "insert into public.auftrag (mandant, typ, nutzlast) values (?, 'KI_VORSCHLAG', "
                             + "jsonb_build_object('dokumentId', ?, 'onlineVorschlagAnfordern', true))")) {
            befehl.setString(1, mandant);
            befehl.setString(2, dokument.toString());
            befehl.executeUpdate();
        }
    }

    private void lokalenVorschlagSetzen(String mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update "
                     + new MandantCode(mandant).schema() + ".dokument set "
                     + "lokaler_vorschlag = '{\"titel\":\"synthetischer Vorschlag\"}'::jsonb, "
                     + "lokales_modell = 'synthetisches-modell', "
                     + "ki_vorschlag = '{\"titel\":\"nachbearbeiteter Vorschlag\"}'::jsonb where id = ?")) {
            befehl.setObject(1, dokument);
            befehl.executeUpdate();
        }
    }

    private void vorschlagSetzen(String mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update "
                     + new MandantCode(mandant).schema() + ".dokument set "
                     + "ki_vorschlag = '{\"titel\":\"nachbearbeiteter Vorschlag\"}'::jsonb where id = ?")) {
            befehl.setObject(1, dokument);
            befehl.executeUpdate();
        }
    }

    private String sperrStatus(String mandant, UUID id) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select status from "
                     + new MandantCode(mandant).schema() + ".klassifizierung_sperre where id = ?")) {
            abfrage.setObject(1, id);
            try (var zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Test-Sperre fehlt");
                }
                return zeile.getString(1);
            }
        }
    }

    private Duration sperrRest(String mandant, UUID id) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select floor(extract(epoch from "
                     + "(ablauf - clock_timestamp())) * 1000)::bigint from "
                     + new MandantCode(mandant).schema() + ".klassifizierung_sperre where id = ?")) {
            abfrage.setObject(1, id);
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    throw new IllegalStateException("Test-Sperre fehlt");
                }
                return Duration.ofMillis(zeile.getLong(1));
            }
        }
    }

    private void sperrenLoeschen(String mandant, List<UUID> dokumente) throws SQLException {
        if (dokumente.isEmpty()) {
            return;
        }
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement("delete from "
                     + new MandantCode(mandant).schema()
                     + ".klassifizierung_sperre where dokument_id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("uuid", dokumente.toArray()));
            loeschen.executeUpdate();
        }
    }

    private void auftraegeLoeschen(String mandant, List<UUID> dokumente) throws SQLException {
        if (dokumente.isEmpty()) {
            return;
        }
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from public.auftrag where mandant = ? and nutzlast->>'dokumentId' = any (?)")) {
            loeschen.setString(1, mandant);
            loeschen.setArray(2, verbindung.createArrayOf(
                    "text", dokumente.stream().map(UUID::toString).toArray()));
            loeschen.executeUpdate();
        }
    }

    private List<Abholung> abholen(String mandant, String tokenId) {
        return imMandant(mandant, () -> klassifizierung.abholen(tokenId, 5));
    }

    private Map<UUID, Klassifizierungszustand> zustaende(String mandant, List<UUID> dokumente) {
        return imMandant(mandant, () -> klassifizierung.zustaende(dokumente));
    }

    private <T> T imMandant(String mandant, java.util.concurrent.Callable<T> arbeit) {
        try {
            return CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode(mandant),
                            () -> QuarkusTransaction.requiringNew().call(arbeit)))
                    .get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Mandantentest fehlgeschlagen", e);
        }
    }
}
