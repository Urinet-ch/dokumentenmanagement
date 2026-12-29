package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.ablage.S3Verzoegerung;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.benutzer.adapter.out.persistence.JdbcVerwaltungGrenzen;
import ch.urinet.archiv.benutzer.application.VerwaltungGrenzen;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.Verarbeitungsergebnis;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import ch.urinet.archiv.verarbeitung.application.ArchivierenHandler;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.VerarbeitenHandler;
import ch.urinet.archiv.verarbeitung.application.VerarbeitungSpeichern;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.model.ObjectVersion;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien.seite;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pflichten des {@link VerarbeitenHandler} aus design.md «Pflichten der Handler» (Aufgabe 2.6, Teil b): idempotent,
 * Anspruch gesichert, Mandant aus dem Auftrag, Reste abgebrochener Läufe bereinigt;
 * Generator-Dokumente ohne KI weiter zur Archivierung (Aufgabe 4.7, Req 11.2).
 */
@QuarkusTest
@Tag("start-5")
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
class VerarbeitenHandlerTest {

    private static final String URINET = "urinet";

    @Inject
    VerarbeitungTestHilfe hilfe;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    VerarbeitungSpeichern speichern;

    @Inject
    MandantKontext kontext;

    @Inject
    AblagePort ablage;

    @Inject
    JdbcVerwaltungGrenzen verwaltungGrenzen;

    private final ExecutorService threads = Executors.newCachedThreadPool();

    @BeforeEach
    void vorbereiten() throws Exception {
        hilfe.vorbereiten();
    }

    @Test
    void resteEinesAbgebrochenenLaufsWerdenBereinigtUndEinZweiterAuftragAendertNichts() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", "VERARBEITUNG", foto("Rest eines Absturzes"));
        MandantCode mandant = new MandantCode(URINET);
        byte[] alt = OcrTestdateien.textPdf("veraltete Fassung");
        ablage.ablegenEingang(mandant, DateiSchluessel.pdfa(VerarbeitungTestHilfe.JAHR, id),
                new ByteArrayInputStream(alt), alt.length);
        Path bild = Files.createTempFile("vorschau-", ".png");
        try {
            Files.write(bild, OcrTestdateien.png(seite(0, "alt")));
            ablage.ablegenVorschau(mandant, id, 5, bild);
        } finally {
            Files.deleteIfExists(bild);
        }

        hilfe.einreihen(URINET, id);
        hilfe.abarbeiten();

