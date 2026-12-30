package ch.urinet.archiv.gemeinsam;

import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class LiquibaseChangelogIndexTest {

    private static final Path DB = Path.of("src/main/resources/db");
    private static final Pattern INCLUDE = Pattern.compile("<include file=\"([^\"]+\\.xml)\"");
    private static final Pattern CHANGESET = Pattern.compile("<changeSet\\s+id=\"([^\"]+)\"");
    private static final String HISTORISCHE_AUSNAHME =
            "Bereits gemergte Changesets dürfen wegen ihrer Liquibase-Prüfsumme nicht ergänzt werden; "
                    + "falls ein Rückbau nötig wird, braucht es ein neues Gegen-Changeset.";
    private static final Set<String> ROLLBACK_AUSNAHMEN = Set.of(
            "public:001-mandant", "public:002-auftrag", "public:003-api-client", "public:004-mandant-checks",
            "public:006-auftrag-nachbearbeitet", "public:006-auftrag-nutzlast-objekt", "public:008-pg-trgm",
            "public:009-pgvector", "public:011-sicherung-export", "public:013-mandant-abbau",
            "public:040-mandant-verwaltung-rollen", "public:041-verwaltung-vorgang",
            "public:042-verwaltung-vorgang-phase",
            "mandant:001-dokumentart", "mandant:002-zugriff-protokoll", "mandant:004-protokoll-regel-aendern",
            "mandant:005-dokument", "mandant:006-kontakt", "mandant:007-import", "mandant:008-import-abgleich",
            "mandant:009-import-uebernahme", "mandant:010-benutzer-verzeichnis", "mandant:011-prueflauf",
            "mandant:012-ueberwachung", "mandant:013-ki-verbrauch", "mandant:014-manifest",
            "mandant:015-dokument-dateiname", "mandant:016-ki-beispiel", "mandant:017-integration-mail",
            "mandant:018-mail-eingang", "mandant:019-export", "mandant:021-chunk",
            "mandant:022-dokument-ki-partner-nachtrag", "mandant:025-prueflauf-manifest", "mandant:026-kontakt-pflegen",
            "mandant:029-export-fehlerart", "mandant:035-mandant-vollexport", "mandant:037-konfiguration-version",
            "mandant:038-protokoll-konfiguration", "mandant:040-dokumentart-konfiguration", "mandant:042-fristbezuege",
            "mandant:043-wissen-datenmodell", "mandant:044-wissensquelle-bestand", "mandant:046-regel",
            "mandant:048-ki-texte", "mandant:048-ki-texte-version", "mandant:053-wissen-quellenrevision",
            "mandant:056-wissens-export", "mandant:057-wissens-import", "mandant:060-verwaltung-protokoll",
            "mandant:080-chat-kontextnachweis"
    );

    @Test
    void letzteZwanzigChangesetsHabenEindeutigeLiquibaseIdsUndNummern() throws IOException {
        for (String scope : List.of("public", "mandant")) {
            List<Changeset> changesets = changesets(scope);
            List<Changeset> letzteZwanzig = changesets.subList(Math.max(0, changesets.size() - 20), changesets.size());

            assertThat(letzteZwanzig).hasSize(20);
            assertThat(letzteZwanzig.stream().map(Changeset::id).toList()).doesNotHaveDuplicates();

            Map<String, Set<String>> dateienJeNummer = new HashMap<>();
            for (Changeset changeset : letzteZwanzig) {
                dateienJeNummer.computeIfAbsent(changeset.nummer(), ignoriert -> new HashSet<>())
                        .add(changeset.datei());
            }
            assertThat(dateienJeNummer.entrySet().stream()
                    .filter(eintrag -> eintrag.getValue().size() > 1)
                    .map(Map.Entry::getKey)
                    .toList()).as("Nummern, die in verschiedenen Dateien von db/%s wiederverwendet werden", scope)
                    .isEmpty();
        }
    }

    @Test
    void jedesChangesetHatRollbackOderBegruendeteBestandsausnahme() throws Exception {
        Set<String> ohneRollback = new HashSet<>();
        Database datenbank = postgresDatenbank();
        ClassLoaderResourceAccessor ressourcen = new ClassLoaderResourceAccessor();

        for (String scope : List.of("public", "mandant")) {
            String changelog = "db/" + scope + "/changelog.xml";
            Liquibase liquibase = new Liquibase(changelog, ressourcen, datenbank);
            for (var changeset : liquibase.getDatabaseChangeLog().getChangeSets()) {
                if (!changeset.supportsRollback(datenbank)) {
                    ohneRollback.add(scope + ":" + changeset.getId());
                }
            }
        }

        assertThat(ROLLBACK_AUSNAHMEN)
                .as("Historische Ausnahmen: %s", HISTORISCHE_AUSNAHME)
                .containsExactlyInAnyOrderElementsOf(ohneRollback);
    }

    @Test
    void includeReihenfolgeEnthaeltNurBekannteNachtraege() throws IOException {
        assertThat(includeAbstiege("public")).isEmpty();
        assertThat(includeAbstiege("mandant"))
                .containsExactly("082->060", "090->070", "130->121", "189->178");
    }

    @Test
    void startseitenRollbackEntferntAbhaengigeTabelleZuerst() throws IOException {
        String inhalt = Files.readString(DB.resolve("mandant/changesets/190-startseite-anpassung.xml"));
        assertThat(inhalt).containsPattern("(?s)<rollback>\\s*<sql>\\s*drop table startseite_element;"
                + "\\s*drop table startseite_anpassung;\\s*</sql>\\s*</rollback>");
    }

    @Test
    void klassifizierungsRollbackBlockiertNurAktuelleAbholungen() throws IOException {
        String inhalt = Files.readString(DB.resolve("mandant/changesets/260-klassifizierung-abholungsgrenze.xml"));
        assertThat(inhalt).containsPattern("(?is)if exists \\(select 1 from klassifizierung_abholung\\s+"
                + "where abgeholt_am > clock_timestamp\\(\\) - interval '1 minute'\\)");
    }

    @Test
    void protokollBearbeiterIndexIstEinTeilindexMitRollback() throws IOException {
        String inhalt = Files.readString(DB.resolve("mandant/changesets/258-protokoll-bearbeiter-index.xml"));
        assertThat(inhalt).containsPattern("(?is)<sql>\\s*create index zugriff_protokoll_bearbeiter_ix "
                + "on zugriff_protokoll \\(bearbeiter, zeit\\)\\s+where bearbeiter is not null;\\s*</sql>");
        assertThat(inhalt).containsPattern("(?is)<rollback>\\s*<sql>\\s*drop index if exists "
                + "zugriff_protokoll_bearbeiter_ix;\\s*</sql>\\s*</rollback>");
    }

    private static List<Changeset> changesets(String scope) throws IOException {
        String master = Files.readString(DB.resolve(scope).resolve("changelog.xml"));
        Matcher includes = INCLUDE.matcher(master);
        List<Changeset> changesets = new ArrayList<>();
        while (includes.find()) {
            String datei = includes.group(1);
            String inhalt = Files.readString(DB.resolve(scope).resolve(datei));
            Matcher ids = CHANGESET.matcher(inhalt);
            while (ids.find()) {
                String id = ids.group(1);
                changesets.add(new Changeset(id.substring(0, 3), id, datei));
            }
        }
        return List.copyOf(changesets);
    }

    private static List<String> includeAbstiege(String scope) throws IOException {
        String master = Files.readString(DB.resolve(scope).resolve("changelog.xml"));
        Matcher includes = INCLUDE.matcher(master);
        List<String> abstiege = new ArrayList<>();
        int vorher = -1;
        while (includes.find()) {
            String datei = includes.group(1);
            int nummer = Integer.parseInt(Path.of(datei).getFileName().toString().substring(0, 3));
            if (nummer < vorher) {
                abstiege.add("%03d->%03d".formatted(vorher, nummer));
            }
            vorher = nummer;
        }
        return List.copyOf(abstiege);
    }

    private static Database postgresDatenbank() {
        return (Database) Proxy.newProxyInstance(Database.class.getClassLoader(), new Class<?>[]{Database.class},
                (proxy, methode, argumente) -> {
                    if (methode.getName().equals("getShortName")) {
                        return "postgresql";
                    }
                    return switch (methode.getReturnType().getName()) {
                        case "boolean" -> false;
                        case "int" -> 0;
                        case "long" -> 0L;
                        default -> null;
                    };
                });
    }

    private record Changeset(String nummer, String id, String datei) {
    }
}
