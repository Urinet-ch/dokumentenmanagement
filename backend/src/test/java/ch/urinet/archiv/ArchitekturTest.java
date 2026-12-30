package ch.urinet.archiv;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.SichtregelSql;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameter;
import com.tngtech.archunit.core.domain.JavaType;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regeln aus structure.md «Paketstruktur je Fachbereich», ADR-011 und design.md «Testing Strategy», Zeile
 * «Architektur» (Req 16.13). Geprüft wird nur Produktionscode ({@code DoNotIncludeTests}); nur {@code ArchivMain} im
 * Wurzelpaket ist der Einstieg und von den Schichtregeln ausgenommen, jede andere Klasse dort verstösst.
 * <p>
 * Auslegung: {@code gemeinsam} ist der gemeinsame Kern (Fehler, Problem Details, Zeit, Geld) und darf von jedem
 * Fachbereich in derselben Schicht genutzt werden, hängt selbst aber von keinem Fachbereich ab. Ein Fachbereich nutzt
 * einen anderen über dessen {@code application} (Ports, Use Cases) und die {@code domain}-Typen in deren Signaturen,
 * nie über dessen {@code adapter}.
 */
@AnalyzeClasses(packages = "ch.urinet.archiv", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitekturTest {

    static final String WURZEL = "ch.urinet.archiv";
    static final String GEMEINSAM = "gemeinsam";
    private static final String WISSENSMARKDOWN = "^ch\\.urinet\\.archiv\\.wissen\\.domain\\.WissensMarkdown(\\$.*)?$";
    private static final String PAKETLESER = "^ch\\.urinet\\.archiv\\.wissen\\.domain\\.paket\\.WissensPaketLeser(\\$.*)?$";
    private static final Pattern PAKET = Pattern.compile("^ch\\.urinet\\.archiv\\.([a-z]+)\\.(domain|application|adapter)(\\..*)?$");
    private static final Pattern INTERNES_PAKET = Pattern.compile("(^|\\.)internal(\\.|$)");
    private static final Pattern JACKSON_IMPL = Pattern.compile("^com\\.fasterxml\\.jackson\\..*\\bimpl(\\.|$)");
    private static final Path PRODUKTIONSQUELLEN = Path.of("src/main/java");
    private static final Path MANDANTEN_CHANGESETS = Path.of("src/main/resources/db/mandant/changesets");
    private static final Pattern LIQUIBASE_CREATE_TABLE = Pattern.compile(
            "(?is)\\bcreate\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?(?:[\\w\"]+\\.)?([\\w\"]+)"
                    + "|<createTable\\b[^>]*?\\btableName\\s*=\\s*['\"]([^'\"]+)['\"]");
    private static final String ORM_NATIVE_QUERY_AUSNAHME =
            "EntityManager-native Queries laufen über Hibernate mit Schema-Mandantentrennung.";
    private static final Pattern ORM_NATIVE_QUERY = Pattern.compile(
            "(?s)\\.createNativeQuery\\s*\\(\\s*(\"\"\".*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')");
    private static final Pattern ROHES_JDBC = Pattern.compile(
            "\\.(?:prepareStatement|prepareCall|createStatement)\\s*\\("
                    + "|java\\.sql\\.(?:Statement|PreparedStatement|CallableStatement)\\b");
    private static final Pattern SQL_BAUSTEIN_DATEI = Pattern.compile("(?i).*(?:Sql|Filter).*\\.java");
    private static final Pattern JAVA_STRING = Pattern.compile(
            "\"\"\"(?s:.*?)\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"");
    private static final Pattern JAVA_METHODE = Pattern.compile(
            "(?m)^[\\t ]*(?:(?:public|protected|private|static|final|synchronized|abstract|default|native|strictfp)"
                    + "\\s+)*(?!(?:class|record|interface|enum)\\s)(?:<[^>\\n]+>\\s*)?"
                    + "(?:[\\w.$<>?,\\[\\]@]+\\s+)+([\\w$]+)\\s*\\(([^;{}]*)\\)"
                    + "\\s*(?:throws\\s+[\\w.$, \\t\\r\\n]+?)?\\{");
    private static final Pattern JAVA_FELD = Pattern.compile(
            "(?m)^[\\t ]*(?:(?:public|protected|private|static|final|transient|volatile)\\s+)*"
                    + "[\\w.$<>?,\\[\\]@]+\\s+([\\w$]+)\\s*=");
    private static final Pattern SQL_FROM_TABLE = Pattern.compile("(?i)\\b(?:from|table)\\s+");
    private static final Pattern SQL_TABLE_REFERENCE = Pattern.compile(
            "(?i)\\s*(?:only\\s+)?(?:\"[^\"]+\"|[a-z_][\\w$]*)(?:\\s*\\.\\s*(?:\"[^\"]+\"|[a-z_][\\w$]*))*");
    private static final Map<String, SqlAusnahme> ERLAUBTE_SQL_AUSNAHMEN = Map.ofEntries(
            Map.entry("src/main/java/ch/urinet/archiv/dokument/adapter/out/persistence/KennzahlSql.java#FELD:VON",
                    sqlAusnahmeInMethode("bedingung",
                            "Der Fragmentbau übernimmt das Sichtprädikat aus VertraulichkeitFilter.sql; "
                                    + "die SCHEMA-Konfiguration wird separat geprüft.",
                            "VertraulichkeitFilter.sql(regel, \"d\")", "dokument", "dokument_finanz")),
            Map.entry("src/main/java/ch/urinet/archiv/dokument/adapter/out/persistence/SuchFilter.java#bedingungen",
                    sqlAusnahme("Der Suchfilter übernimmt das Sichtprädikat aus VertraulichkeitFilter.sql; "
                                    + "die SCHEMA-Konfiguration wird separat geprüft.",
                            "VertraulichkeitFilter.sql(regel, \"d\")", "dokument_klassifikation")),
            Map.entry("src/main/java/ch/urinet/archiv/dokument/adapter/out/persistence/SuchFilter.java#familie",
                    sqlAusnahme("Die Familienbedingung übernimmt das Sichtprädikat aus VertraulichkeitFilter.sql; "
                                    + "die SCHEMA-Konfiguration wird separat geprüft.",
                            "VertraulichkeitFilter.sql(regel, \"n\")", "dokument_beziehung", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/dokument/adapter/out/persistence/VertraulichkeitFilter.java#erfassung",
                    sqlAusnahmeInMethode("sql",
                            "Das Erfassungsprädikat baut auf SichtregelSql.dokument auf; "
                                    + "die SCHEMA-Konfiguration wird separat geprüft.",
                            "SichtregelSql.dokument(regel, alias)", "webseite_referenz")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/EinstellungenBestandMigration.java#uebernehmen",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase führt diese Übernahme im zuvor geprüften Mandantenschema aus.",
                            "database.getDefaultSchemaName()", "zugriff_protokoll", "konfiguration_version")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/EinstellungenBestandMigration.java#wissenSynchronisieren",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase führt diese Synchronisierung im zuvor geprüften Mandantenschema aus.",
                            "database.getDefaultSchemaName()", "konfiguration_version", "wissens_einstellung")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/SteuerkategorienBestandMigration.java#abbildErgaenzen",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase führt das Abbild im zuvor geprüften Mandantenschema aus.",
                            "database.getDefaultSchemaName()", "konfiguration_version")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/SteuerkategorienBestandMigration.java#aktuelleVersionLesen",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase liest die Version im zuvor geprüften Mandantenschema.",
                            "database.getDefaultSchemaName()", "konfiguration_version")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/SteuerkategorienBestandMigration.java#aenderungProtokollieren",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase protokolliert die Änderung im zuvor geprüften Mandantenschema.",
                            "database.getDefaultSchemaName()", "zugriff_protokoll")),
            Map.entry("src/main/java/ch/urinet/archiv/konfiguration/adapter/out/persistence/SteuerkategorienBestandMigration.java#neuesteVersionLesen",
                    sqlAusnahmeInMethode("execute",
                            "Liquibase liest die Version im zuvor geprüften Mandantenschema.",
                            "database.getDefaultSchemaName()", "konfiguration_version")),
            Map.entry("src/main/java/ch/urinet/archiv/mandant/adapter/out/persistence/LiquibaseMandantDatenbank.java#FELD:SEED_VERSION",
                    sqlAusnahmeInMethode("konfigurationSeedAnlegen",
                            "Der Seed wird nur nach SET search_path auf das validierte Mandantenschema ausgeführt.",
                            "set search_path to ", "konfiguration_version", "dokumentart", "regel", "ki_texte")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#seiten",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "wissensseite")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#mindeststufen",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "wissensseite")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#quellen",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "wissensseite_quelle")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#schreiben",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "wissens_log", "wissensseite")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#gespeicherteHuelle",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "wissensseite_dokument", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#dokumentStufe",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/okf/OkfExportDaten.java#dokument",
                    sqlAusnahmeInMethode("schreiben(MandantCode mandant, OutputStream ziel)",
                            "Die Exportabfragen laufen nach setSchema(schema) auf derselben Verbindung.",
                            "c.setSchema(schema);", "dokument", "dokument_datei")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/persistence/WissenSichtbarkeitSql.java#aktuell",
                    sqlAusnahme("Der Sichtbarkeitsausdruck wird in Hibernate-Abfragen mit SCHEMA-Mandantentrennung eingesetzt.",
                            "SichtregelSql.dokument(regel, dokumentAlias)", "wissensseite", "wissensseite_quelle",
                            "wissensseite_dokument", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/persistence/WissenSichtbarkeitSql.java#version",
                    sqlAusnahme("Der Sichtbarkeitsausdruck wird in Hibernate-Abfragen mit SCHEMA-Mandantentrennung eingesetzt.",
                            "SichtregelSql.dokument(regel, \"d\")", "wissensseite_version_dokument", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/wissen/adapter/out/persistence/WissenWebseiteSql.java#freigabefaehig",
                    sqlAusnahme("Der Freigabefilter wird in Hibernate-Abfragen mit SCHEMA-Mandantentrennung eingesetzt.",
                            "WissenSichtbarkeitSql.aktuell(alias, WEBSEITE)", "wissensseite_dokument", "dokument",
                            "wissensseite_quelle", "wissensseite")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#umleitung",
                    sqlAusnahmeInMethode("abfrage",
                            "Die Leseabfrage läuft über EntityManager.createNativeQuery mit SCHEMA-Mandantentrennung.",
                            "em.get().createNativeQuery(sql)", "alte_url", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#reihen",
                    sqlAusnahmeInMethode("abfrage",
                            "Die Reihenabfrage läuft über EntityManager.createNativeQuery mit SCHEMA-Mandantentrennung.",
                            "em.get().createNativeQuery(sql)", "dokumentart", "dokument")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#bedingung",
                    sqlAusnahmeInMethode("abfrage",
                            "Der Filter wird in EntityManager-Abfragen mit SCHEMA-Mandantentrennung eingesetzt.",
                            "em.get().createNativeQuery(sql)", "dokument_klassifikation", "klassifikation",
                            "klassifikation_wert")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#mitKlassifikationen",
                    sqlAusnahmeInMethode("abfrage",
                            "Die Abfrage läuft über EntityManager.createNativeQuery mit SCHEMA-Mandantentrennung.",
                            "em.get().createNativeQuery(sql)", "dokument_klassifikation", "klassifikation",
                            "klassifikation_wert")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#FELD:VON",
                    sqlAusnahmeInMethode("abfrage",
                            "Der SQL-Block wird nur über EntityManager-Abfragen mit SCHEMA-Mandantentrennung genutzt.",
                            "em.get().createNativeQuery(sql)", "dokument", "dokumentart")),
            Map.entry("src/main/java/ch/urinet/archiv/integration/adapter/out/persistence/SqlWebseitenLese.java#klassifikationen",
                    sqlAusnahmeInMethode("abfrage",
                            "Die Klassifikationsabfrage läuft über EntityManager.createNativeQuery mit SCHEMA-Mandantentrennung.",
                            "em.get().createNativeQuery(sql)", "klassifikation", "klassifikation_wert",
                            "dokument_klassifikation", "dokument")));

    private static SqlAusnahme sqlAusnahme(String begruendung, String quellnachweis, String... tabellen) {
        return new SqlAusnahme(Set.of(tabellen), begruendung, quellnachweis);
    }

    private static SqlAusnahme sqlAusnahmeInMethode(String nachweismethode, String begruendung, String quellnachweis,
                                                     String... tabellen) {
        return new SqlAusnahme(Set.of(tabellen), begruendung, quellnachweis, nachweismethode);
    }

    private static final Map<String, Set<String>> ERLAUBT_EIGENER_BEREICH = Map.of(
            "domain", Set.of("domain"),
            "application", Set.of("application", "domain"),
            "adapter", Set.of("adapter", "application", "domain"));
    private static final Map<String, Set<String>> ERLAUBT_FREMDER_BEREICH = Map.of(
            "domain", Set.of(),
            "application", Set.of("application", "domain"),
            "adapter", Set.of("application", "domain"));

    @Test
    void rohesJdbcQualifiziertMandantentabellenAusLiquibase() throws IOException {
        Set<String> mandantentabellen = mandantentabellenAusLiquibase();
        assertThat(mandantentabellen).contains("dokument");
        assertThat(Files.readString(Path.of("src/main/resources/application.properties")))
                .as(ORM_NATIVE_QUERY_AUSNAHME).contains("quarkus.hibernate-orm.multitenant=SCHEMA");

        List<String> verstosse = new ArrayList<>();
        Set<String> verwendeteAusnahmen = new HashSet<>();
        try (Stream<Path> dateien = Files.walk(PRODUKTIONSQUELLEN)) {
            for (Path datei : dateien.filter(pfad -> pfad.toString().endsWith(".java")).sorted().toList()) {
                String relativ = datei.toString().replace('\\', '/');
                String quelltext = Files.readString(datei);
                if (!sollSqlPruefen(datei.getFileName().toString(), quelltext)) {
                    continue;
                }
                SqlPruefung pruefung = jdbcPruefung(relativ, quelltext, mandantentabellen);
                verstosse.addAll(pruefung.verstoesse());
                verwendeteAusnahmen.addAll(pruefung.ausnahmenVerwendet());
            }
        }
        assertThat(verstosse).as("Rohes JDBC muss Mandantentabellen qualifizieren oder den geprüften Hilfsweg nutzen")
                .isEmpty();
        assertThat(verwendeteAusnahmen).containsExactlyInAnyOrderElementsOf(ERLAUBTE_SQL_AUSNAHMEN.keySet());
        assertThat(ERLAUBTE_SQL_AUSNAHMEN).allSatisfy((schluessel, ausnahme) -> {
            assertThat(ausnahme.begruendung()).as(schluessel).isNotBlank();
            assertThat(ausnahme.quellnachweis()).as(schluessel).isNotBlank();
            if (schluessel.contains("#FELD:")) {
                assertThat(ausnahme.nachweismethode()).as(schluessel).isNotBlank();
            }
        });
    }

    @Test
    void neueUnqualifizierteAbfrageWirdErkannt() throws IOException {
        Set<String> mandantentabellen = mandantentabellenAusLiquibase();
        String unqualifizierteAbfrage = """
                class Probe {
                    void laden(Connection verbindung) throws SQLException {
                        verbindung.prepareStatement("select id from dokument");
                    }
                }
                """;
        assertThat(jdbcPruefung("Probe.java", unqualifizierteAbfrage, mandantentabellen).verstoesse())
                .containsExactly("Probe.java#laden: [dokument]");
        String qualifizierteAbfrage = unqualifizierteAbfrage.replace("from dokument", "from m_test.dokument");
        assertThat(jdbcPruefung("Probe.java", qualifizierteAbfrage, mandantentabellen).verstoesse()).isEmpty();
    }

    @Test
    void jahresfreigabeFilterQualifiziertMandantentabellen() throws IOException {
        Sichtregel regel = new Sichtregel("test", Sichtregel.Unbestaetigt.KEINE, true, true,
                Sichtregel.Personal.ALLE, false, null, true);

        String sql = SichtregelSql.dokument(regel, "d", "m_test").bedingung();

        assertThat(sql).contains("from m_test.konfiguration_version", "from m_test.steuer_jahresfreigabe",
                "from m_test.steuer_markierung m", "from m_test.steuer_markierung_version v");
        assertThat(unqualifizierteMandantentabellen(sql, mandantentabellenAusLiquibase())).isEmpty();
        String jdbcRegister = Files.readString(PRODUKTIONSQUELLEN.resolve(
                "ch/urinet/archiv/importe/adapter/out/persistence/JdbcQuellenRegister.java"));
        assertThat(jdbcRegister).contains(
                "SichtregelSql.dokument(sicht, \"d\", schema)",
                "SichtregelSql.dokument(r, \"d\", schema)");
    }

    static Set<String> mandantentabellenAusLiquibase() throws IOException {
        Set<String> tabellen = new HashSet<>();
        try (Stream<Path> dateien = Files.walk(MANDANTEN_CHANGESETS)) {
            for (Path datei : dateien.filter(pfad -> pfad.toString().endsWith(".xml")).toList()) {
                Matcher matcher = LIQUIBASE_CREATE_TABLE.matcher(Files.readString(datei));
                while (matcher.find()) {
                    String tabelle = Optional.ofNullable(matcher.group(1)).orElse(matcher.group(2));
                    tabellen.add(tabelle.replace("\"", "").toLowerCase(Locale.ROOT));
                }
            }
        }
        return Set.copyOf(tabellen);
    }

    static List<String> unqualifizierteMandantentabellen(String sql, Set<String> mandantentabellen) {
        String tabellenMuster = mandantentabellen.stream().sorted((links, rechts) ->
                Integer.compare(rechts.length(), links.length())).map(Pattern::quote)
                .collect(java.util.stream.Collectors.joining("|"));
        Pattern muster = Pattern.compile("(?i)\\b(from|join|update|into|table|using|copy)\\s+(?:only\\s+)?\"?("
                + tabellenMuster + ")\"?(?![\\w])");
        var matcher = muster.matcher(sql);
        List<Tabellentreffer> tabellentreffer = new ArrayList<>();
        while (matcher.find()) {
            tabellentreffer.add(new Tabellentreffer(matcher.start(2),
                    matcher.group(2).toLowerCase(Locale.ROOT)));
        }
        Matcher klauseln = SQL_FROM_TABLE.matcher(sql);
        while (klauseln.find()) {
            Matcher ersteTabelle = SQL_TABLE_REFERENCE.matcher(sql);
            ersteTabelle.region(klauseln.end(), sql.length());
            if (ersteTabelle.lookingAt()) {
                tabellentreffer.addAll(kommaTabellen(sql, ersteTabelle.end(), mandantentabellen));
            }
        }
        return tabellentreffer.stream().sorted(Comparator.comparingInt(Tabellentreffer::position))
                .map(Tabellentreffer::tabelle).toList();
    }

    static SqlPruefung jdbcPruefung(String datei, String quelltext, Set<String> mandantentabellen) {
        return jdbcPruefung(datei, quelltext, mandantentabellen, ERLAUBTE_SQL_AUSNAHMEN);
    }

    static boolean sollSqlPruefen(String dateiname, String quelltext) {
        return ROHES_JDBC.matcher(quelltext).find() || SQL_BAUSTEIN_DATEI.matcher(dateiname).matches();
    }

    static SqlPruefung jdbcPruefung(String datei, String quelltext, Set<String> mandantentabellen,
                                   Map<String, SqlAusnahme> ausnahmen) {
        String ohneJavaKommentare = javaKommentareEntfernen(quelltext);
        String ohneOrmNativeQueries = ORM_NATIVE_QUERY.matcher(ohneJavaKommentare).replaceAll("");
        Set<String> verstoesse = new HashSet<>();
        Set<String> verwendeteAusnahmen = new HashSet<>();
        for (SqlBaustein baustein : sqlBausteine(ohneOrmNativeQueries)) {
            List<String> tabellen = unqualifizierteMandantentabellen(baustein.text(), mandantentabellen);
            if (tabellen.isEmpty()) {
                continue;
            }
            String scope = sqlScope(ohneOrmNativeQueries, baustein.position());
            String schluessel = datei + "#" + scope;
            SqlAusnahme ausnahme = ausnahmen.get(schluessel);
            if (ausnahme != null && ausnahme.tabellen().containsAll(tabellen)
                    && quellnachweisImMethodenrumpf(ohneOrmNativeQueries, ausnahme.quellnachweis(), scope,
                            ausnahme.nachweismethode(), baustein.position())) {
                verwendeteAusnahmen.add(schluessel);
            } else {
                verstoesse.add(datei + "#" + scope + ": " + tabellen);
            }
        }
        return new SqlPruefung(List.copyOf(verstoesse), Set.copyOf(verwendeteAusnahmen));
    }

    private static String javaKommentareEntfernen(String quelltext) {
        char[] zeichen = quelltext.toCharArray();
        for (int i = 0; i < zeichen.length;) {
            if (quelltext.startsWith("\"\"\"", i)) {
                i += 3;
                while (i < zeichen.length) {
                    if (zeichen[i] == '\\') {
                        i = Math.min(i + 2, zeichen.length);
                    } else if (quelltext.startsWith("\"\"\"", i)) {
                        i += 3;
                        break;
                    } else {
                        i++;
                    }
                }
            } else if (zeichen[i] == '"' || zeichen[i] == '\'') {
                char begrenzer = zeichen[i++];
                while (i < zeichen.length) {
                    if (zeichen[i] == '\\') {
                        i = Math.min(i + 2, zeichen.length);
                    } else if (zeichen[i++] == begrenzer) {
                        break;
                    }
                }
            } else if (zeichen[i] == '/' && i + 1 < zeichen.length && zeichen[i + 1] == '/') {
                int ende = i + 2;
                while (ende < zeichen.length && zeichen[ende] != '\n' && zeichen[ende] != '\r') {
                    ende++;
                }
                java.util.Arrays.fill(zeichen, i, ende, ' ');
                i = ende;
            } else if (zeichen[i] == '/' && i + 1 < zeichen.length && zeichen[i + 1] == '*') {
                int ende = i + 2;
                while (ende + 1 < zeichen.length && !(zeichen[ende] == '*' && zeichen[ende + 1] == '/')) {
                    ende++;
                }
                ende = Math.min(ende + 2, zeichen.length);
                for (int j = i; j < ende; j++) {
                    if (zeichen[j] != '\n' && zeichen[j] != '\r') {
                        zeichen[j] = ' ';
                    }
                }
                i = ende;
            } else {
                i++;
            }
        }
        return new String(zeichen);
    }

    private static boolean quellnachweisImMethodenrumpf(String quelltext, String quellnachweis, String scope,
                                                          String nachweismethode, int sqlPosition) {
        boolean eindeutigerMethodenname = nachweismethode != null
                && !nachweismethode.contains("(")
                && methodenMitNamen(quelltext, nachweismethode) == 1;
        Matcher methoden = JAVA_METHODE.matcher(quelltext);
        while (methoden.find()) {
            int ende = klammerEnde(quelltext, methoden.end() - 1);
            boolean gleicheMethode = nachweismethode == null
                    ? sqlPosition >= methoden.start() && sqlPosition < ende && methoden.group(1).equals(scope)
                    : nachweismethode.equals(methoden.group(1) + "("
                            + methoden.group(2).replaceAll("\\s+", " ").strip() + ")")
                            || eindeutigerMethodenname && nachweismethode.equals(methoden.group(1));
            if (gleicheMethode
                    && quelltext.substring(methoden.end(), ende - 1).contains(quellnachweis)) {
                return true;
            }
        }
        return false;
    }

    private static int methodenMitNamen(String quelltext, String name) {
        int anzahl = 0;
        Matcher methoden = JAVA_METHODE.matcher(quelltext);
        while (methoden.find()) {
            if (methoden.group(1).equals(name)) {
                anzahl++;
            }
        }
        return anzahl;
    }

    private static List<SqlBaustein> sqlBausteine(String quelltext) {
        List<SqlBaustein> bausteine = new ArrayList<>();
        List<JavaString> strings = new ArrayList<>();
        Matcher matcher = JAVA_STRING.matcher(quelltext);
        while (matcher.find()) {
            String literal = matcher.group();
            String inhalt = literal.startsWith("\"\"\"")
                    ? literal.substring(3, literal.length() - 3)
                    : javaStringDekodieren(literal.substring(1, literal.length() - 1));
            strings.add(new JavaString(inhalt, matcher.start(), matcher.end()));
            bausteine.add(new SqlBaustein(inhalt, matcher.start()));
        }
        for (int i = 0; i < strings.size();) {
            JavaString erster = strings.get(i);
            StringBuilder zusammen = new StringBuilder(erster.text());
            int ende = i;
            while (ende + 1 < strings.size()) {
                JavaString aktuell = strings.get(ende);
                JavaString naechster = strings.get(ende + 1);
                String dazwischen = quelltext.substring(aktuell.ende(), naechster.start());
                if (!dazwischen.contains("+") || dazwischen.matches("(?s).*[,;{}].*")) {
                    break;
                }
                String ausdruck = dazwischen.replace("+", "").strip();
                if (!ausdruck.isEmpty()) {
                    zusammen.append(" __sql_ausdruck__ ");
                }
                zusammen.append(naechster.text());
                ende++;
            }
            if (ende > i) {
                bausteine.add(new SqlBaustein(zusammen.toString(), erster.start()));
            }
            i = ende + 1;
        }
        return List.copyOf(bausteine);
    }

    private static String javaStringDekodieren(String text) {
        StringBuilder dekodiert = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char zeichen = text.charAt(i);
            if (zeichen == '\\' && i + 1 < text.length()) {
                char escape = text.charAt(++i);
                dekodiert.append(switch (escape) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    case 'b' -> '\b';
                    case 'f' -> '\f';
                    default -> escape;
                });
            } else {
                dekodiert.append(zeichen);
            }
        }
        return dekodiert.toString();
    }

    private static String sqlScope(String quelltext, int position) {
        Matcher methoden = JAVA_METHODE.matcher(quelltext);
        String scope = null;
        int kleinsterBereich = Integer.MAX_VALUE;
        while (methoden.find()) {
            int ende = klammerEnde(quelltext, methoden.end() - 1);
            int bereich = ende - methoden.start();
            if (position >= methoden.start() && position < ende && bereich < kleinsterBereich) {
                scope = methoden.group(1);
                kleinsterBereich = bereich;
            }
        }
        if (scope != null) {
            return scope;
        }
        Matcher felder = JAVA_FELD.matcher(quelltext);
        while (felder.find()) {
            int ende = quelltext.indexOf(';', felder.end());
            if (position >= felder.start() && (ende < 0 || position < ende)) {
                return "FELD:" + felder.group(1);
            }
        }
        return "<klasse>";
    }

    private static int klammerEnde(String quelltext, int opening) {
        int tiefe = 0;
        for (int i = opening; i < quelltext.length(); i++) {
            char zeichen = quelltext.charAt(i);
            if (zeichen == '"' || zeichen == '\'') {
                boolean textblock = zeichen == '"' && quelltext.startsWith("\"\"\"", i);
                int spruenge = textblock ? 3 : 1;
                i += spruenge - 1;
                while (i + 1 < quelltext.length()) {
                    if (textblock && quelltext.startsWith("\"\"\"", i + 1)) {
                        i += 3;
                        break;
                    }
                    char aktuelles = quelltext.charAt(++i);
                    if (!textblock && aktuelles == zeichen) {
                        break;
                    }
                    if (aktuelles == '\\' && i + 1 < quelltext.length()) {
                        i++;
                    }
                }
            } else if (zeichen == '/' && i + 1 < quelltext.length()
                    && (quelltext.charAt(i + 1) == '/' || quelltext.charAt(i + 1) == '*')) {
                boolean zeile = quelltext.charAt(i + 1) == '/';
                i += 2;
                while (i < quelltext.length() && (zeile ? quelltext.charAt(i) != '\n'
                        : !(quelltext.charAt(i - 1) == '*' && quelltext.charAt(i) == '/'))) {
                    i++;
                }
            } else if (zeichen == '{') {
                tiefe++;
            } else if (zeichen == '}' && --tiefe == 0) {
                return i + 1;
            }
        }
        return quelltext.length();
    }

    private static List<Tabellentreffer> kommaTabellen(String sql, int ende, Set<String> mandantentabellen) {
        String tabellenMuster = mandantentabellen.stream().sorted((links, rechts) ->
                Integer.compare(rechts.length(), links.length())).map(Pattern::quote)
                .collect(java.util.stream.Collectors.joining("|"));
        Pattern muster = Pattern.compile("(?i)(?:\\s+(?:as\\s+)?[a-z_][\\w$]*)?\\s*,\\s*(?:only\\s+)?\"?("
                + tabellenMuster + ")\"?(?![\\w.])");
        List<Tabellentreffer> tabellen = new ArrayList<>();
        int position = ende;
        while (true) {
            Matcher matcher = muster.matcher(sql);
            matcher.region(position, sql.length());
            if (!matcher.lookingAt()) {
                return tabellen;
            }
            tabellen.add(new Tabellentreffer(matcher.start(1), matcher.group(1).toLowerCase(Locale.ROOT)));
            position = matcher.end();
        }
    }

    record SqlPruefung(List<String> verstoesse, Set<String> ausnahmenVerwendet) {
    }

    record SqlAusnahme(Set<String> tabellen, String begruendung, String quellnachweis, String nachweismethode) {
        SqlAusnahme(Set<String> tabellen, String begruendung, String quellnachweis) {
            this(tabellen, begruendung, quellnachweis, null);
        }
    }

    private record Tabellentreffer(int position, String tabelle) {
    }

    private record JavaString(String text, int start, int ende) {
    }

    private record SqlBaustein(String text, int position) {
    }

    @ArchTest
    static final ArchRule keineInternenBibliotheksApis = noClasses()
            .that().resideInAPackage("ch.urinet.archiv..")
            .should().dependOnClassesThat(DescribedPredicate.describe("interne Bibliotheks- oder JDK-Pakete",
                    klasse -> internesBibliotheksPaket(klasse.getPackageName())))
            .because("Produktivcode verwendet nur öffentliche Bibliotheks- und JDK-APIs");

    @ArchTest
    static final ArchRule keinDockerClientInDerAnwendung = noClasses()
            .that().resideInAPackage("ch.urinet.archiv..")
            .should().dependOnClassesThat().resideInAnyPackage("com.github.dockerjava..", "com.github.docker..")
            .because("nur der separat abgeschottete Werkzeug-Dienst führt Werkzeuge aus; die App steuert Docker nicht");

    private static boolean internesBibliotheksPaket(String paket) {
        return !paket.equals(WURZEL) && !paket.startsWith(WURZEL + ".")
                && (INTERNES_PAKET.matcher(paket).find() || JACKSON_IMPL.matcher(paket).find()
                || paket.equals("sun") || paket.startsWith("sun.")
                || paket.equals("com.sun") || paket.startsWith("com.sun."));
    }

    @Test
    void interneBibliotheksPaketeWerdenErkannt() {
        for (String paket : Set.of("dev.langchain4j.internal", "dev.langchain4j.internal.json",
                "io.quarkus.foo.runtime.internal.bar", "com.fasterxml.jackson.databind.ser.impl",
                "sun.misc", "com.sun.crypto")) {
            assertThat(internesBibliotheksPaket(paket)).as(paket).isTrue();
        }
        for (String paket : Set.of("ch.urinet.archiv.intern.internal", "dev.langchain4j.model",
                "com.fasterxml.jackson.databind", "org.example.internals", "com.sunlight")) {
            assertThat(internesBibliotheksPaket(paket)).as(paket).isFalse();
        }
        assertThat(keineInternenBibliotheksApis.evaluate(
                new ClassFileImporter().importClasses(InternerBibliotheksZugriff.class)).hasViolation()).isTrue();
    }

    private static final class InternerBibliotheksZugriff {
        static Object schema() {
            return dev.langchain4j.internal.JsonSchemaElementUtils.jsonSchemaElementFrom(String.class);
        }
    }

    /**
     * Req 14.5 (Spec 03, Aufgabe 11.9): Das Archiv ruft keine Webseite auf, keine ausgehenden Webhooks. Die Webseiten-
     * Schnittstelle und der Änderungs-Feed bestehen nur aus Antworten auf Anfragen; kein HTTP-Client in
     * {@code integration/webseite} (alle Schichten) und in den Klassen des Feeds.
     */
    @ArchTest
    static final ArchRule keinHttpClientInDerWebseitenSchnittstelle = noClasses()
            .that().resideInAnyPackage("ch.urinet.archiv.integration..webseite..")
            .or().haveSimpleNameContaining("AenderungFeed")
            .should().dependOnClassesThat().resideInAnyPackage("java.net.http..", "jakarta.ws.rs.client..",
                    "org.eclipse.microprofile.rest.client..", "io.quarkus.restclient..", "io.vertx.ext.web.client..",
                    "org.jboss.resteasy.reactive.client..", "org.apache.http..", "org.apache.hc..", "okhttp3..")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("java.net.HttpURLConnection")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("io.vertx.core.http.HttpClient")
            .because("das Archiv ruft keine Webseite auf (Spec 03, Req 14.5)");

    @ArchTest
    static final ArchRule architekturregelMandantHerkunft = noClasses()
            .that().resideInAnyPackage("..adapter.in.rest..", "..adapter.in.rest.webseite..")
            .should().accessTargetWhere(DescribedPredicate.describe("MandantCode-Erzeugung oder Mandantenkontext setzen",
                    zugriff -> (zugriff.getTarget().getOwner().isEquivalentTo(MandantCode.class)
                            && zugriff.getTarget().getName().equals("<init>"))
                            || (zugriff.getTarget().getOwner().isEquivalentTo(MandantKontext.class)
                            && Set.of("mit", "zurProvisionierung").contains(zugriff.getTarget().getName()))))
            .because("die Mandant-Herkunft liegt bei MandantAufloesung (SR-B1-03)");

    /**
     * Ergänzung zu {@link #architekturregelMandantHerkunft} (SR-B1-03): JAX-RS bzw. Jackson binden einen
     * {@code MandantCode} über dessen öffentlichen Konstruktor selbst, ohne Aufruf im Bytecode der Ressource. Darum hat
     * keine Methode mit JAX-RS-Annotation (Endpunkt, Unterressource, Setter, Filter) oder mit JAX-RS-Parameter einen
     * Parameter, dessen Typ einen {@code MandantCode} enthält – direkt, als Typargument oder als Feld eines eigenen Typs
     * (Body, {@code @BeanParam}).
     */
    @ArchTest
    static final ArchRule mandantNieAusDerAnfrage = methods()
            .that().areDeclaredInClassesThat().resideInAPackage("..adapter.in..")
            .and(DescribedPredicate.describe("JAX-RS-Methoden", ArchitekturTest::jaxRs))
            .should(new ArchCondition<>("keinen MandantCode aus Pfad, Query, Header, Formular oder Body binden") {
                @Override
                public void check(JavaMethod methode, ConditionEvents ereignisse) {
                    for (JavaParameter parameter : methode.getParameters()) {
                        mandantCodeIn(parameter.getType(), new HashSet<>()).ifPresent(weg -> ereignisse.add(
                                SimpleConditionEvent.violated(methode, methode.getFullName() + " bindet in Parameter "
                                        + parameter.getIndex() + " einen MandantCode (" + weg + ")")));
                    }
                }
            })
            .allowEmptyShould(true)
            .because("die Mandant-Herkunft liegt bei MandantAufloesung, nie bei der Anfrage (SR-B1-03)");

    /** Felder (auch Record-Komponenten und injizierte {@code @QueryParam}-Felder) in REST-Adaptern: kein MandantCode. */
    @ArchTest
    static final ArchRule keinMandantCodeFeldInRest = fields()
            .that().areDeclaredInClassesThat().resideInAPackage("..adapter.in.rest..")
            .should(new ArchCondition<>("keinen MandantCode halten") {
                @Override
                public void check(JavaField feld, ConditionEvents ereignisse) {
                    if (feld.getType().getAllInvolvedRawTypes().stream()
                            .anyMatch(typ -> typ.isEquivalentTo(MandantCode.class))) {
                        ereignisse.add(SimpleConditionEvent.violated(feld, feld.getFullName() + " hält einen MandantCode"));
                    }
                }
            })
            .allowEmptyShould(true)
            .because("die Mandant-Herkunft liegt bei MandantAufloesung, nie bei der Anfrage (SR-B1-03)");

    private static boolean jaxRs(JavaMethod methode) {
        return methode.getAnnotations().stream().anyMatch(ArchitekturTest::jaxRsAnnotation)
                || methode.getParameters().stream().flatMap(parameter -> parameter.getAnnotations().stream())
                .anyMatch(ArchitekturTest::jaxRsAnnotation);
    }

    private static boolean jaxRsAnnotation(JavaAnnotation<?> annotation) {
        String paket = annotation.getRawType().getPackageName();
        return paket.startsWith("jakarta.ws.rs") || paket.startsWith("org.jboss.resteasy.reactive");
    }

    /** Weg zum MandantCode im Typ: direkt, als Typargument oder als (geerbtes) Feld eines Typs des Archivs. */
    private static Optional<String> mandantCodeIn(JavaType typ, Set<JavaClass> besucht) {
        for (JavaClass roh : typ.getAllInvolvedRawTypes()) {
            if (roh.isEquivalentTo(MandantCode.class)) {
                return Optional.of(roh.getSimpleName());
            }
            if (roh.getPackageName().startsWith("ch.urinet.archiv") && besucht.add(roh)) {
                for (JavaField feld : roh.getAllFields()) {
                    if (feld.getModifiers().contains(JavaModifier.STATIC)) {
                        continue;
                    }
                    Optional<String> weg = mandantCodeIn(feld.getType(), besucht);
                    if (weg.isPresent()) {
                        return Optional.of(roh.getSimpleName() + "." + feld.getName() + " → " + weg.get());
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** {@code domain} hängt nur vom JDK und von Domain-Typen ab; CommonMark ist auf den Markdown-Parser begrenzt. */
    @ArchTest
    static final ArchRule domainOhneFramework = classes().that().resideInAPackage("ch.urinet.archiv..domain..")
            .and(DescribedPredicate.describe("nicht WissensMarkdown oder dessen innere Typen",
                    klasse -> !klasse.getName().matches(WISSENSMARKDOWN)
                            && !klasse.getName().matches(PAKETLESER)))
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "ch.urinet.archiv..domain..")
            .because("die Domain ist framework-frei (tech.md Regel 12, structure.md)");

    @ArchTest
    static final ArchRule wissensMarkdownNurCommonmark = classes()
            .that().resideInAPackage("ch.urinet.archiv.wissen.domain..")
            .and(DescribedPredicate.describe("WissensMarkdown oder dessen innere Typen",
                    klasse -> klasse.getName().matches(WISSENSMARKDOWN)))
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "ch.urinet.archiv..domain..",
                    "org.commonmark..")
            .because("CommonMark ist nur die Parser-Bibliothek von WissensMarkdown, kein Framework");

    @ArchTest
    static final ArchRule paketLeserNurSnakeYaml = classes()
            .that().resideInAPackage("ch.urinet.archiv.wissen.domain.paket..")
            .and(DescribedPredicate.describe("WissensPaketLeser oder dessen innere Typen",
                    klasse -> klasse.getName().matches(PAKETLESER)))
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "ch.urinet.archiv.wissen.domain..",
                    "ch.urinet.archiv.gemeinsam.domain..", "org.snakeyaml.engine..");

    @ArchTest
    static final ArchRule wissenDomainOhneFramework = classes()
            .that().resideInAPackage("ch.urinet.archiv.wissen.domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "ch.urinet.archiv.wissen.domain..",
                    "ch.urinet.archiv.gemeinsam.domain..", "org.commonmark..", "org.snakeyaml.engine..");

    /**
     * {@code application} hängt nur von {@code domain} (und Ports anderer {@code application}) ab; zulässig sind die
     * Mittel für Use Cases und Ports: CDI, Interceptor-Bindung, JTA, MicroProfile Config und Logging – keine
     * Adapter-Technik (REST, JPA, Vert.x, Quarkus, S3, KI, Jackson).
     */
    @ArchTest
    static final ArchRule applicationNurDomain = classes().that().resideInAPackage("ch.urinet.archiv..application..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "ch.urinet.archiv..domain..",
                    "ch.urinet.archiv..application..", "jakarta.enterprise..", "jakarta.inject..",
                    "jakarta.interceptor..", "jakarta.transaction..", "jakarta.annotation..",
                    "org.eclipse.microprofile.config..", "org.jboss.logging..")
            .because("application hängt nur von domain ab (tech.md Regel 12, structure.md)");

    /**
     * Richtung {@code adapter → application → domain} je Fachbereich; Fachbereiche greifen nur über
     * {@code application} (und deren Domain-Typen) aufeinander zu, nie auf einen fremden {@code adapter}.
     */
    @ArchTest
    static final ArchRule schichtenUndFachbereiche = classes().that().resideInAPackage("ch.urinet.archiv..")
            .and().doNotBelongToAnyOf(ArchivMain.class)
            .should(new ArchCondition<>("nur erlaubte Schichten und Fachbereiche nutzen (structure.md)") {
                @Override
                public void check(JavaClass klasse, ConditionEvents ereignisse) {
                    Optional<Ort> quelle = Ort.von(klasse);
                    if (quelle.isEmpty()) {
                        ereignisse.add(SimpleConditionEvent.violated(klasse, klasse.getName()
                                + " liegt nicht unter <fachbereich>.(domain|application|adapter)"));
                        return;
                    }
                    for (Dependency abhaengigkeit : klasse.getDirectDependenciesFromSelf()) {
                        JavaClass ziel = abhaengigkeit.getTargetClass().getBaseComponentType();
                        if (!ziel.getPackageName().startsWith(WURZEL) || ziel.equals(klasse)) {
                            continue;
                        }
                        Optional<Ort> zielOrt = Ort.von(ziel);
                        if (zielOrt.isEmpty() || !quelle.get().darf(zielOrt.get())) {
                            ereignisse.add(SimpleConditionEvent.violated(abhaengigkeit, abhaengigkeit.getDescription()));
                        }
                    }
                }
            });

    /**
     * Driven Ports liegen in {@code application}, ihre Implementierungen und Dev-Stubs unter {@code adapter/out}:
     * Eine Klasse unter {@code adapter.out} implementiert nur Ports aus {@code application}, und wer einen Port aus
     * {@code application} implementiert, liegt in {@code application} (Use Case) oder unter {@code adapter.out}.
     */
    @ArchTest
    static final ArchRule adapterOutImplementiertPorts = classes().that().resideInAPackage("ch.urinet.archiv..adapter.out..")
            .and().areNotInterfaces()
            .should(new ArchCondition<>("nur Ports aus application implementieren") {
                @Override
                public void check(JavaClass klasse, ConditionEvents ereignisse) {
                    klasse.getRawInterfaces().stream()
                            .filter(s -> s.getPackageName().startsWith(WURZEL + "."))
                            .filter(s -> !s.getPackageName().matches("^ch\\.urinet\\.archiv\\.[a-z]+\\.application(\\..*)?$"))
                            .forEach(s -> ereignisse.add(SimpleConditionEvent.violated(klasse, klasse.getName()
                                    + " implementiert " + s.getName() + ", das nicht in application liegt")));
                }
            });

    @ArchTest
    static final ArchRule portsUnterAdapterOutImplementiert = classes()
            .that(implementierenPortAusApplication())
            .should().resideInAnyPackage("ch.urinet.archiv..application..", "ch.urinet.archiv..adapter.out..")
            .because("Implementierungen der Driven Ports liegen unter adapter/out (structure.md)");

    @ArchTest
    static final ArchRule stubsUnterAdapterOut = classes().that().haveSimpleNameContaining("Stub")
            .and().resideInAPackage("ch.urinet.archiv..")
            .should().resideInAPackage("ch.urinet.archiv..adapter.out..")
            .because("Dev-Stubs sind Adapter von Driven Ports (structure.md)");

    /** Beträge sind nie {@code double} oder {@code float} (tech.md Regel 9). */
    @ArchTest
    static final ArchRule betraegeNieGleitkomma = fields().that().haveNameMatching(Betrag.NAME)
            .should().notHaveRawType(double.class).andShould().notHaveRawType(Double.class)
            .andShould().notHaveRawType(float.class).andShould().notHaveRawType(Float.class)
            .allowEmptyShould(true)
            .because("Beträge sind BigDecimal (tech.md Regel 9)");

    @ArchTest
    static final ArchRule betragsMethodenNieGleitkomma = methods().that().haveNameMatching(Betrag.NAME)
            .should(new ArchCondition<>("keine Gleitkommazahl liefern") {
                @Override
                public void check(JavaMethod methode, ConditionEvents ereignisse) {
                    if (Betrag.GLEITKOMMA.contains(methode.getRawReturnType().getName())) {
                        ereignisse.add(SimpleConditionEvent.violated(methode, methode.getFullName()
                                + " liefert " + methode.getRawReturnType().getName()));
                    }
                }
            })
            .allowEmptyShould(true)
            .because("Beträge sind BigDecimal (tech.md Regel 9)");

    /**
     * Secrets nur aus Dateien unter {@code /run/secrets/}, nie aus Umgebungsvariablen (tech.md Regel 7); erfasst Aufrufe
     * und Methodenreferenzen ({@code System::getenv}).
     */
    @ArchTest
    static final ArchRule keineUmgebungsvariablen = noClasses().should().accessTargetWhere(
                    DescribedPredicate.describe("System.getenv", zugriff -> zugriff.getTarget().getOwner()
                            .isEquivalentTo(System.class) && zugriff.getTarget().getName().equals("getenv")))
            .because("Secrets liegen nur als Dateien unter /run/secrets/ (tech.md Regel 7)");

    /** Die Anwendung setzt nie {@code bypassGovernanceRetention} (tech.md Regel 2, Req 6.5). */
    @ArchTest
    static final ArchRule keinBypassGovernance = noClasses().should().accessTargetWhere(
                    DescribedPredicate.describe("bypassGovernanceRetention",
                            zugriff -> zugriff.getTarget().getName().equals("bypassGovernanceRetention")))
            .because("die Anwendung verkürzt nie eine Sperre (tech.md Regel 2, Req 6.5)");

    /**
     * Uploads und abgelegte Dateien laufen als Strom oder über temporäre Dateien, nie ganz im Heap (Speicherbudget
     * Stufe A, design.md «Umsetzung 2.4»; Review PR #53, K1), ebenso der Jahresexport (Spec 02, Req 7.1). Die Stubs
     * für dev und Tests sind ausgenommen.
     */
    @ArchTest
    static final ArchRule dateienNieGanzImHeap = noClasses()
            .that().resideInAnyPackage("ch.urinet.archiv.dokument..", "ch.urinet.archiv.ablage..",
                    "ch.urinet.archiv.export..")
            .and().resideOutsideOfPackage("ch.urinet.archiv..adapter.out.stub..")
            .should().accessTargetWhere(DescribedPredicate.describe("ganze Datei als byte[]",
                    zugriff -> Set.of("readAllBytes", "toByteArray", "getObjectAsBytes", "asByteArray")
                            .contains(zugriff.getTarget().getName())))
            .because("Dateien bis 50 MB je Stück dürfen den Heap nicht füllen (Speicherbudget Stufe A, tech.md)");

    /**
     * Code eines Mandanten greift auf Tabellen in {@code public} nur über {@code auftrag} zu (ADR-002): Entitäten mit
     * {@code schema = "public"} gibt es nur für {@code auftrag} – ausser im Mandantenregister ({@code mandant}) und
     * für die API-Clients ({@code sicherheit}).
     */
    @ArchTest
    static final ArchRule publicNurUeberAuftrag = classes().that().areAnnotatedWith(Table.class)
            .should(new ArchCondition<>("auf public nur über auftrag zugreifen") {
                @Override
                public void check(JavaClass klasse, ConditionEvents ereignisse) {
                    Table tabelle = klasse.getAnnotationOfType(Table.class);
                    if (!"public".equalsIgnoreCase(tabelle.schema())) {
                        return;
                    }
                    boolean erlaubt = "auftrag".equals(tabelle.name())
                            || "mandant".equals(tabelle.name()) && klasse.getPackageName().startsWith(WURZEL + ".mandant.")
                            || "api_client".equals(tabelle.name())
                            && klasse.getPackageName().startsWith(WURZEL + ".sicherheit.");
                    if (!erlaubt) {
                        ereignisse.add(SimpleConditionEvent.violated(klasse, klasse.getName() + " bildet public."
                                + tabelle.name() + " ab"));
                    }
                }
            })
            .allowEmptyShould(true);

    /** Probe-Endpunkte aus Aufgabe 1.4 liegen nur unter src/test und gelangen nie ins Produktionsartefakt. */
    @ArchTest
    static final ArchRule probeNurInTests = noClasses().should().resideInAPackage("ch.urinet.archiv.probe..")
            .orShould().haveSimpleNameStartingWith("Probe");

    @ArchTest
    static final ArchRule probeBereinigungNurImRestoreKommando = noClasses()
            .that().doNotHaveFullyQualifiedName(WURZEL + ".sicherung.adapter.in.kommando.SicherungKommando")
            .should().callMethodWhere(DescribedPredicate.describe("WiederherstellungsZiel.probeBereinigen", aufruf ->
                    aufruf.getTarget().getName().equals("probeBereinigen")
                            && aufruf.getTarget().getOwner().isAssignableTo(WURZEL
                            + ".sicherung.application.WiederherstellungsZiel")))
            .because("die Probe-Bucket-Bereinigung ist nur für SicherungKommando freigegeben");

    /**
     * Aufträge entstehen nur über den Anwendungsfall {@code AuftragService} und damit nur mit einer geprüften
     * {@code Nutzlast} (Aufgabe 2.5); der JDBC-Weg zu {@code public.auftrag} liegt nur im Adapter der Verarbeitung.
     * Auslegung: Geprüft werden die Aufrufer von {@code AuftragSchlange.einfuegen} und die Nutzer von
     * {@code JdbcAuftragSchlange}; dass kein anderer Code per SQL in {@code public.auftrag} schreibt, kann ArchUnit
     * nicht sehen.
     */
    @ArchTest
    static final ArchRule auftraegeNurUeberNutzlast = noClasses()
            .that().doNotHaveFullyQualifiedName(WURZEL + ".verarbeitung.application.AuftragService")
            .should().callMethodWhere(DescribedPredicate.describe("AuftragSchlange.einfuegen", aufruf ->
                    aufruf.getTarget().getName().equals("einfuegen")
                            && aufruf.getTarget().getOwner().isAssignableTo(WURZEL
                            + ".verarbeitung.application.AuftragSchlange")))
            .because("ein Auftrag entsteht nur über AuftragService.einreihen mit einer Nutzlast (Aufgabe 2.5)");

    @ArchTest
    static final ArchRule auftragJdbcNurImAdapter = noClasses()
            .that().resideOutsideOfPackage(WURZEL + ".verarbeitung.adapter.out.persistence..")
            .should().dependOnClassesThat()
            .haveFullyQualifiedName(WURZEL + ".verarbeitung.adapter.out.persistence.JdbcAuftragSchlange")
            .because("der JDBC-Weg zu public.auftrag liegt nur im Adapter der Verarbeitung (Aufgabe 2.5)");

    /**
     * Die Seed-Frist ({@code archiv.dokumentart.seed-zeitgrenze}, 2 s) gilt nur für den Seed beim Anlegen eines
     * Mandanten (Admin-Kommando, Quelle im Repo), nie für eine Eingabe über die API (Review PR #81, S3): Nur
     * {@code MandantProvisionierung} ruft {@code SeedPruefung.pruefen}, nur {@code SeedPruefung} ruft
     * {@code DokumentartPruefung.seedPruefen}, und nur diese Methode ruft {@code ZusatzSchemaPruefer.seedSchemaPruefen}.
     * Auslegung: Eine Konfigurationsdatei über die API (Spec 05, Req 6) ist keine Seed-Quelle; wer den Seed-Weg dafür
     * nutzen will, muss diese Regel bewusst ändern.
     */
    @ArchTest
    static final ArchRule seedFristNurImSeed = noClasses().should().accessTargetWhere(DescribedPredicate.describe(
                    "den Seed-Weg ausserhalb des Seeds", zugriff -> seedZugriffVerboten(
                            zugriff.getOrigin().getOwner().getName(), zugriff.getOrigin().getName(),
                            zugriff.getTarget().getOwner(), zugriff.getTarget().getName())))
            .because("die Seed-Frist gilt nur für den Seed eines Mandanten (Spec 01 design.md «Umsetzung 2.1»)");

    private static boolean seedZugriffVerboten(String herkunft, String herkunftMethode, JavaClass ziel, String methode) {
        String pruefung = WURZEL + ".dokumentart.application.DokumentartPruefung";
        String seed = WURZEL + ".mandant.application.SeedPruefung";
        if (methode.equals("seedSchemaPruefen") && ziel.isAssignableTo(WURZEL + ".dokumentart.application.ZusatzSchemaPruefer")) {
            return !(herkunft.equals(pruefung) && herkunftMethode.equals("seedPruefen"));
        }
        if (methode.equals("seedPruefen") && ziel.isAssignableTo(pruefung)) {
            return !herkunft.equals(seed);
        }
        if (methode.equals("pruefen") && ziel.isAssignableTo(seed)) {
            return !herkunft.equals(WURZEL + ".mandant.application.MandantProvisionierung");
        }
        return false;
    }

    private static DescribedPredicate<JavaClass> implementierenPortAusApplication() {
        return DescribedPredicate.describe("einen Port aus application implementieren", klasse -> !klasse.isInterface()
                && klasse.getAllRawInterfaces().stream()
                .anyMatch(s -> s.getPackageName().matches("^ch\\.urinet\\.archiv\\.[a-z]+\\.application(\\..*)?$")
                        && !s.isAnnotation()));
    }

    /** Fachbereich und Schicht einer Klasse. */
    record Ort(String bereich, String schicht) {

        static Optional<Ort> von(JavaClass klasse) {
            Matcher treffer = PAKET.matcher(klasse.getPackageName());
            return treffer.matches() ? Optional.of(new Ort(treffer.group(1), treffer.group(2))) : Optional.empty();
        }

        boolean darf(Ort ziel) {
            if (ziel.bereich.equals(bereich) || ziel.bereich.equals(GEMEINSAM)) {
                return ERLAUBT_EIGENER_BEREICH.get(schicht).contains(ziel.schicht);
            }
            return !bereich.equals(GEMEINSAM) && ERLAUBT_FREMDER_BEREICH.get(schicht).contains(ziel.schicht);
        }
    }

    private static final class Betrag {
        static final String NAME = "(?i).*(betrag|summe|preis|total|mwst|saldo).*";
        static final Set<String> GLEITKOMMA = Set.of("double", "float", Double.class.getName(), Float.class.getName());

        private Betrag() {
        }
    }
}
