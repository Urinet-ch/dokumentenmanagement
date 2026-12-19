package ch.urinet.archiv.verarbeitung;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pflichttest Aufgabe 2.5 (Spec 01, Req 1.6): Ein Auftrag von Mandant B läuft nie im Schema von A, auch wenn der vorherige
 * Auftrag von A auf derselben Verbindung mit einem SQL-Fehler und Rollback endete. Ein Worker-Platz und ein Pool von
 * einer Verbindung erzwingen, dass B genau die Verbindung erhält, die A zuletzt benutzt hat.
 */
@Tag("start-4")
@QuarkusTest
@TestProfile(AuftragSchemaNachFehlerTest.EineVerbindung.class)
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

    private final List<Long> auftragsIds = new ArrayList<>();
    private Set<Long> auftraegeVorher = Set.of();

    @BeforeEach
    void vorbereiten() throws Exception {
        hilfe.vorbereiten();
        auftraegeVorher = AuftragRestPruefung.bestand(datenbank);
    }

    @AfterEach
    void aufraeumen() throws Exception {
        AuftragRestPruefung.loeschen(datenbank, auftragsIds);
        AuftragRestPruefung.keineNeuen(datenbank, auftraegeVorher);
    }

    @Test
    @Tag("spec-01")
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
}
