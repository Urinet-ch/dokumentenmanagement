package ch.urinet.archiv.verarbeitung.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.adapter.out.persistence.PanacheDokumentVerarbeitung;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;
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
    private final List<UUID> urinetKontakte = new ArrayList<>();

    @Inject
    AgroalDataSource datenbank;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    PanacheKlassifizierung klassifizierung;

    @Inject
    PanacheDokumentVerarbeitung verarbeitung;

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
        kontakteLoeschen("urinet", urinetKontakte);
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
    void handgesetzterPartnerBleibtNachGleichemLokalemUndAnderemOnlineVorschlagErhalten() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        UUID handPartner = kontaktAnlegen("urinet", "Handgesetzter Partner");
        UUID onlinePartner = kontaktAnlegen("urinet", "Online Partner");
        String schema = new MandantCode("urinet").schema();
        int version;
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement aktualisieren = verbindung.prepareStatement("update " + schema + ".dokument set "
                     + "partner_id = ?, partner_name = ?, lokaler_vorschlag = '{}'::jsonb, "
                     + "lokales_modell = 'synthetisches-modell' where id = ?");
             PreparedStatement abfragen = verbindung.prepareStatement(
                     "select version from " + schema + ".dokument where id = ?")) {
            aktualisieren.setObject(1, handPartner);
            aktualisieren.setString(2, "Handgesetzter Partner");
            aktualisieren.setObject(3, dokument);
            aktualisieren.executeUpdate();
            abfragen.setObject(1, dokument);
            try (ResultSet zeile = abfragen.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                version = zeile.getInt(1);
            }
        }

        Boolean lokalGespeichert = imMandant("urinet", () -> verarbeitung.vorschlagSpeichern(dokument, version,
                Map.of("titel", "Lokaler Vorschlag"), Map.of(), handPartner, "Handgesetzter Partner"));
        assertThat(lokalGespeichert).isTrue();
        Boolean onlineErsetzt = imMandant("urinet", () -> verarbeitung.onlineVorschlagErsetzen(dokument, version + 1,
                Map.of("titel", "Online Vorschlag"), Map.of(), onlinePartner, "Online Partner"));
        assertThat(onlineErsetzt).isTrue();

        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfragen = verbindung.prepareStatement("select partner_id, partner_name, ki_partner_id "
                     + "from " + schema + ".dokument where id = ?")) {
            abfragen.setObject(1, dokument);
            try (ResultSet zeile = abfragen.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getObject("partner_id", UUID.class)).isEqualTo(handPartner);
                assertThat(zeile.getString("partner_name")).isEqualTo("Handgesetzter Partner");
                assertThat(zeile.getObject("ki_partner_id", UUID.class)).isEqualTo(onlinePartner);
            }
        }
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
    void zuvorAbgeholteDokumenteKommenHinterDokumenteOhneAbholungen() throws Exception {
        UUID zuvorAbgeholt = dokumentAnlegen("urinet", "application/pdf");
        UUID neuEins = dokumentAnlegen("urinet", "application/pdf");
        UUID neuZwei = dokumentAnlegen("urinet", "application/pdf");
        sperreAnlegen("urinet", zuvorAbgeholt, "token-vorher", "FREIGEGEBEN", -20, -10);

        List<Abholung> abgeholt = abholen("urinet", "token-neu");

        assertThat(abgeholt).extracting(Abholung::dokumentId)
                .containsExactly(neuEins, neuZwei, zuvorAbgeholt);
        assertThat(zustaende("urinet", List.of(zuvorAbgeholt)))
                .containsExactly(Map.entry(zuvorAbgeholt, Klassifizierungszustand.WARTET));
    }

    @Test
    void trockenlaufAbholungBeeinflusstDieReihenfolgeDerFolgeabholung() throws Exception {
        UUID zuerst = dokumentAnlegen("urinet", "application/pdf");
        UUID danach = dokumentAnlegen("urinet", "application/pdf");

        try {
            List<Abholung> trockenlauf = imMandant("urinet",
                    () -> klassifizierung.abholen("trockenlauf-token", 1, 6)).abholungen();
            assertThat(trockenlauf).extracting(Abholung::dokumentId).containsExactly(zuerst);
            assertThat(imMandant("urinet", () -> klassifizierung.freigeben(
                    "trockenlauf-token", trockenlauf.getFirst().sperre(), false))).isTrue();

            List<Abholung> folge = imMandant("urinet",
                    () -> klassifizierung.abholen("folge-token", 1, 6)).abholungen();
            assertThat(folge).extracting(Abholung::dokumentId).containsExactly(danach);
        } finally {
            abholungenLoeschen("urinet", List.of("trockenlauf-token", "folge-token"));
        }
    }

    @Test
    void abholungBegrenztVolltextMitDerselbenPromptKuerzung() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        String volltext = "Anfang ".repeat(2_000) + "Mitte " + "Ende ".repeat(2_000);
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement aendern = verbindung.prepareStatement(
                     "update " + new MandantCode("urinet").schema()
                             + ".dokument set volltext = ? where id = ?")) {
            aendern.setString(1, volltext);
            aendern.setObject(2, dokument);
            aendern.executeUpdate();
        }

        List<Abholung> abgeholt = abholen("urinet", "token");

        assertThat(abgeholt).singleElement().satisfies(eingabe -> {
            assertThat(eingabe.dokumentId()).isEqualTo(dokument);
            assertThat(eingabe.volltext()).isEqualTo(ErfassungPrompt.gekuerzt(volltext));
            assertThat(eingabe.volltext()).doesNotContain("Mitte");
        });
    }

    @Test
    void abgelaufeneSperrenZaehlenNichtAlsVersuch() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dokument, "alt-" + i, "ABGELAUFEN", -20, -10);
        }

        assertThat(abholen("urinet", "token")).extracting(Abholung::dokumentId).containsExactly(dokument);
        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.WARTET));
    }

    @Test
    void dreiExpliziteFreigabenOhneErgebnisEntfernenDokumentAusDerAbholung() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dokument, "ohne-ergebnis-" + i, "OHNE_ERGEBNIS", -20, -10);
        }

        assertThat(abholen("urinet", "token")).isEmpty();
        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.OHNE_ERGEBNIS));
    }

    @Test
    void onlineFreigabeErhaeltVersuchsstandBisZumAusdruecklichenZuruecksetzen() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        List<UUID> fehlversuche = List.of(
                sperreAnlegen("urinet", dokument, "alt-eins", "OHNE_ERGEBNIS", -20, -10),
                sperreAnlegen("urinet", dokument, "alt-zwei", "OHNE_ERGEBNIS", -20, -10),
                sperreAnlegen("urinet", dokument, "alt-drei", "OHNE_ERGEBNIS", -20, -10));

        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.OHNE_ERGEBNIS));
        assertThat(imMandant("urinet", () -> klassifizierung.sperrenAufheben(dokument))).isFalse();
        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.OHNE_ERGEBNIS));

        assertThat(imMandant("urinet", () -> klassifizierung.gescheiterteZuruecksetzen(dokument))).isTrue();
        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.WARTET));
        for (UUID fehlversuch : fehlversuche) {
            assertThat(sperrStatus("urinet", fehlversuch)).isEqualTo("FREIGEGEBEN");
        }
        assertThat(abholen("urinet", "nach-reset")).extracting(Abholung::dokumentId).containsExactly(dokument);
    }

    @Test
    void laufendeOnlineAnforderungVerhindertZuruecksetzen() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dokument, "ohne-ergebnis-" + i, "OHNE_ERGEBNIS", -20, -10);
        }
        onlineAnfordern("urinet", dokument);

        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.ONLINE_ANGEFORDERT));
        assertThat(imMandant("urinet", () -> klassifizierung.gescheiterteZuruecksetzen(dokument))).isFalse();
    }

    @Test
    void zuruecksetzenErfordertDenZustandOhneErgebnis() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", dokument, "ohne-ergebnis-" + i, "OHNE_ERGEBNIS", -20, -10);
        }
        lokalenRohvorschlagSetzen("urinet", dokument);

        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.LOKAL_VORBEREITET));
        assertThat(imMandant("urinet", () -> klassifizierung.gescheiterteZuruecksetzen(dokument))).isFalse();
    }

    @Test
    void freigabeOhneErgebnisZaehltZurAbholungsdrossel() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        List<Abholung> abholungen = abholen("urinet", "drossel-token", 2);

        assertThat(abholungen).extracting(Abholung::dokumentId).containsExactly(dokument);
        assertThat(imMandant("urinet", () -> klassifizierung.freigeben("drossel-token",
                abholungen.getFirst().sperre(), true))).isTrue();
        assertThat(sperrStatus("urinet", abholungen.getFirst().sperre())).isEqualTo("OHNE_ERGEBNIS");
        assertThat(zustaende("urinet", List.of(dokument)))
                .containsExactly(Map.entry(dokument, Klassifizierungszustand.WARTET));
        var gedrosselt = imMandant("urinet", () -> klassifizierung.abholen("drossel-token", 5, 2));
        assertThat(gedrosselt.abholungen()).isEmpty();
        assertThat(gedrosselt.grenze()).contains(Grenze.DROSSEL);
    }

    @Test
    void abgelaufeneSperrenWerdenNurImAktuellenMandantenZurueckgegeben() throws Exception {
        UUID urinet = dokumentAnlegen("urinet", "application/pdf");
        UUID vhf = dokumentAnlegen("vhf-gsk", "application/pdf");
        UUID urinetSperre = sperreAnlegen("urinet", urinet, "urinet-token", "OFFEN", -20, -10);
        UUID vhfSperre = sperreAnlegen("vhf-gsk", vhf, "vhf-token", "OFFEN", -20, -10);

        var abgelaufen = imMandant("urinet", klassifizierung::abgelaufeneSperrenAktualisieren);
        assertThat(abgelaufen).containsExactly(new KlassifizierungPort.AbgelaufeneSperre("urinet-token", urinet));
        assertThat(sperrStatus("urinet", urinetSperre)).isEqualTo("ABGELAUFEN");
        assertThat(sperrStatus("vhf-gsk", vhfSperre)).isEqualTo("OFFEN");
        assertThat(imMandant("vhf-gsk", klassifizierung::abgelaufeneSperrenAktualisieren))
                .containsExactly(new KlassifizierungPort.AbgelaufeneSperre("vhf-token", vhf));
    }

    @Test
    void statusDerLokalenKlassifizierungIstMandantengebunden() throws Exception {
        UUID wartet = dokumentAnlegen("urinet", "application/pdf");
        UUID ohneErgebnis = dokumentAnlegen("urinet", "application/pdf");
        UUID onlineAngefordert = dokumentAnlegen("urinet", "application/pdf");
        UUID lokalVorbereitet = dokumentAnlegen("urinet", "application/pdf");
        UUID fremderMandant = dokumentAnlegen("vhf-gsk", "application/pdf");
        for (int i = 0; i < 3; i++) {
            sperreAnlegen("urinet", ohneErgebnis, "fehlversuch-" + i, "OHNE_ERGEBNIS", -20, -10);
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
    void onlineVorschlagNachLokalemVorschlagIstNichtLokalVorbereitet() throws Exception {
        UUID dokument = dokumentAnlegen("urinet", "application/pdf");
        lokalenVorschlagSetzen("urinet", dokument);
        vorschlagSetzen("urinet", dokument);

        assertThat(zustaende("urinet", List.of(dokument))).doesNotContainKey(dokument);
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
            sperreAnlegen("urinet", dritterVersuch, "fehlversuch-" + i, "OHNE_ERGEBNIS", -20, -10);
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

        List<UUID> erwarteteDokumente = List.copyOf(urinetDokumente);
        for (int lauf = 0; lauf < 200; lauf++) {
            String erstesToken = "gleichzeitig-eins-" + lauf;
            String zweitesToken = "gleichzeitig-zwei-" + lauf;
            String folgeToken = "gleichzeitig-folge-" + lauf;
            var erste = CompletableFuture.supplyAsync(() -> abholen("urinet", erstesToken));
            var zweite = CompletableFuture.supplyAsync(() -> abholen("urinet", zweitesToken));
            List<Abholung> ersteAbholung = erste.get(30, TimeUnit.SECONDS);
            List<Abholung> zweiteAbholung = zweite.get(30, TimeUnit.SECONDS);

            assertThat(ersteAbholung).hasSizeLessThanOrEqualTo(5);
            assertThat(zweiteAbholung).hasSizeLessThanOrEqualTo(5);
            List<UUID> gleichzeitigVergebene = new ArrayList<>(
                    ersteAbholung.stream().map(Abholung::dokumentId).toList());
            gleichzeitigVergebene.addAll(zweiteAbholung.stream().map(Abholung::dokumentId).toList());
            assertThat(gleichzeitigVergebene).doesNotHaveDuplicates().allMatch(erwarteteDokumente::contains);

            List<UUID> nochBereit = erwarteteDokumente.stream()
                    .filter(dokument -> !gleichzeitigVergebene.contains(dokument))
                    .toList();
            assertThat(nochBereit).as("Der Folgeabruf muss den Rest in einem Lauf erhalten").hasSizeLessThanOrEqualTo(5);
            List<Abholung> folgeAbholung = abholen("urinet", folgeToken);
            assertThat(folgeAbholung).extracting(Abholung::dokumentId)
                    .containsExactlyInAnyOrderElementsOf(nochBereit);

            gleichzeitigVergebene.addAll(folgeAbholung.stream().map(Abholung::dokumentId).toList());
            assertThat(gleichzeitigVergebene)
                    .containsExactlyInAnyOrderElementsOf(erwarteteDokumente)
                    .doesNotHaveDuplicates();
            sperrenLoeschen("urinet", urinetDokumente);
            abholungenLoeschen("urinet", List.of(erstesToken, zweitesToken, folgeToken));
        }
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
            boolean blockiert = wartetAufKandidatenAbfrage(andere, Duration.ofSeconds(10));
            andere.commit();

            assertThat(abholung.get(30, TimeUnit.SECONDS)).isEmpty();
            assertThat(blockiert).as("Die Kandidatenabfrage wartet auf den uncommitteten Sperrkonflikt").isTrue();
        }
        assertThat(sperrStatus("urinet", fremd)).isEqualTo("OFFEN");
    }

    @Test
    void tokenKannUeberMehrereAbholungenHoechstensFuenfSperrenOffenHalten() throws Exception {
        for (int i = 0; i < 8; i++) {
            dokumentAnlegen("urinet", "application/pdf");
        }

        assertThat(abholen("urinet", "ein-token")).hasSize(5);
        var begrenzt = imMandant("urinet", () -> klassifizierung.abholen("ein-token", 5, 6));
        assertThat(begrenzt.abholungen()).isEmpty();
        assertThat(begrenzt.grenze()).contains(Grenze.SPERRGRENZE);
        assertThat(abholen("urinet", "anderes-token")).hasSize(3);
    }

    @Test
    void gleichzeitigeAbholungenDesgleichenTokensUeberschreitenNichtFuenfOffeneSperren() throws Exception {
        for (int i = 0; i < 8; i++) {
            dokumentAnlegen("urinet", "application/pdf");
        }

        var erste = CompletableFuture.supplyAsync(() -> abholen("urinet", "gleiches-token"));
        var zweite = CompletableFuture.supplyAsync(() -> abholen("urinet", "gleiches-token"));
        List<Abholung> alle = new ArrayList<>(erste.get(30, TimeUnit.SECONDS));
        alle.addAll(zweite.get(30, TimeUnit.SECONDS));

        assertThat(alle).hasSize(5);
        assertThat(alle).extracting(Abholung::dokumentId).doesNotHaveDuplicates();
        assertThat(abholen("urinet", "anderes-token")).hasSize(3);
    }

    @Test
    void abholungsdrosselZaehltAuchLeereAbfragenJeToken() throws Exception {
        String begrenztesToken = "begrenzt-" + UUID.randomUUID();
        String anderesToken = "weiteres-" + UUID.randomUUID();
        assertThat(abholen("urinet", begrenztesToken, 1)).isEmpty();
        UUID bereit = dokumentAnlegen("urinet", "application/pdf");

        assertThat(abholen("urinet", begrenztesToken, 1)).isEmpty();
        assertThat(abholen("urinet", anderesToken, 1))
                .extracting(Abholung::dokumentId).containsExactly(bereit);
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

    private UUID kontaktAnlegen(String mandant, String name) throws SQLException {
        UUID id = UUID.randomUUID();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into "
                     + new MandantCode(mandant).schema() + ".kontakt "
                     + "(id, typ, name, name_normalisiert, quelle) values (?, 'ORGANISATION', ?, ?, 'TEST')")) {
            einfuegen.setObject(1, id);
            einfuegen.setString(2, name);
            einfuegen.setString(3, name.toLowerCase());
            einfuegen.executeUpdate();
        }
        if (mandant.equals("urinet")) {
            urinetKontakte.add(id);
        }
        return id;
    }

    private void kontakteLoeschen(String mandant, List<UUID> kontakte) throws SQLException {
        if (kontakte.isEmpty()) {
            return;
        }
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement("delete from "
                     + new MandantCode(mandant).schema() + ".kontakt where id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("uuid", kontakte.toArray()));
            loeschen.executeUpdate();
        }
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

    private void lokalenRohvorschlagSetzen(String mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update "
                     + new MandantCode(mandant).schema() + ".dokument set "
                     + "lokaler_vorschlag = '{\"titel\":\"synthetischer Vorschlag\"}'::jsonb, "
                     + "lokales_modell = 'synthetisches-modell' where id = ?")) {
            befehl.setObject(1, dokument);
            befehl.executeUpdate();
        }
    }

    private void vorschlagSetzen(String mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("update "
                     + new MandantCode(mandant).schema() + ".dokument set "
                     + "ki_vorschlag = '{\"titel\":\"Online-Vorschlag\","
                     + "\"vorschlagHerkunft\":\"ONLINE\"}'::jsonb where id = ?")) {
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

    private boolean wartetAufKandidatenAbfrage(Connection blockierendeVerbindung, Duration obergrenze)
            throws SQLException, InterruptedException {
        int blockierendePid;
        try (var abfrage = blockierendeVerbindung.createStatement();
             ResultSet zeile = abfrage.executeQuery("select pg_backend_pid()")) {
            zeile.next();
            blockierendePid = zeile.getInt(1);
        }

        long ende = System.nanoTime() + obergrenze.toNanos();
        try (Connection beobachter = datenbank.getConnection();
             PreparedStatement abfrage = beobachter.prepareStatement("""
                     select exists (select 1 from pg_stat_activity
                         where query like 'with kandidaten as%'
                             and ? = any(pg_blocking_pids(pid)))
                     """)) {
            abfrage.setInt(1, blockierendePid);
            while (System.nanoTime() < ende) {
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (zeile.next() && zeile.getBoolean(1)) {
                        return true;
                    }
                }
                TimeUnit.MILLISECONDS.sleep(25);
            }
        }
        return false;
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

    private void abholungenLoeschen(String mandant, List<String> tokens) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement("delete from "
                     + new MandantCode(mandant).schema()
                     + ".klassifizierung_abholung where token_id = any (?)")) {
            loeschen.setArray(1, verbindung.createArrayOf("text", tokens.toArray()));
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
        return abholen(mandant, tokenId, 6);
    }

    private List<Abholung> abholen(String mandant, String tokenId, int maxAbholungenProMinute) {
        return imMandant(mandant, () -> {
            klassifizierung.abgelaufeneSperrenAktualisieren();
            return klassifizierung.abholen(tokenId, 5, maxAbholungenProMinute);
        }).abholungen();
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
