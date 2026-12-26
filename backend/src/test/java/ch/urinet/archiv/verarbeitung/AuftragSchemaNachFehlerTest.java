package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.ki.TestEmbeddingPort;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import ch.urinet.archiv.verarbeitung.application.EmbeddingSpeichern;
import ch.urinet.archiv.verarbeitung.application.VerarbeitenHandler;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pflichttest Aufgabe 2.5 (Spec 01, Req 1.6): Ein Auftrag von Mandant B läuft nie im Schema von A, auch wenn der vorherige
 * Auftrag von A auf derselben Verbindung mit einem SQL-Fehler und Rollback endete. Ein Worker-Platz und ein Pool von
 * einer Verbindung erzwingen, dass B genau die Verbindung erhält, die A zuletzt benutzt hat.
 */
@Tag("start-4")
@QuarkusTest
@TestProfile(AuftragSchemaNachFehlerTest.EineVerbindung.class)
// gleiche Testressource wie DateiMandantenwechselTest (gleiches Profil): ein Quarkus-Start für beide Klassen.
// Die Tests hier brauchen den Werkzeug-Dienst nicht.
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
class AuftragSchemaNachFehlerTest {

    public static class EineVerbindung implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.datasource.jdbc.max-size", "1",
                    "quarkus.datasource.jdbc.min-size", "0",
                    "archiv.worker.parallel", "1");
        }
    }

    @Inject
    AuftragTestHilfe hilfe;

    @Inject
    AgroalDataSource datenbank;

    @Inject
    TestEmbeddingPort embeddingPort;

    private final List<Long> auftragsIds = new ArrayList<>();
    private final Map<String, List<UUID>> dokumente = new java.util.HashMap<>();
    private Set<Long> auftraegeVorher = Set.of();

    @BeforeEach
    void vorbereiten() throws Exception {
        hilfe.vorbereiten();
        auftraegeVorher = AuftragRestPruefung.bestand(datenbank);
    }

    @AfterEach
    void aufraeumen() throws Exception {
        AuftragRestPruefung.loeschen(datenbank, auftragsIds);
        for (var eintrag : dokumente.entrySet()) {
            Testdokumente.loeschen(datenbank, eintrag.getKey(), eintrag.getValue());
        }
        AuftragRestPruefung.keineNeuen(datenbank, auftraegeVorher);
    }

    @Test
    @Tag("spec-01")
    @Tag("req-5.2")
    @Tag("mf-03")
    @Tag("teilnachweis-1.6")
    void nieImSchemaVonANachSqlFehlerUndRollback() throws Exception {
        long a = hilfe.einreihen("urinet", TestHandler.SQL_FEHLER);
        auftragsIds.add(a);
        long b = hilfe.einreihen("vhf-gsk", TestHandler.OK);
        auftragsIds.add(b);

        hilfe.einenStarten().get();
        assertThat(hilfe.zeile(a).fehler()).startsWith("fehlgeschlagen fehler-id=");
        hilfe.einenStarten().get();

        assertThat(TestHandler.SICHTEN).containsKeys(a, b);
        TestHandler.Sicht sichtA = TestHandler.SICHTEN.get(a);
        TestHandler.Sicht sichtB = TestHandler.SICHTEN.get(b);
        assertThat(sichtA.schema()).isEqualTo("m_urinet");
        assertThat(sichtA.tenant()).hasToString("m_urinet");
        // dieselbe Verbindung, zuletzt im Schema von A mit Rollback
        assertThat(sichtB.pid()).isEqualTo(sichtA.pid());
        assertThat(sichtB.schema()).isEqualTo("m_vhf_gsk");
        assertThat(sichtB.tenant()).hasToString("m_vhf_gsk");
        assertThat(hilfe.zeile(b).status()).isEqualTo("FERTIG");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-1.6")
    void mandantenwechselNachRollbackInBeidenRichtungen() throws Exception {
        for (String[] paar : List.of(
                new String[] {"urinet", "vhf-gsk"},
                new String[] {"vhf-gsk", "urinet"})) {
            long erster = hilfe.einreihen(paar[0], TestHandler.SQL_FEHLER);
            long zweiter = hilfe.einreihen(paar[1], TestHandler.OK);
            auftragsIds.add(erster);
            auftragsIds.add(zweiter);

            hilfe.einenStarten().get();
            assertThat(hilfe.zeile(erster).fehler()).startsWith("fehlgeschlagen fehler-id=");
            hilfe.einenStarten().get();

            TestHandler.Sicht ersteSicht = TestHandler.SICHTEN.get(erster);
            TestHandler.Sicht zweiteSicht = TestHandler.SICHTEN.get(zweiter);
            assertThat(ersteSicht.schema()).isEqualTo("m_" + paar[0].replace('-', '_'));
            assertThat(zweiteSicht.schema()).isEqualTo("m_" + paar[1].replace('-', '_'));
            assertThat(zweiteSicht.tenant()).hasToString(zweiteSicht.schema());
            assertThat(zweiteSicht.pid()).isEqualTo(ersteSicht.pid());
            assertThat(hilfe.zeile(zweiter).status()).isEqualTo("FERTIG");
        }
    }

    @Test
    @Tag("spec-02")
    @Tag("teilnachweis-2.1")
    void embeddingNachMandantenwechselBleibtImJeweiligenSchema() throws Exception {
        embeddingPort.setzen(null);
        UUID a = dokument("urinet");
        UUID b = dokument("vhf-gsk");

        for (var fall : List.of(Map.entry("urinet", a), Map.entry("vhf-gsk", b), Map.entry("urinet", a))) {
            long auftrag = hilfe.rohEinreihen(fall.getKey(), EmbeddingSpeichern.EMBEDDING,
                    "{\"" + VerarbeitenHandler.DOKUMENT_ID + "\":\"" + fall.getValue() + "\"}");
            auftragsIds.add(auftrag);
            hilfe.einenStarten().get();
            assertThat(hilfe.zeile(auftrag).status()).isEqualTo("FERTIG");
            assertThat(anzahlVektoren(fall.getKey(), fall.getValue())).isPositive();
            String anderer = fall.getKey().equals("urinet") ? "vhf-gsk" : "urinet";
            assertThat(anzahlVektoren(anderer, fall.getValue())).isZero();
        }
        assertThat(anzahlVektoren("urinet", a)).isPositive();
        assertThat(anzahlVektoren("vhf-gsk", b)).isPositive();
    }

    private UUID dokument(String mandant) throws Exception {
        UUID id = Testdokumente.anlegen(datenbank,
                new Testdokumente.Angaben(mandant, null, "NORMAL", true, "probe", null, "ARCHIVIERT"));
        dokumente.computeIfAbsent(mandant, ignoriert -> new ArrayList<>()).add(id);
        String schema = mandant.equals("urinet") ? "m_urinet" : "m_vhf_gsk";
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update " + schema + ".dokument set volltext = ?, seiten = 1 where id = ?")) {
            update.setString(1, "Synthetischer Text " + mandant + "\f");
            update.setObject(2, id);
            update.executeUpdate();
        }
        return id;
    }

    private int anzahlVektoren(String mandant, UUID dokument) throws Exception {
        String schema = mandant.equals("urinet") ? "m_urinet" : "m_vhf_gsk";
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select count(*) from " + schema + ".chunk where dokument_id = ? and embedding is not null")) {
            abfrage.setObject(1, dokument);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getInt(1);
            }
        }
    }
}
