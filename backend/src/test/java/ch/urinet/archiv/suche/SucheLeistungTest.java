package ch.urinet.archiv.suche;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.dokument.adapter.out.persistence.SucheSql;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.DokumentSuche;
import ch.urinet.archiv.suche.application.SuchePort;
import ch.urinet.archiv.suche.domain.Richtung;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Laufzeit der Volltextsuche mit 10'000 synthetischen Dokumenten (Aufgabe 4.5, Req 14.3): gemessen wird der
 * Anwendungsfall mit Sichtregel, Rang, Auszug und Zähler, ohne HTTP. Die Zeitnahme beginnt im Worker direkt vor dem
 * Anwendungsfall, nicht vor der Übergabe an den Worker. Jedes Dokument trägt einen synthetischen Dateinamen, ein Teil der
 * Suchbegriffe steht nur dort (Aufgabe 4.10, Req 14.8). Die Grenze ist locker (Stufe A und lokale Rechner sind klein,
 * tech.md: Leistungsziele erst auf Stufe B mit 50'000 Dokumenten, Aufgabe 5.11); der Messwert steht in der Ausgabe und
 * in design.md. Die Variante ohne Dateinamen (Werkzeuge anderer Sprachmodelle, Spec 01, Req 3.13) misst dieselben Suchen
 * über den {@link SuchePort} und belegt mit {@code EXPLAIN}, dass der Ausdrucksindex aus Changeset 028 greift
 * (Spec 02, Aufgabe 7.1, Teil a).
 */
@QuarkusTest
class SucheLeistungTest {

    private record Messung<T>(T ergebnis, long dauerNanos) {
    }

    private static final int DOKUMENTE = 10_000;
    private static final int SUCHEN = 200;
    // Zehn Aufrufe je Abfrageform für JIT und Verbindungen, ohne die gemessenen Anfragen vorwegzunehmen.
    private static final int AUFWAERMEN = 50;
    private static final String MANDANT = "urinet";
    private static final String[] ARTEN = {"AUSGANGSRECHNUNG", "LIEFERANTENBELEG", "OFFERTE", "QUITTUNG", "VERTRAG",
            "KORRESPONDENZ", "LOHNABRECHNUNG", "VERSICHERUNG"};
    private static final String[] WOERTER = {"Rechnung", "Lieferung", "Trikots", "Clubhaus", "Beleuchtung", "Wartung",
            "Netzwerk", "Server", "Drucker", "Offerte", "Vertrag", "Versicherung", "Prämie", "Lohn", "Spesen", "Miete",
            "Reparatur", "Installation", "Schulung", "Beratung", "Material", "Kabel", "Lizenz", "Abonnement", "Porto",
            "Rabatt", "Skonto", "Mahnung", "Gutschrift", "Projekt", "Webseite", "Hosting", "Domain", "Telefon",
            "Fahrzeug", "Treibstoff", "Werkzeug", "Bürobedarf", "Verein", "Turnier"};
    /** Wörter nur in Dateinamen, damit die Messung den Teil D des Index mit abdeckt (Req 14.8, design.md «Suche»). */
    private static final String[] DATEIWOERTER = {"Scan", "Kassenzettel", "Fotobeleg", "Ablage", "Einzahlung"};
    private static final String[] PARTNER = {"Probe Sport AG", "Muster Bau GmbH", "Beispiel Technik", "Test Verein",
            "Feld Garage", "Stern Druck AG", "Wald Holz GmbH", "Linden Treuhand"};
    private static final String[] AUFWAERM_WOERTER = {"Sport", "Bau", "Technik", "Garage", "Druck", "Holz",
            "Treuhand"};
    private static final String[] VERTRAULICHKEIT = {"NORMAL", "NORMAL", "NORMAL", "INTERN", "PERSONAL"};

    @Inject
    DokumentSuche suche;

    @Inject
    SuchePort port;

    @Inject
    EntityManager em;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Random zufall = new Random(45);
    private final List<UUID> ids = new ArrayList<>();
    private final String lauf = "lauf" + Long.toHexString(new Random().nextLong());
    private Integer privatKonfigurationVersion;

    @BeforeEach
    void dokumenteAnlegen() throws SQLException {
        privatKonfigurationVersion = null;
        String schema = new MandantCode(MANDANT).schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            try (PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
                abfrage.setString(1, MANDANT);
                try (ResultSet zeile = abfrage.executeQuery()) {
                    if (!zeile.next()) {
                        provisionierung.anlegen(MANDANT, null, null);
                    }
                }
            }
            verbindung.setAutoCommit(false);
            try (PreparedStatement dokument = verbindung.prepareStatement("insert into " + schema + ".dokument (id, "
                    + "art, titel, datum, quelle, partner_id, partner_name, tags, vertraulichkeit, person_benutzer, "
                    + "erstellt_von, status, bestaetigt, bestaetigt_von, geschaeftsjahr, volltext, dateiname) "
                    + "values (?, ?, ?, ?, 'UPLOAD', ?, ?, ?, ?, ?, 'probe', 'ARCHIVIERT', ?, 'probe', ?, ?, ?)");
                 PreparedStatement finanz = verbindung.prepareStatement("insert into " + schema + ".dokument_finanz "
                         + "(dokument_id, belegnummer, richtung, betrag, waehrung) values (?, ?, ?, ?, 'CHF')")) {
                for (int i = 0; i < DOKUMENTE; i++) {
                    UUID id = UUID.randomUUID();
                    ids.add(id);
                    String art = ARTEN[i % ARTEN.length];
                    String partner = PARTNER[zufall.nextInt(PARTNER.length)];
                    LocalDate datum = LocalDate.of(2022, 1, 1).plusDays(zufall.nextInt(5 * 365));
                    String vertraulichkeit = VERTRAULICHKEIT[zufall.nextInt(VERTRAULICHKEIT.length)];
                    dokument.setObject(1, id);
                    dokument.setString(2, art);
                    dokument.setString(3, wort() + " " + wort() + " " + i);
                    dokument.setObject(4, datum, Types.DATE);
                    dokument.setObject(5, UUID.nameUUIDFromBytes(partner.getBytes()), Types.OTHER);
                    dokument.setString(6, partner);
                    dokument.setArray(7, verbindung.createArrayOf("text", new Object[] {lauf, wort().toLowerCase()}));
                    dokument.setString(8, vertraulichkeit);
                    dokument.setString(9, "PERSONAL".equals(vertraulichkeit) ? "joel" : null);
                    dokument.setObject(10, OffsetDateTime.now(), Types.TIMESTAMP_WITH_TIMEZONE);
                    dokument.setObject(11, datum.getYear(), Types.INTEGER);
                    dokument.setString(12, text());
                    dokument.setString(13, DATEIWOERTER[zufall.nextInt(DATEIWOERTER.length)] + "_" + wort() + "-"
                            + datum + ".pdf");
                    dokument.addBatch();
                    if (i % 3 == 0) {
                        finanz.setObject(1, id);
                        finanz.setString(2, String.format("%d-%03d", datum.getYear(), i % 1000));
                        finanz.setString(3, i % 2 == 0 ? "EINNAHME" : "AUSGABE");
                        finanz.setBigDecimal(4, BigDecimal.valueOf(zufall.nextInt(500_000), 2));
                        finanz.addBatch();
                    }
                    if (i % 1000 == 999) {
                        dokument.executeBatch();
                        finanz.executeBatch();
                    }
                }
                dokument.executeBatch();
                finanz.executeBatch();
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
            try (Statement analysieren = verbindung.createStatement()) {
                analysieren.execute("analyze " + schema + ".dokument");
                analysieren.execute("analyze " + schema + ".dokument_finanz");
            }
        }
    }

    @AfterEach
    void aufraeumen() throws SQLException {
        privatKonfigurationZuruecksetzen();
        Testdokumente.loeschen(datenbank.get(), MANDANT, ids);
    }

    @Test
    void exakteBelegnummerFindetFinanzdokument() throws Exception {
        String schema = new MandantCode(MANDANT).schema();
        String belegnummer;
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select belegnummer from " + schema + ".dokument_finanz where dokument_id = ?")) {
            abfrage.setObject(1, ids.getFirst());
            try (ResultSet zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                belegnummer = zeile.getString(1);
            }
        }

        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Suchergebnis ergebnis = suchen(worker, new Benutzer("fabian", Rolle.INHABER),
                    anfrage(belegnummer, null, null, null, null));
            assertThat(ergebnis.treffer()).isNotEmpty();
            assertThat(ergebnis.treffer().getFirst().belegnummer()).isEqualTo(belegnummer);
        } finally {
            worker.shutdown();
        }
    }

    @Test
    void exakteBelegnummerStehtVorNeueremVolltexttreffer() throws Exception {
        String schema = new MandantCode(MANDANT).schema();
        UUID exakt = ids.getFirst();
        UUID volltext = ids.get(1);
        String belegnummer = "suchplanbelegnummer" + lauf;

        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement dokument = verbindung.prepareStatement(
                     "update " + schema + ".dokument set volltext = ?, eingang = ? where id = ?");
             PreparedStatement belegnummerAendern = verbindung.prepareStatement(
                     "update " + schema + ".dokument_finanz set belegnummer = ? where dokument_id = ?");
             PreparedStatement finanzAnlegen = verbindung.prepareStatement("""
                     insert into %s.dokument_finanz (dokument_id, belegnummer, richtung, betrag, waehrung)
                     values (?, 'ANDERE-1907', 'AUSGABE', 1.00, 'CHF')
                     """.formatted(schema))) {
            dokument.setString(1, "Synthetischer Inhalt ohne den Suchbegriff.");
            dokument.setObject(2, OffsetDateTime.now().minusDays(1), Types.TIMESTAMP_WITH_TIMEZONE);
            dokument.setObject(3, exakt, Types.OTHER);
            assertThat(dokument.executeUpdate()).isEqualTo(1);

            dokument.setString(1, "Synthetischer Inhalt mit " + belegnummer + " im Volltext.");
            dokument.setObject(2, OffsetDateTime.now(), Types.TIMESTAMP_WITH_TIMEZONE);
            dokument.setObject(3, volltext, Types.OTHER);
            assertThat(dokument.executeUpdate()).isEqualTo(1);

            belegnummerAendern.setString(1, belegnummer);
            belegnummerAendern.setObject(2, exakt, Types.OTHER);
            assertThat(belegnummerAendern.executeUpdate()).isEqualTo(1);

            finanzAnlegen.setObject(1, volltext, Types.OTHER);
            assertThat(finanzAnlegen.executeUpdate()).isEqualTo(1);
        }

        Suchanfrage anfrage = new Suchanfrage(belegnummer, null, null, null, null, null, null, null, List.of(),
                null, null, null, Sortierung.RELEVANZ, 0, 20);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Suchergebnis ergebnis = suchen(worker, new Benutzer("fabian", Rolle.INHABER), anfrage);
            assertThat(ergebnis.treffer()).extracting(treffer -> treffer.id()).containsExactly(exakt, volltext);
            assertThat(ergebnis.treffer().getFirst().belegnummer()).isEqualTo(belegnummer);
            assertThat(ergebnis.treffer().get(1).belegnummer()).isEqualTo("ANDERE-1907");
        } finally {
            worker.shutdown();
        }
    }

    @Test
    void sucheMitZehntausendDokumenten() throws Exception {
        List<Benutzer> benutzer = List.of(new Benutzer("fabian", Rolle.INHABER), new Benutzer("joel", Rolle.MITARBEITER),
                new Benutzer("treuhand", Rolle.TREUHAENDER));
        List<Suchanfrage> anfragen = anfragen();
        List<Suchanfrage> aufwaermAnfragen = aufwaermAnfragen();
        assertThat(aufwaermAnfragen).doesNotContainAnyElementsOf(anfragen);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        long[] dauer = new long[SUCHEN];
        long treffer = 0;
        try {
            // Aufwärmen (JIT, Verbindungen, Cache), nicht gemessen
            for (int i = 0; i < AUFWAERMEN; i++) {
                suchen(worker, benutzer.get(i % benutzer.size()), aufwaermAnfragen.get(i));
            }
            for (int i = 0; i < SUCHEN; i++) {
                Benutzer benutzerFuerSuche = benutzer.get(i % benutzer.size());
                Suchanfrage anfrage = anfragen.get(i);
                Messung<Suchergebnis> messung = messen(worker, () -> kontext.mit(new MandantCode(MANDANT),
                        () -> suche.suchen(benutzerFuerSuche, anfrage)));
                treffer += messung.ergebnis().gesamt();
                dauer[i] = messung.dauerNanos();
            }
        } finally {
            worker.shutdown();
        }
        Arrays.sort(dauer);
        long median = dauer[SUCHEN / 2] / 1_000_000;
        long p95 = dauer[SUCHEN * 95 / 100] / 1_000_000;
        long max = dauer[SUCHEN - 1] / 1_000_000;
        System.out.printf("Volltextsuche mit %d Dokumenten: Median %d ms, p95 %d ms, Max %d ms (%d Suchen, "
                + "im Mittel %d Treffer)%n", DOKUMENTE, median, p95, max, SUCHEN, treffer / SUCHEN);
        assertThat(treffer).as("die Suchen finden Dokumente").isPositive();
        assertThat(p95).as("p95 in ms").isLessThan(1_000);
    }

    @Test
    void sucheOhneDateinameMitZehntausendDokumenten() throws Exception {
        List<Benutzer> benutzer = List.of(new Benutzer("fabian", Rolle.INHABER), new Benutzer("joel", Rolle.MITARBEITER),
                new Benutzer("treuhand", Rolle.TREUHAENDER));
        List<Suchanfrage> anfragen = anfragen();
        List<Suchanfrage> aufwaermAnfragen = aufwaermAnfragen();
        assertThat(aufwaermAnfragen).doesNotContainAnyElementsOf(anfragen);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        long[] dauer = new long[SUCHEN];
        long treffer = 0;
        String plan;
        try {
            for (int i = 0; i < AUFWAERMEN; i++) {
                ohneDateiname(worker, benutzer.get(i % benutzer.size()), aufwaermAnfragen.get(i));
            }
            for (int i = 0; i < SUCHEN; i++) {
                Benutzer benutzerFuerSuche = benutzer.get(i % benutzer.size());
                Suchanfrage anfrage = anfragen.get(i);
                Messung<Suchergebnis> messung = messen(worker, () -> kontext.mit(new MandantCode(MANDANT),
                        () -> QuarkusTransaction.requiringNew()
                                .call(() -> port.suchen(anfrage, Sichtregel.fuer(benutzerFuerSuche), false))));
                treffer += messung.ergebnis().gesamt();
                dauer[i] = messung.dauerNanos();
            }
            // ein seltener Begriff (Nummer im Titel genau eines Dokuments), damit der Planer den Index wählen kann
            plan = plan(worker, benutzer.get(1), anfrage("4711", null, null, null, null));
        } finally {
            worker.shutdown();
        }
        Arrays.sort(dauer);
        long median = dauer[SUCHEN / 2] / 1_000_000;
        long p95 = dauer[SUCHEN * 95 / 100] / 1_000_000;
        long max = dauer[SUCHEN - 1] / 1_000_000;
        System.out.printf("Volltextsuche ohne Dateinamen mit %d Dokumenten: Median %d ms, p95 %d ms, Max %d ms "
                + "(%d Suchen, im Mittel %d Treffer)%n", DOKUMENTE, median, p95, max, SUCHEN, treffer / SUCHEN);
        assertThat(plan).as("EXPLAIN der Suche ohne Dateinamen").contains("dokument_volltext_ohne_dateiname_ix");
        assertThat(treffer).as("die Suchen finden Dokumente").isPositive();
        assertThat(p95).as("p95 in ms").isLessThan(1_000);
    }

    @Test
    void suchePrivatmandantMitZehntausendDokumenten() throws Exception {
        privatKonfigurationVersion = privatKonfigurationAnlegen();
        Benutzer treuhaender = new Benutzer("treuhand", Rolle.TREUHAENDER);
        List<Suchanfrage> anfragen = anfragen();
        List<Suchanfrage> aufwaermAnfragen = aufwaermAnfragen();
        assertThat(aufwaermAnfragen).doesNotContainAnyElementsOf(anfragen);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        long[] dauer = new long[SUCHEN];
        long treffer = 0;
        try {
            for (int i = 0; i < AUFWAERMEN; i++) {
                suchen(worker, treuhaender, aufwaermAnfragen.get(i));
            }
            for (int i = 0; i < SUCHEN; i++) {
                Suchanfrage anfrage = anfragen.get(i);
                Messung<Suchergebnis> messung = messen(worker, () -> kontext.mit(new MandantCode(MANDANT),
                        () -> suche.suchen(treuhaender, anfrage)));
                treffer += messung.ergebnis().gesamt();
                dauer[i] = messung.dauerNanos();
            }
        } finally {
            worker.shutdown();
        }
        Arrays.sort(dauer);
        long median = dauer[SUCHEN / 2] / 1_000_000;
        long p95 = dauer[SUCHEN * 95 / 100] / 1_000_000;
        long max = dauer[SUCHEN - 1] / 1_000_000;
        System.out.printf("Privatmandant-Suche mit %d Dokumenten: Median %d ms, p95 %d ms, Max %d ms "
                + "(%d Suchen, keine freigegebenen Jahre)%n", DOKUMENTE, median, p95, max, SUCHEN);
        assertThat(treffer).as("ohne Jahresfreigabe bleiben die Suchtreffer verborgen").isZero();
        assertThat(p95).as("p95 in ms").isLessThan(1_000);
    }

    private int privatKonfigurationAnlegen() throws SQLException {
        String schema = new MandantCode(MANDANT).schema();
        String sql = """
                with aktuell as (
                    select quelle, inhalt from %s.konfiguration_version order by version desc limit 1
                ), geaendert as (
                    select quelle, jsonb_set(inhalt, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true) as inhalt
                    from aktuell
                )
                insert into %s.konfiguration_version (version, wer, grund, quelle, inhalt, sha256)
                select (select max(version) + 1 from %s.konfiguration_version), 'synthetischer-test',
                       'Leistungsmessung Privatmandant', quelle, inhalt,
                       encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                from geaendert
                returning version
                """.formatted(schema, schema, schema);
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql);
             ResultSet zeile = abfrage.executeQuery()) {
            assertThat(zeile.next()).isTrue();
            return zeile.getInt(1);
        }
    }

    private void privatKonfigurationZuruecksetzen() throws SQLException {
        if (privatKonfigurationVersion == null) {
            return;
        }
        String schema = new MandantCode(MANDANT).schema();
        try (Connection verbindung = datenbank.get().getConnection()) {
            verbindung.setAutoCommit(false);
            try (Statement befehl = verbindung.createStatement();
                 PreparedStatement loeschen = verbindung.prepareStatement(
                         "delete from " + schema + ".konfiguration_version where version = ?")) {
                befehl.execute("set local session_replication_role = replica");
                loeschen.setInt(1, privatKonfigurationVersion);
                loeschen.executeUpdate();
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            } finally {
                verbindung.setAutoCommit(true);
            }
        }
    }

    private Suchergebnis ohneDateiname(ExecutorService worker, Benutzer benutzer, Suchanfrage anfrage)
            throws Exception {
        return worker.submit(() -> kontext.mit(new MandantCode(MANDANT), () -> QuarkusTransaction.requiringNew()
                .call(() -> port.suchen(anfrage, Sichtregel.fuer(benutzer), false)))).get(30, TimeUnit.SECONDS);
    }

    /** {@code EXPLAIN} des SQL, das {@code PanacheDokumentSuche} für die Variante ohne Dateinamen ausführt. */
    private String plan(ExecutorService worker, Benutzer benutzer, Suchanfrage anfrage) throws Exception {
        return worker.submit(() -> kontext.mit(new MandantCode(MANDANT), () -> QuarkusTransaction.requiringNew()
                .call(() -> {
                    Map<String, Object> parameter = new HashMap<>();
                    Query abfrage = em.createNativeQuery("explain " + SucheSql.sql(anfrage, Sichtregel.fuer(benutzer),
                            false, parameter));
                    parameter.forEach(abfrage::setParameter);
                    @SuppressWarnings("unchecked")
                    List<String> zeilen = abfrage.getResultList();
                    return String.join("\n", zeilen);
                }))).get(30, TimeUnit.SECONDS);
    }

    /** Dieselben 200 Suchen je Lauf; jede zehnte nach einem Wort, das nur in Dateinamen steht. */
    private List<Suchanfrage> anfragen() {
        List<Suchanfrage> anfragen = new ArrayList<>();
        for (int i = 0; i < SUCHEN; i++) {
            String begriff = i % 10 == 9 ? DATEIWOERTER[i % DATEIWOERTER.length] : wort();
            anfragen.add(switch (i % 5) {
                case 0 -> anfrage(begriff, null, null, null, null);
                case 1 -> anfrage(begriff + " " + wort(), null, null, null, null);
                case 2 -> anfrage(begriff, ARTEN[i % ARTEN.length], LocalDate.of(2024, 1, 1), Richtung.EINNAHME, null);
                case 3 -> anfrage("\"" + begriff + " " + wort() + "\" -" + wort(), null, null, null, null);
                default -> anfrage(null, ARTEN[i % ARTEN.length], LocalDate.of(2023, 1, 1), null,
                        String.format("%d-%03d", 2023 + i % 3, i * 3 % 1000));
            });
        }
        return anfragen;
    }

    private List<Suchanfrage> aufwaermAnfragen() {
        List<Suchanfrage> anfragen = new ArrayList<>();
        for (int i = 0; i < AUFWAERMEN; i++) {
            String begriff = AUFWAERM_WOERTER[i % AUFWAERM_WOERTER.length];
            String zweitesWort = AUFWAERM_WOERTER[(i + 1) % AUFWAERM_WOERTER.length];
            String ausgeschlossen = AUFWAERM_WOERTER[(i + 2) % AUFWAERM_WOERTER.length];
            anfragen.add(switch (i % 5) {
                case 0 -> anfrage(begriff, null, null, null, null);
                case 1 -> anfrage(begriff + " " + zweitesWort, null, null, null, null);
                case 2 -> anfrage(begriff, ARTEN[i % ARTEN.length], LocalDate.of(2024, 1, 1), Richtung.EINNAHME, null);
                case 3 -> anfrage("\"" + begriff + " " + zweitesWort + "\" -" + ausgeschlossen, null, null, null, null);
                default -> anfrage(null, ARTEN[i % ARTEN.length], LocalDate.of(2023, 1, 1), null,
                        String.format("%d-%03d", 2023 + i % 3, i * 3 + 1));
            });
        }
        return anfragen;
    }

    private static Suchanfrage anfrage(String begriff, String art, LocalDate datumVon, Richtung richtung,
                                       String belegnummer) {
        return new Suchanfrage(begriff, art, null, datumVon, null, null, null, richtung, null, null, null, belegnummer,
                null, 0, Suchanfrage.GROESSE_STANDARD);
    }

    private Suchergebnis suchen(ExecutorService worker, Benutzer benutzer, Suchanfrage anfrage) throws Exception {
        return worker.submit(() -> kontext.mit(new MandantCode(MANDANT), () -> suche.suchen(benutzer, anfrage)))
                .get(30, TimeUnit.SECONDS);
    }

    private <T> Messung<T> messen(ExecutorService worker, Callable<T> arbeit) throws Exception {
        return worker.submit(() -> {
            long start = System.nanoTime();
            T ergebnis = arbeit.call();
            return new Messung<>(ergebnis, System.nanoTime() - start);
        }).get(30, TimeUnit.SECONDS);
    }

    private String wort() {
        return WOERTER[zufall.nextInt(WOERTER.length)];
    }

    /** Rund 1'500 Zeichen synthetischer Text, damit Rang und Auszug realistisch viel zu tun haben. */
    private String text() {
        StringBuilder text = new StringBuilder();
        while (text.length() < 1_500) {
            text.append(wort()).append(zufall.nextInt(4) == 0 ? ". " : " ");
        }
        return text.toString();
    }
}
