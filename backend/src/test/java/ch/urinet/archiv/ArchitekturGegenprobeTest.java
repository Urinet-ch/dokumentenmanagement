package ch.urinet.archiv;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/** Gegenproben zu {@link ArchitekturTest}: Die Regeln schlagen auf bewusst falschen Klassen an. */
class ArchitekturGegenprobeTest {

    @Test
    void unqualifizierteMandantentabelleImExportSqlWirdErkannt() throws IOException {
        List<String> tabellen = ArchitekturTest.unqualifizierteMandantentabellen("""
                select 1 from steuer_markierung m
                join m_test.steuer_markierung_version v on v.markierung_id = m.id
                """, ArchitekturTest.mandantentabellenAusLiquibase());

        assertThat(tabellen).containsExactly("steuer_markierung");
    }

    @Test
    void sqlAusLiteralkettenUndKommaListenWirdErkannt() throws IOException {
        String textblockExpression = "\"\"\"\nselect id from\n\"\"\" + \"\"\"\ndokument\n\"\"\"";
        String quelltext = """
                class Probe {
                    void verkettet() {
                        String sql = "select id from " + "dokument";
                        String textblock = %s;
                    }
                    void liste() {
                        String sql = "select d.id from dokument d, dokument_datei f";
                    }
                    void schemaQualifiziert() {
                        String sql = "select d.id from m_x.dokument d, dokument_datei f";
                    }
                    void schemaAusdruck() {
                        String schema = "m_x";
                        String sql = "select d.id from " + schema + ".dokument d, dokument_datei f";
                    }
                    void fremdeErsteTabelle() {
                        String sql = "select c.relname from pg_class c, dokument d";
                    }
                    void sperren() {
                        String sql = "lock table dokument, dokument_datei in share mode";
                    }
                }
                """.formatted(textblockExpression);
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), Map.of());

        assertThat(pruefung.verstoesse()).contains(
                "Probe.java#verkettet: [dokument]",
                "Probe.java#liste: [dokument, dokument_datei]",
                "Probe.java#schemaQualifiziert: [dokument_datei]",
                "Probe.java#schemaAusdruck: [dokument_datei]",
                "Probe.java#fremdeErsteTabelle: [dokument]",
                "Probe.java#sperren: [dokument, dokument_datei]");
    }

    @Test
    void sqlBausteinOhneJDBCWirdGeprueft() throws IOException {
        String quelltext = """
                class SqlBaustein {
                    String bedingung() {
                        return "exists (select 1 from dokument d)";
                    }
                }
                """;
        assertThat(ArchitekturTest.sollSqlPruefen("SqlBaustein.java", quelltext)).isTrue();
        var pruefung = ArchitekturTest.jdbcPruefung("SqlBaustein.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), Map.of());

        assertThat(pruefung.verstoesse()).containsExactly("SqlBaustein.java#bedingung: [dokument]");
    }

    @Test
    void sqlAusnahmeGiltNurFuerIhreMethodeUndTabellen() throws IOException {
        String quelltext = """
                class Probe {
                    String erlaubt() {
                        connection.setSchema("m_test");
                        return "select id from dokument";
                    }
                    String neueAbfrage() {
                        return "select id from dokument";
                    }
                    String neueTabelle() {
                        return "select id from dokument_finanz";
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#erlaubt",
                        new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Prädikat läuft unter SCHEMA-Mandantentrennung.",
                                "connection.setSchema"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactlyInAnyOrder(
                "Probe.java#neueAbfrage: [dokument]",
                "Probe.java#neueTabelle: [dokument_finanz]");
        assertThat(pruefung.ausnahmenVerwendet()).containsExactly("Probe.java#erlaubt");
    }

    @Test
    void sqlAusnahmeQuellnachweisImKommentarWirdAbgelehnt() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        // connection.setSchema("m_test");
                        return "select id from dokument";
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Sichtbare Dokumente im Mandantenschema.",
                        "connection.setSchema"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactly("Probe.java#abfrage: [dokument]");
        assertThat(pruefung.ausnahmenVerwendet()).isEmpty();
    }

    @Test
    void sqlAusnahmeQuellnachweisNurInAndererMethodeWirdAbgelehnt() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void hilfsmethode() {
                        connection.setSchema("m_test");
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", null));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactly("Probe.java#abfrage: [dokument]");
        assertThat(pruefung.ausnahmenVerwendet()).isEmpty();
    }

    @Test
    void sqlAusnahmeDarfAusdruecklichBenannteHilfsmethodeBelegen() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void hilfsmethode() {
                        connection.setSchema("m_test");
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", "hilfsmethode"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).isEmpty();
        assertThat(pruefung.ausnahmenVerwendet()).containsExactly("Probe.java#abfrage");
    }

    @Test
    void sqlAusnahmeQuellnachweisInAndererAlsBenannterMethodeWirdAbgelehnt() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void benannteHilfsmethode() {
                    }
                    void andereHilfsmethode() {
                        connection.setSchema("m_test");
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", "benannteHilfsmethode"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactly("Probe.java#abfrage: [dokument]");
        assertThat(pruefung.ausnahmenVerwendet()).isEmpty();
    }

    @Test
    void sqlAusnahmeUeberladeneHilfsmethodeWirdMitSignaturErkannt() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void hilfsmethode(String wert) {
                    }
                    void hilfsmethode(Integer wert) {
                        connection.setSchema("m_test");
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", "hilfsmethode(Integer wert)"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).isEmpty();
        assertThat(pruefung.ausnahmenVerwendet()).containsExactly("Probe.java#abfrage");
    }

    @Test
    void sqlAusnahmeUeberladeneHilfsmethodeMitFalscherSignaturWirdAbgelehnt() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void hilfsmethode(String wert) {
                        connection.setSchema("m_test");
                    }
                    void hilfsmethode(Integer wert) {
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", "hilfsmethode(Integer wert)"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactly("Probe.java#abfrage: [dokument]");
        assertThat(pruefung.ausnahmenVerwendet()).isEmpty();
    }

    @Test
    void sqlAusnahmeUeberladeneHilfsmethodeOhneSignaturIstMehrdeutig() throws IOException {
        String quelltext = """
                class Probe {
                    String abfrage() {
                        return "select id from dokument";
                    }
                    void hilfsmethode(String wert) {
                        connection.setSchema("m_test");
                    }
                    void hilfsmethode(Integer wert) {
                    }
                }
                """;
        var ausnahmen = Map.of("Probe.java#abfrage",
                new ArchitekturTest.SqlAusnahme(Set.of("dokument"), "Mandantenschema der Abfrage.",
                        "connection.setSchema", "hilfsmethode"));
        var pruefung = ArchitekturTest.jdbcPruefung("Probe.java", quelltext,
                ArchitekturTest.mandantentabellenAusLiquibase(), ausnahmen);

        assertThat(pruefung.verstoesse()).containsExactly("Probe.java#abfrage: [dokument]");
        assertThat(pruefung.ausnahmenVerwendet()).isEmpty();
    }

    @Test
    void sqlAusnahmeOhneQuellnachweisVerstoesst() throws IOException {
        Path datei = Path.of("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java");
        String relativ = datei.toString().replace('\\', '/');
        String quelltext = Files.readString(datei);
        assertThat(quelltext).contains("c.setSchema(schema);");

        var pruefung = ArchitekturTest.jdbcPruefung(relativ, quelltext.replace("c.setSchema(schema);", ""),
                ArchitekturTest.mandantentabellenAusLiquibase());

        assertThat(pruefung.verstoesse()).contains(relativ + "#seiten: [wissensseite]");
    }

    @Test
    void klasseImWurzelpaketVerstoesst() {
        JavaClasses klassen = new ClassFileImporter().importClasses(WurzelKlasse.class, ArchivMain.class);

        var ergebnis = ArchitekturTest.schichtenUndFachbereiche.evaluate(klassen);

        assertThat(ergebnis.hasViolation()).isTrue();
        assertThat(ergebnis.getFailureReport().getDetails())
                .anyMatch(zeile -> zeile.contains(WurzelKlasse.class.getName()))
                .noneMatch(zeile -> zeile.startsWith(ArchivMain.class.getName() + " "));
    }

    @Test
    void httpClientInDerWebseitenSchnittstelleVerstoesst() {
        JavaClasses klassen = new ClassFileImporter().importClasses(
                ch.urinet.archiv.integration.application.webseite.HttpClientGegenprobe.class,
                ch.urinet.archiv.integration.application.webseite.AenderungFeed.class);

        var ergebnis = ArchitekturTest.keinHttpClientInDerWebseitenSchnittstelle.evaluate(klassen);

        assertThat(ergebnis.hasViolation()).isTrue();
        assertThat(ergebnis.getFailureReport().getDetails())
                .anyMatch(zeile -> zeile.contains("HttpClientGegenprobe"))
                .noneMatch(zeile -> zeile.contains("AenderungFeed "));
    }

    @Test
    void methodenreferenzAufGetenvVerstoesst() {
        JavaClasses klassen = new ClassFileImporter().importClasses(UmgebungAlsReferenz.class);

        assertThat(ArchitekturTest.keineUmgebungsvariablen.evaluate(klassen).hasViolation()).isTrue();
    }

    @Test
    void methodenreferenzAufBypassVerstoesst() {
        JavaClasses klassen = new ClassFileImporter().importClasses(BypassAlsReferenz.class);

        assertThat(ArchitekturTest.keinBypassGovernance.evaluate(klassen).hasViolation()).isTrue();
    }

    @Test
    void ganzeDateiImHeapVerstoesstAusserImStub() {
        JavaClasses klassen = new ClassFileImporter().importClasses(
                ch.urinet.archiv.dokument.application.GanzeDateiGegenprobe.class,
                ch.urinet.archiv.ablage.adapter.out.stub.GanzeDateiGegenprobeStub.class);

        var ergebnis = ArchitekturTest.dateienNieGanzImHeap.evaluate(klassen);

        assertThat(ergebnis.hasViolation()).isTrue();
        assertThat(ergebnis.getFailureReport().getDetails())
                .anyMatch(zeile -> zeile.contains("GanzeDateiGegenprobe.lesen"))
                .noneMatch(zeile -> zeile.contains("GanzeDateiGegenprobeStub"));
    }

    @Test
    void seedFristAusserhalbDesSeedsVerstoesst() {
        JavaClasses klassen = new ClassFileImporter().importClasses(SeedFristImApiWeg.class);

        var ergebnis = ArchitekturTest.seedFristNurImSeed.evaluate(klassen);

        assertThat(ergebnis.getFailureReport().getDetails())
                .anyMatch(zeile -> zeile.contains("seedSchemaPruefen"))
                .anyMatch(zeile -> zeile.contains("DokumentartPruefung.seedPruefen"))
                .anyMatch(zeile -> zeile.contains("SeedPruefung.pruefen"))
                .hasSize(3);
    }

    static final class WurzelKlasse {
    }

    static final class UmgebungAlsReferenz {
        Supplier<Map<String, String>> umgebung() {
            return System::getenv;
        }
    }

    static final class BypassAlsReferenz {
        java.util.function.Function<Boolean, Object> sperre(Attrappe attrappe) {
            return attrappe::bypassGovernanceRetention;
        }
    }

    /** Ein API-Weg, der die Seed-Frist nutzt (Mutation M2 aus Review PR #81). */
    static final class SeedFristImApiWeg {
        void pruefen(ch.urinet.archiv.dokumentart.application.ZusatzSchemaPruefer pruefer,
                     ch.urinet.archiv.dokumentart.application.DokumentartPruefung pruefung,
                     ch.urinet.archiv.mandant.application.SeedPruefung seed) {
            pruefer.seedSchemaPruefen("{}");
            pruefung.seedPruefen(null);
            seed.pruefen(null, (ch.urinet.archiv.konfiguration.domain.Konfiguration) null);
        }
    }

    interface Attrappe {
        Object bypassGovernanceRetention(Boolean wert);
    }
}
