package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Richtung;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Einmalige Abfrageplan-Messung mit 20'000 synthetischen Dokumenten. Nur mit
 * {@code mvn -Dtest=SuchePlanLeistungTest -Darchiv.suche-plan=true
 * -Dquarkus.datasource.devservices.db-name=archiv_suche_plan test} aktivieren. Quarkus Dev Services stellt die
 * wegwerfbare PostgreSQL-Testdatenbank bereit.
 */
@QuarkusTest
@EnabledIfSystemProperty(named = "archiv.suche-plan", matches = "true")
class SuchePlanLeistungTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final int DOKUMENTE = 20_000;
    private static final int KONTAKTE = 500;
    private static final String SCHEMA = MANDANT.schema();
    private static final Set<String> GROSSE_TABELLEN =
            Set.of("dokument", "dokument_finanz", "dokument_datei", "dokument_klassifikation", "kontakt");
    private static final List<String> ARTEN =
            List.of("AUSGANGSRECHNUNG", "LIEFERANTENBELEG", "OFFERTE", "KORRESPONDENZ");

    @Inject
    Instance<AgroalDataSource> datenbank;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    EntityManager em;

    @Inject
    ObjectMapper json;

    private final String lauf = UUID.randomUUID().toString().replace("-", "");
    private final String klassifikation = "suchplan_" + lauf.substring(0, 12);
    private final String fristenIndex = "suchplan_fr_" + lauf.substring(0, 12);
    private final List<UUID> kontaktIds = new ArrayList<>();
    private final List<UUID> dokumentIds = new ArrayList<>();
    @Test
    void erhebtPlaeneDerSucheListenFristenUndDubletten() throws Exception {
        String jdbcUrl = ConfigProvider.getConfig().getValue("quarkus.datasource.jdbc.url", String.class);
        assertThat(jdbcUrl).matches(
                "jdbc:postgresql://(127\\.0\\.0\\.1|localhost):[0-9]+/archiv_suche_plan(?:\\?.*)?");
        mandantSicherstellen();
        datenAnlegen();
        analysieren();

        Sichtregel sicht = Sichtregel.fuer(new Benutzer("suchplan-inhaber", Rolle.INHABER));
        List<Messung> messungen = new ArrayList<>();

        messungen.add(plan("Suche Volltext", volltextSuche(), sicht));
        messungen.add(plan("Filterkombination", suche(null, true), sicht));
        messungen.add(plan("Dokumentliste", dokumentliste(), sicht));
        messungen.add(plan("Eingangskorb Seite", """
                select d.id from dokument d
                where d.status in ('EINGANGSKORB', 'FEHLER', 'ARCHIVIERUNG_FEHLER')
                order by d.eingang desc, d.id desc limit 50
                """, Map.of()));
        messungen.add(plan("Eingangskorb Anzahl", """
                select count(*) from dokument d
                where d.status in ('EINGANGSKORB', 'FEHLER', 'ARCHIVIERUNG_FEHLER')
                """, Map.of()));
        Abfrage fristen = fristen(sicht);
        messungen.add(plan("Offene Fristen", fristen.sql(), fristen.parameter()));
        try (Connection c = datenbank.get().getConnection(); Statement s = c.createStatement()) {
            s.execute("create index " + fristenIndex + " on " + SCHEMA
                    + ".dokument_finanz (faelligkeit, dokument_id)");
            s.execute("analyze " + SCHEMA + ".dokument_finanz");
        }
        try {
            messungen.add(plan("Offene Fristen mit Probeindex", fristen.sql(), fristen.parameter()));
        } finally {
            try (Connection c = datenbank.get().getConnection(); Statement s = c.createStatement()) {
                s.execute("drop index " + SCHEMA + "." + fristenIndex);
            }
        }
        messungen.add(plan("Datei-Dublette", """
                select dokument_id from dokument_datei
                where sha256 = :sha and rolle = 'ORIGINAL' and status <> 'VERWORFEN'
                limit 1
                """, Map.of("sha", sha256(DOKUMENTE - 1))));
        messungen.add(plan("Dubletten-Kandidaten", """
                select d.id from dokument d
                where d.id <> :id
                  and d.status in ('EINGANGSKORB','ARCHIVIERUNG','ARCHIVIERUNG_FEHLER','ARCHIVIERT')
                  and (d.art = :art or d.partner_id = :partner)
                """, Map.of("id", dokumentIds.getFirst(), "art", ARTEN.getFirst(),
                "partner", kontaktIds.getFirst())));
        messungen.add(plan("EINDEUTIG-Regel Seite", eindeutigPlan(), Map.of(
                "eingaben", eindeutigEingaben(),
                "art", ARTEN.getFirst())));

        assertThat(messungen).hasSize(10).allSatisfy(m -> {
            assertThat(m.dauerMs()).isPositive();
            assertThat(m.sharedHitBlocks() + m.sharedReadBlocks()).isPositive();
            System.out.printf(Locale.ROOT, "PLAN|%s|%.3f|%d|%d|%s%n",
                    m.name(), m.dauerMs(), m.sharedHitBlocks(), m.sharedReadBlocks(), m.seqScans());
        });
    }

    private void mandantSicherstellen() throws SQLException {
        try (Connection c = datenbank.get().getConnection();
             PreparedStatement p = c.prepareStatement("select 1 from public.mandant where code = ?")) {
            p.setString(1, MANDANT.wert());
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) {
                    provisionierung.anlegen(MANDANT.wert(), null, null);
                }
            }
        }
    }

    private void datenAnlegen() throws SQLException {
        try (Connection c = datenbank.get().getConnection()) {
            c.setAutoCommit(false);
            try {
                klassifikationAnlegen(c);
                kontakteAnlegen(c);
                dokumenteAnlegen(c);
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(true);
            }
        }
    }

    private void klassifikationAnlegen(Connection c) throws SQLException {
        try (PreparedStatement k = c.prepareStatement("""
                     insert into %s.klassifikation
                     (code, name, mehrfach, ki_vorschlag, suchfilter, oeffentlich_filter)
                     values (?, 'Synthetische Planprobe', false, false, true, false)
                     """.formatted(SCHEMA));
             PreparedStatement w = c.prepareStatement("""
                     insert into %s.klassifikation_wert (klassifikation, code, name, reihenfolge)
                     values (?, ?, ?, ?)
                     """.formatted(SCHEMA))) {
            k.setString(1, klassifikation);
            k.executeUpdate();
            for (int i = 0; i < 5; i++) {
                w.setString(1, klassifikation);
                w.setString(2, "wert_" + i);
                w.setString(3, "Synthetischer Wert " + i);
                w.setInt(4, i);
                w.addBatch();
            }
            w.executeBatch();
        }
    }

    private void kontakteAnlegen(Connection c) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                insert into %s.kontakt (id, typ, name, name_normalisiert, quelle, plz)
                values (?, 'ORGANISATION', ?, ?, 'SUCHE_PLAN', ?)
                """.formatted(SCHEMA))) {
            for (int i = 0; i < KONTAKTE; i++) {
                UUID id = UUID.randomUUID();
                kontaktIds.add(id);
                String name = "Synthetischer Partner " + i;
                p.setObject(1, id);
                p.setString(2, name);
                p.setString(3, name.toLowerCase(Locale.ROOT));
                p.setString(4, "%04d".formatted(1000 + i));
                p.addBatch();
            }
            p.executeBatch();
        }
    }

    private void dokumenteAnlegen(Connection c) throws SQLException {
        String dokumentSql = """
                insert into %s.dokument
                  (id, art, titel, datum, quelle, partner_id, partner_name, tags, vertraulichkeit, erstellt_von,
                   status, bestaetigt, bestaetigt_von, geschaeftsjahr, volltext)
                values (?, ?, ?, ?, 'UPLOAD', ?, ?, array['suchplan','synthetisch'], 'NORMAL', ?, ?, now(),
                        'suchplan', ?, ?)
                """.formatted(SCHEMA);
        try (PreparedStatement d = c.prepareStatement(dokumentSql);
             PreparedStatement f = c.prepareStatement("""
                     insert into %s.dokument_finanz
                       (dokument_id, belegnummer, richtung, betrag, waehrung, faelligkeit)
                     values (?, ?, ?, ?, 'CHF', ?)
                     """.formatted(SCHEMA));
             PreparedStatement k = c.prepareStatement("""
                     insert into %s.dokument_klassifikation (dokument_id, klassifikation, wert)
                     values (?, ?, ?)
                     """.formatted(SCHEMA));
             PreparedStatement datei = c.prepareStatement("""
                     insert into %s.dokument_datei (dokument_id, rolle, nr, sha256, mime, groesse)
                     values (?, 'ORIGINAL', 1, ?, 'application/pdf', 1000)
                     """.formatted(SCHEMA))) {
            for (int i = 0; i < DOKUMENTE; i++) {
                UUID id = UUID.randomUUID();
                dokumentIds.add(id);
                UUID partnerId = kontaktIds.get(i % KONTAKTE);
                String partner = "Synthetischer Partner " + i % KONTAKTE;
                LocalDate datum = LocalDate.of(2022, 1, 1).plusDays(i % 1_825);
                String status = switch (i % 20) {
                    case 0 -> "EINGANGSKORB";
                    case 1 -> "FEHLER";
                    case 2 -> "ARCHIVIERUNG_FEHLER";
                    default -> "ARCHIVIERT";
                };
                String art = ARTEN.get(i % ARTEN.size());
                String titel = "Synthetische Rechnung " + i % 200;
                String volltext = "Synthetischer Beleg zur Suche und Filterung, Partner " + partner
                        + (i % 100 == 0 ? ", suchplanrechnung" : ", weitere Unterlagen");

                d.setObject(1, id);
                d.setString(2, art);
                d.setString(3, titel);
                d.setObject(4, datum);
                d.setObject(5, partnerId);
                d.setString(6, partner);
                d.setString(7, lauf);
                d.setString(8, status);
                d.setInt(9, datum.getYear());
                d.setString(10, volltext);
                d.addBatch();

                f.setObject(1, id);
                f.setString(2, "PLAN-%05d".formatted(i));
                f.setString(3, i % 2 == 0 ? "AUSGABE" : "EINNAHME");
                f.setBigDecimal(4, BigDecimal.valueOf(10 + i % 10_000, 2));
                f.setObject(5, datum.plusDays(i % 180));
                f.addBatch();

                k.setObject(1, id);
                k.setString(2, klassifikation);
                k.setString(3, "wert_" + i % 5);
                k.addBatch();

                datei.setObject(1, id);
                datei.setString(2, sha256(i));
                datei.addBatch();

                if (i % 500 == 499) {
                    d.executeBatch();
                    f.executeBatch();
                    k.executeBatch();
                    datei.executeBatch();
                }
            }
            d.executeBatch();
            f.executeBatch();
            k.executeBatch();
            datei.executeBatch();
        }
    }

    private void analysieren() throws SQLException {
        try (Connection c = datenbank.get().getConnection(); Statement s = c.createStatement()) {
            for (String tabelle : List.of("dokument", "dokument_finanz", "dokument_datei", "kontakt",
                    "dokument_klassifikation")) {
                s.execute("analyze " + SCHEMA + "." + tabelle);
            }
        }
    }

    private Suchanfrage suche(String begriff, boolean mitKlassifikation) {
        Map<String, List<String>> klassen = mitKlassifikation
                ? Map.of(klassifikation, List.of("wert_2")) : Map.of();
        return new Suchanfrage(begriff, mitKlassifikation ? ARTEN.getFirst() : null,
                mitKlassifikation ? kontaktIds.get(5) : null,
                LocalDate.of(2024, 1, 1), LocalDate.of(2029, 12, 31),
                new BigDecimal("10.00"), new BigDecimal("90.00"), Richtung.AUSGABE,
                List.of("suchplan"), mitKlassifikation ? "ARCHIVIERT" : null, 2026,
                null, Sortierung.DATUM, 0, 20, null, null, klassen);
    }

    private static Suchanfrage volltextSuche() {
        return new Suchanfrage("suchplanrechnung", null, null, null, null, null, null, null, List.of(), null,
                null, null, Sortierung.RELEVANZ, 0, 20);
    }

    private static Suchanfrage dokumentliste() {
        return new Suchanfrage(null, null, null, null, null, null, null, null, List.of(), null,
                null, null, Sortierung.DATUM, 0, 20);
    }

    private Abfrage fristen(Sichtregel sicht) {
        LocalDate stichtag = LocalDate.now();
        var sql = KennzahlSql.offenePosten(WerkzeugDaten.Richtung.AUSGABE,
                List.of(new WerkzeugDaten.ArtRegel(ARTEN.getFirst(), null)),
                stichtag.minusMonths(3), stichtag.plusMonths(3), sicht);
        Map<String, Object> parameter = new HashMap<>(sql.parameter());
        parameter.put("hoechstens", 100);
        return new Abfrage(sql.offen(), parameter);
    }

    private String eindeutigPlan() {
        return """
                with eingabe as (
                    select e.id, e.schluessel
                    from jsonb_to_recordset(cast(:eingaben as jsonb)) as e(id uuid, schluessel jsonb)
                )
                select distinct i.id
                from eingabe i
                where exists (
                    select 1 from dokument d
                    left join dokument_finanz f on f.dokument_id = d.id
                    left join dokument_vertrag v on v.dokument_id = d.id
                    where d.hauptfassung = true and d.bestaetigt is not null
                      and (d.status in ('ARCHIVIERUNG', 'ARCHIVIERUNG_FEHLER', 'ARCHIVIERT')
                           or d.quelle = 'GENERATOR' and d.status in ('NEU', 'VERARBEITUNG', 'FEHLER'))
                      and d.art = :art and d.id <> i.id
                      and jsonb_build_array(d.titel) = i.schluessel
                )
                """;
    }

    private String eindeutigEingaben() throws Exception {
        List<Map<String, Object>> eingaben = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            eingaben.add(Map.of("id", dokumentIds.get(i), "schluessel", List.of("Synthetische Rechnung " + i % 200)));
        }
        return json.writeValueAsString(eingaben);
    }

    private Messung plan(String name, Suchanfrage anfrage, Sichtregel sicht) throws Exception {
        Map<String, Object> parameter = new HashMap<>();
        String sql = PanacheDokumentSuche.sql(anfrage, sicht, true, parameter);
        return plan(name, sql, parameter);
    }

    private Messung plan(String name, String sql, Map<String, Object> parameter) throws Exception {
        return QuarkusTransaction.requiringNew().call(() -> {
            em.createNativeQuery("select set_config('search_path', :pfad, true)")
                    .setParameter("pfad", SCHEMA + ", public").getSingleResult();
            em.createNativeQuery("select set_config('jit', 'off', true)").getSingleResult();
            Query explain = em.createNativeQuery("explain (analyze, buffers, format json) " + sql);
            parameter.forEach(explain::setParameter);
            Object result = explain.getSingleResult();
            JsonNode root = json.readTree(result.toString()).get(0);
            JsonNode plan = root.path("Plan");
            List<String> seqScans = new ArrayList<>();
            scans(plan, seqScans);
            return new Messung(name, root.path("Execution Time").asDouble(),
                    plan.path("Shared Hit Blocks").asLong(), plan.path("Shared Read Blocks").asLong(),
                    String.join(", ", seqScans));
        });
    }

    private static void scans(JsonNode node, List<String> scans) {
        String typ = node.path("Node Type").asText();
        String tabelle = node.path("Relation Name").asText();
        if (typ.contains("Seq Scan") && GROSSE_TABELLEN.contains(tabelle)) {
            scans.add(tabelle);
        }
        String index = node.path("Index Name").asText();
        if (index.startsWith("suchplan_fr_")) {
            scans.add("Probeindex " + index);
        }
        node.path("Plans").forEach(k -> scans(k, scans));
    }

    private static String sha256(int nummer) {
        return "%064x".formatted(nummer + 1);
    }

    private record Messung(String name, double dauerMs, long sharedHitBlocks, long sharedReadBlocks,
                           String seqScans) {
    }

    private record Abfrage(String sql, Map<String, Object> parameter) {
        private Abfrage {
            parameter = Map.copyOf(parameter);
        }
    }
}