        Map<String, Object> dokument = hilfe.dokument(URINET, id);
        String pdfa = VerarbeitungTestHilfe.pdfaSchluessel(id);
        assertThat(dokument).containsEntry("status", "EINGANGSKORB").containsEntry("seiten", 1);
        assertThat(hilfe.versionen(URINET, pdfa)).containsExactly(pdfa + "@" + dokument.get("s3_version_pdfa"));
        assertThat(hilfe.objektversionen(URINET, VerarbeitungTestHilfe.vorschauOrdner(id)))
                .extracting(ObjectVersion::key).containsExactly(VerarbeitungTestHilfe.vorschauOrdner(id) + "1.png");
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).hasSize(1);

        long zweiter = hilfe.einreihen(URINET, id);
        hilfe.abarbeiten();

        assertThat(auftraege.zeile(zweiter).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(URINET, id)).isEqualTo(dokument);
        assertThat(hilfe.versionen(URINET, pdfa)).containsExactly(pdfa + "@" + dokument.get("s3_version_pdfa"));
        assertThat(hilfe.auftragStatus("KI_VORSCHLAG", id)).containsExactly("FERTIG");
    }

    @Test
    void ohneAnspruchSchreibtDerHandlerNichts() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", foto("ohne Anspruch"));
        Map<String, Object> vorher = hilfe.dokument(URINET, id);
        Auftrag fremd = new Auftrag(Long.MAX_VALUE, new MandantCode(URINET), VerarbeitenHandler.TYP,
                new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, id)), 1);
        var ergebnis = new Verarbeitungsergebnis(HexFormat.of().formatHex(new byte[32]),
                VerarbeitungTestHilfe.pdfaSchluessel(id), "v1", false, null, 1, "Text");

        assertThatThrownBy(() -> imMandanten(URINET, () -> speichern.beginnen(fremd, id)))
                .hasRootCauseInstanceOf(AuftragService.AnspruchVerloren.class);
        assertThatThrownBy(() -> imMandanten(URINET, () -> {
            speichern.anspruchPruefen(fremd);
            return null;
        })).hasRootCauseInstanceOf(AuftragService.AnspruchVerloren.class);
        assertThatThrownBy(() -> imMandanten(URINET, () -> speichern.ergebnisSpeichern(fremd, id, ergebnis, false)))
                .hasRootCauseInstanceOf(AuftragService.AnspruchVerloren.class);

        assertThat(hilfe.dokument(URINET, id)).isEqualTo(vorher);
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
    }

    @Test
    void derMandantKommtNurAusDemAuftrag() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", foto("falscher Mandant"));
        Map<String, Object> vorher = hilfe.dokument(URINET, id);
        long auftrag = auftraege.rohEinreihen("vhf-gsk", VerarbeitenHandler.TYP,
                "{\"dokumentId\":\"" + id + "\"}");

        hilfe.abarbeiten();

        AuftragTestHilfe.Zeile zeile = auftraege.zeile(auftrag);
        assertThat(zeile.status()).isEqualTo("OFFEN");
        assertThat(zeile.versuche()).isEqualTo(1);
        assertThat(zeile.fehler()).startsWith("fehlgeschlagen fehler-id=");
        assertThat(hilfe.dokument(URINET, id)).isEqualTo(vorher);
        assertThat(hilfe.versionen(URINET, VerarbeitungTestHilfe.pdfaSchluessel(id))).isEmpty();
    }

    @Test
    void generatorDokumenteGehenOhneKiZurArchivierungUndOhneKiGiltNurFuerSie() throws Exception {
        UUID generator = hilfe.anlegen(URINET, "GENERATOR", foto("Generator"));
        UUID upload = hilfe.anlegen(URINET, "UPLOAD", foto("ohne KI"));
        long a = auftraege.rohEinreihen(URINET, VerarbeitenHandler.TYP,
                "{\"dokumentId\":\"" + generator + "\",\"ohneKi\":true}");
        long b = auftraege.rohEinreihen(URINET, VerarbeitenHandler.TYP,
                "{\"dokumentId\":\"" + upload + "\",\"ohneKi\":true}");

        hilfe.abarbeiten();

        assertThat(auftraege.zeile(a).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(URINET, generator).get("s3_pdfa")).isNotNull();
        assertThat(hilfe.auftraege("KI_VORSCHLAG", generator)).isEmpty();
        assertThat(hilfe.auftraege(ArchivierenHandler.TYP.wert(), generator)).hasSize(1);

        assertThat(auftraege.zeile(b).status()).isEqualTo("OFFEN");
        assertThat(auftraege.zeile(b).versuche()).isEqualTo(1);
        assertThat(hilfe.dokument(URINET, upload)).containsEntry("status", "NEU").containsEntry("s3_pdfa", null);
    }

    @Test
    void einGeneratorDokumentOhnePdfaGehtInDenEingangskorbOhneArchivierung() throws Exception {
        UUID id = hilfe.anlegen(URINET, "GENERATOR", List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                "application/pdf", OcrTestdateien.verschluesseltesPdf())));
        long auftrag = auftraege.rohEinreihen(URINET, VerarbeitenHandler.TYP,
                "{\"dokumentId\":\"" + id + "\",\"ohneKi\":true}");

        hilfe.abarbeiten();

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        Map<String, Object> dokument = hilfe.dokument(URINET, id);
        assertThat(dokument).containsEntry("status", "EINGANGSKORB")
                .containsEntry("pdfa_fehlt", true).containsEntry("s3_pdfa", null);
        assertThat((String) dokument.get("fehler")).contains("verschlüsselt");
        assertThat(hilfe.auftraege(ArchivierenHandler.TYP.wert(), id)).isEmpty();
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
    }

    @Test
    @Tag("req-18.2")
    void lokalZuerstStelltVerarbeiteteEingaengeOhneKiVorschlagBereit() throws Exception {
        JdbcVerwaltungGrenzen urspruenglicheGrenzen = ClientProxy.unwrap(verwaltungGrenzen);
        QuarkusMock.installMockForType(new JdbcVerwaltungGrenzen(null, null, 1, 1, 1, 1) {
            @Override
            public void pruefen(String akteur, VerwaltungGrenzen.Art art, UUID ziel) { }
        }, JdbcVerwaltungGrenzen.class);
        try {
            Response vorher = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                    .get("/api/v1/mandant/einstellungen");
            assertThat(vorher.statusCode()).as(vorher.asString()).isEqualTo(200);
            String vorherigerModus = vorher.jsonPath()
                    .getString("katalog.find { it.schluessel == 'erstklassifizierung.modus' }.aktuellerWert");
            Response umgestellt = einstellungAendern(vorher.header("ETag"), "\"lokal-zuerst\"");
            assertThat(umgestellt.statusCode()).as(umgestellt.asString()).isEqualTo(200);

            UUID stapelId = UUID.randomUUID();
            UUID stapelDokument = null;
            try {
                List<UUID> dokumente = new ArrayList<>();
                List<Long> verarbeitungsauftraege = new ArrayList<>();
                for (String quelle : List.of("UPLOAD", "EMAIL", "SCAN", "GMAIL", "ORDNER", "DRIVE")) {
                    UUID id = hilfe.anlegen(URINET, quelle, foto("synthetische Eingabe " + quelle));
                    dokumente.add(id);
                    verarbeitungsauftraege.add(hilfe.einreihen(URINET, id));
                }
                String stapelHash = stapelId.toString().replace("-", "").repeat(2);
                auftraege.ausfuehren("insert into m_urinet.stapel "
                        + "(id, profil, eingang, sha256, groesse, s3_schluessel, status, empfangen) values ('"
                        + stapelId + "', 'STAPEL', 'SFTP', '" + stapelHash + "', 1, 'eingang/stapel/"
                        + stapelId + ".pdf', 'GETRENNT', now())");
                stapelDokument = hilfe.anlegen(URINET, "SCAN", List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf",
                        "application/pdf", OcrTestdateien.swissQrPdf("250.50"))));
                auftraege.ausfuehren("update m_urinet.dokument set stapel_id = '" + stapelId
                        + "', stapel_von = 1, stapel_bis = 1 where id = '" + stapelDokument + "'");
                dokumente.add(stapelDokument);
                verarbeitungsauftraege.add(hilfe.einreihen(URINET, stapelDokument));

                hilfe.abarbeiten();

                for (int i = 0; i < dokumente.size(); i++) {
                    UUID id = dokumente.get(i);
                    assertThat(auftraege.zeile(verarbeitungsauftraege.get(i)).status()).isEqualTo("FERTIG");
                    assertThat(hilfe.dokument(URINET, id)).containsEntry("status", "EINGANGSKORB");
                    assertThat(hilfe.dokument(URINET, id).get("lokal_bereitgestellt_am")).isNotNull();
                    assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
                }
                var qrDaten = new ObjectMapper().readTree(
                        (String) hilfe.dokument(URINET, stapelDokument).get("qr_daten"));
                assertThat(qrDaten.path("qr").path("gueltig").asBoolean()).isTrue();
                assertThat(qrDaten.path("qrCode").path("betrag").asText()).isEqualTo("250.50");
                assertThat(qrDaten.path("qrCode").path("konto").asText()).isEqualTo("CH9300762011623852957");
                assertThat(qrDaten.path("qrCode").path("zahlungsempfaenger").asText())
                        .isEqualTo("Lieferant GmbH");
            } finally {
                try {
                    if (stapelDokument != null) {
                        auftraege.ausfuehren("update m_urinet.dokument set stapel_id = null, stapel_von = null, "
                                + "stapel_bis = null where id = '" + stapelDokument + "'");
                        auftraege.ausfuehren("delete from m_urinet.stapel where id = '" + stapelId + "'");
                    }
                } finally {
                    Response aktuell = given().auth().oauth2(Testanmeldung.token("inhaber-urinet"))
                            .get("/api/v1/mandant/einstellungen");
                    String wert = vorherigerModus == null ? "null" : "\"" + vorherigerModus + "\"";
                    Response wiederhergestellt = einstellungAendern(aktuell.header("ETag"), wert);
                    assertThat(wiederhergestellt.statusCode()).as(wiederhergestellt.asString()).isEqualTo(200);
                }
            }
        } finally {
            QuarkusMock.installMockForType(urspruenglicheGrenzen, JdbcVerwaltungGrenzen.class);
        }
    }

    @Test
    void einDokumentImEingangskorbBleibtUnveraendert() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", "EINGANGSKORB", foto("schon im Eingangskorb"));
        Map<String, Object> vorher = hilfe.dokument(URINET, id);
        long auftrag = hilfe.einreihen(URINET, id);

        hilfe.abarbeiten();

        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        assertThat(hilfe.dokument(URINET, id)).isEqualTo(vorher);
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
        assertThat(hilfe.versionen(URINET, VerarbeitungTestHilfe.vorschauOrdner(id))).isEmpty();
    }

    @Test
    void ohneAnspruchLoeschtDasBereinigenNichts() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", foto("Anspruch verloren"));
        byte[] alt = OcrTestdateien.textPdf("Fassung eines späteren Laufs");
        ablage.ablegenEingang(new MandantCode(URINET), DateiSchluessel.pdfa(VerarbeitungTestHilfe.JAHR, id),
                new ByteArrayInputStream(alt), alt.length);
        String pdfa = VerarbeitungTestHilfe.pdfaSchluessel(id);
        List<String> vorher = hilfe.versionen(URINET, pdfa);
        Auftrag fremd = new Auftrag(Long.MAX_VALUE, new MandantCode(URINET), VerarbeitenHandler.TYP,
                new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, id)), 1);

        assertThatThrownBy(() -> ablage.abgeleiteteBereinigen(new MandantCode(URINET), VerarbeitungTestHilfe.JAHR, id,
                List.of(), () -> speichern.anspruchPruefen(fremd)))
                .isInstanceOf(AuftragService.AnspruchVerloren.class);

        assertThat(vorher).hasSize(1);
        assertThat(hilfe.versionen(URINET, pdfa)).isEqualTo(vorher);
    }

    /**
     * Review PR #54, S2: Das Bereinigen abgeleiteter Dateien läuft nach dem Commit von {@code VERARBEITUNG}, ohne
     * Zeilensperre. Ein langsamer Object Storage hält darum weder das Lebenszeichen noch den Aufräumer auf.
     */
    @Test
    void einLangsamerObjectStorageBlockiertDasLebenszeichenNicht() throws Exception {
        UUID id = hilfe.anlegen(URINET, "SCAN", "VERARBEITUNG", foto("langsamer Speicher"));
        byte[] alt = OcrTestdateien.textPdf("veraltete Fassung");
        ablage.ablegenEingang(new MandantCode(URINET), DateiSchluessel.pdfa(VerarbeitungTestHilfe.JAHR, id),
                new ByteArrayInputStream(alt), alt.length);
        long auftrag = hilfe.einreihen(URINET, id);
        S3Verzoegerung.anhalten(id.toString());
        CompletableFuture<Void> lauf;
        try {
            lauf = CompletableFuture.runAsync(() -> {
                try {
                    hilfe.abarbeiten();
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            }, threads);
            assertThat(S3Verzoegerung.erreicht(60)).as("Bereinigen erreicht").isTrue();
            Long alterVorher = auftraege.zeile(auftrag).lebenszeichenAlterMs();
            assertThat(alterVorher).isNotNull();
            long start = System.nanoTime();
            long frist = start + TimeUnit.SECONDS.toNanos(3);
            boolean erneuert = false;
            while (!erneuert && System.nanoTime() < frist) {
                // Vor der Abfrage messen: Ohne Erneuerung ist das Alter mindestens so gross, auch bei langsamer Datenbank.
                long mindestalter = alterVorher + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                Long alter = auftraege.zeile(auftrag).lebenszeichenAlterMs();
                assertThat(alter).isNotNull();
                erneuert = alter + 50 < mindestalter;
                if (!erneuert) {
                    TimeUnit.MILLISECONDS.sleep(25);
                }
            }

            assertThat(erneuert).as("Lebenszeichen während des Object-Storage-Aufrufs erneuert").isTrue();
            assertThat(auftraege.gesperrt(auftrag)).as("Zeilensperre während des Bereinigens").isFalse();
            assertThat(auftraege.zeile(auftrag).lebenszeichenAlterMs()).isLessThan(800L);
        } finally {
            S3Verzoegerung.freigeben();
        }
        lauf.get(5, TimeUnit.MINUTES);

        Map<String, Object> dokument = hilfe.dokument(URINET, id);
        String pdfa = VerarbeitungTestHilfe.pdfaSchluessel(id);
        assertThat(auftraege.zeile(auftrag).status()).isEqualTo("FERTIG");
        assertThat(hilfe.versionen(URINET, pdfa)).containsExactly(pdfa + "@" + dokument.get("s3_version_pdfa"));
    }

    private <T> T imMandanten(String mandant, Supplier<T> arbeit) throws Exception {
        return CompletableFuture.supplyAsync(() -> kontext.mit(new MandantCode(mandant), arbeit), threads).get();
    }

    private static List<Quelle> foto(String text) {
        return List.of(new Quelle(DateiRolle.ORIGINAL, 1, "jpg", "image/jpeg", OcrTestdateien.jpeg(seite(2, "Testbeleg",
                text, HexFormat.of().formatHex(VerarbeitungTestHilfe.zufall(4))))));
    }

    private static Response einstellungAendern(String etag, String wert) {
        return given().auth().oauth2(Testanmeldung.token("inhaber-urinet")).header("If-Match", etag)
                .contentType("application/merge-patch+json")
                .body("{\"erstklassifizierung\":{\"modus\":" + wert + "}}")
                .patch("/api/v1/mandant/einstellungen");
    }
}
