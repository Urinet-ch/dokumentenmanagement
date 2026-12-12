package ch.urinet.archiv.export.adapter.out.persistence;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.export.application.ExportBelege;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class JdbcExportBelegeTest {
    private static final int JAHR = 8491;

    @Inject JdbcExportBelege belege;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;

    @Test
    void hauptfassungUndZwischenfassungMuessenSichtbarSein() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            MandantCode mandant = new MandantCode(code);
            try (Connection c = datenbank.getConnection();
                 PreparedStatement p = c.prepareStatement("select 1 from public.mandant where code = ?")) {
                p.setString(1, code);
                try (var r = p.executeQuery()) {
                    if (!r.next()) provisionierung.anlegen(code, null, null);
                }
            }
            List<UUID> ids = new ArrayList<>();
            try {
                UUID beilage = dokument(code, "NORMAL", false, ids);
                UUID zwischen = dokument(code, "PERSONAL", false, ids);
                UUID haupt = dokument(code, "NORMAL", true, ids);
                beziehung(mandant, beilage, zwischen);
                beziehung(mandant, zwischen, haupt);

                Sichtregel sicht = Sichtregel.fuer(new Benutzer("test-person", Rolle.MITARBEITER));
                try (var thread = Executors.newSingleThreadExecutor()) {
                    var gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isNull();
                    var inhaber = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100)))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(inhaber).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(haupt);

                    vertraulichkeit(mandant, zwischen, "NORMAL");
                    vertraulichkeit(mandant, haupt, "PERSONAL");
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isNull();

                    vertraulichkeit(mandant, haupt, "NORMAL");
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(haupt);

                    UUID zweiteHauptfassung = dokument(code, "NORMAL", true, ids);
                    beziehung(mandant, beilage, zweiteHauptfassung);
                    UUID ersteHauptfassung = haupt.toString().compareTo(zweiteHauptfassung.toString()) < 0
                            ? haupt : zweiteHauptfassung;
                    gefiltert = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(JAHR, Optional.empty(), 100, Optional.of(sicht))))
                            .get(30, TimeUnit.SECONDS);
                    assertThat(gefiltert).filteredOn(b -> b.id().equals(beilage))
                            .singleElement().extracting(ExportBelege.Beleg::beilageZu).isEqualTo(ersteHauptfassung);
                }
            } finally {
                try (Connection c = datenbank.getConnection()) {
                    c.setAutoCommit(false);
                    try (var s = c.createStatement()) {
                        s.execute("set local session_replication_role = replica");
                        try (PreparedStatement p = c.prepareStatement("delete from " + mandant.schema()
                                + ".dokument_beziehung where von_id = any (?) or zu_id = any (?)")) {
                            p.setArray(1, c.createArrayOf("uuid", ids.toArray()));
                            p.setArray(2, c.createArrayOf("uuid", ids.toArray()));
                            p.executeUpdate();
                        }
                        c.commit();
                    } catch (Exception e) {
                        c.rollback();
                        throw e;
                    }
                }
                Testdokumente.loeschen(datenbank, code, ids);
            }
        }
    }

    @Test
    void belegdatum2026BleibtBeiEingang2027ImExport2026() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            MandantCode mandant = new MandantCode(code);
            mandantVorhanden(code);
            List<UUID> ids = new ArrayList<>();
            try {
                UUID spaeterEingegangen = dokument(code, "NORMAL", true, ids);
                try (Connection c = datenbank.getConnection();
                     PreparedStatement p = c.prepareStatement("update " + mandant.schema()
                             + ".dokument set datum = ?, eingang = ?, geschaeftsjahr = ? where id = ?")) {
                    p.setObject(1, LocalDate.of(2026, 12, 17));
                    p.setTimestamp(2, Timestamp.from(Instant.parse("2027-01-05T00:30:00Z")));
                    p.setInt(3, 2026);
                    p.setObject(4, spaeterEingegangen);
                    p.executeUpdate();
                }

                try (var thread = Executors.newSingleThreadExecutor()) {
                    var export2026 = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(2026, Optional.empty(), 100))).get(30, TimeUnit.SECONDS);
                    var export2027 = thread.submit(() -> kontext.mit(mandant,
                            () -> belege.seite(2027, Optional.empty(), 100))).get(30, TimeUnit.SECONDS);
                    assertThat(export2026).extracting(ExportBelege.Beleg::id).contains(spaeterEingegangen);
                    assertThat(export2027).extracting(ExportBelege.Beleg::id).doesNotContain(spaeterEingegangen);
                }
            } finally {
                Testdokumente.loeschen(datenbank, code, ids);
            }
        }
    }

    @Test
    void privaterTreuhanderSiehtSteuerbelegeNurMitAktiverJahresfreigabe() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk")) {
            steuerjahrUndFreigaben(new MandantCode(code));
        }
    }

    private void steuerjahrUndFreigaben(MandantCode mandant) throws Exception {
        mandantVorhanden(mandant.wert());
        String treuhaender = "synthetischer-treuhaender-" + UUID.randomUUID();
        String vorherigeKonfiguration = konfiguration(mandant);
        List<UUID> dokumente = new ArrayList<>();
        UUID markierung = UUID.randomUUID();
        UUID weitereMarkierung = UUID.randomUUID();
        UUID abgelehnteMarkierung = UUID.randomUUID();
        try {
            mandantenartPrivat(mandant, vorherigeKonfiguration);
            UUID dokument = dokument(mandant.wert(), "NORMAL", true, dokumente);
            UUID abgelehntesDokument = dokument(mandant.wert(), "NORMAL", true, dokumente);
            geschaeftsjahrSetzen(mandant, dokument, 2024);
            markierungAnlegen(mandant, markierung, dokument, treuhaender, 2025);
            markierungAnlegen(mandant, abgelehnteMarkierung, abgelehntesDokument, treuhaender, 2025);
            markierungVersionAnlegen(mandant, abgelehnteMarkierung, 2025, "ABGELEHNT");
            jahresfreigabeAnlegen(mandant, treuhaender, 2025, false);

            Sichtregel sicht = Sichtregel.fuer(new Benutzer(treuhaender, Rolle.TREUHAENDER));
            try (var thread = Executors.newSingleThreadExecutor()) {
                var aktiv = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2025, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(aktiv).extracting(ExportBelege.Beleg::id).contains(dokument).doesNotContain(abgelehntesDokument);
                var vorjahr = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2024, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(vorjahr).extracting(ExportBelege.Beleg::id).doesNotContain(dokument);
                var inhaber = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2024, Optional.empty(), 100)))
                        .get(30, TimeUnit.SECONDS);
                assertThat(inhaber).extracting(ExportBelege.Beleg::id).contains(dokument);

                markierungAnlegen(mandant, weitereMarkierung, dokument, treuhaender, 2024);
                var teilweiseFreigegeben = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2025, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(teilweiseFreigegeben).extracting(ExportBelege.Beleg::id).doesNotContain(dokument);
                jahresfreigabeAnlegen(mandant, treuhaender, 2024, false);
                var beideFreigegeben = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2025, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(beideFreigegeben).extracting(ExportBelege.Beleg::id).contains(dokument);

                jahresfreigabeAnlegen(mandant, treuhaender, 2025, true);
                var widerrufen = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2025, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(widerrufen).extracting(ExportBelege.Beleg::id).doesNotContain(dokument);
                jahresfreigabeAnlegen(mandant, treuhaender, 2025, false);
                markierungAufNeuesJahrSetzen(mandant, markierung, 2024);
                var altesSteuerjahr = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2025, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(altesSteuerjahr).extracting(ExportBelege.Beleg::id).doesNotContain(dokument);
                var neuesSteuerjahr = thread.submit(() -> kontext.mit(mandant,
                        () -> belege.seite(2024, Optional.empty(), 100, Optional.of(sicht))))
                        .get(30, TimeUnit.SECONDS);
                assertThat(neuesSteuerjahr).extracting(ExportBelege.Beleg::id).contains(dokument);
            }
        } finally {
            try (Connection verbindung = datenbank.getConnection()) {
                verbindung.setAutoCommit(false);
                try (Statement befehl = verbindung.createStatement()) {
                    befehl.execute("set local session_replication_role = replica");
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + mandant.schema()
                                    + ".steuer_markierung_version where markierung_id = any (?)")) {
                        loeschen.setArray(1, verbindung.createArrayOf("uuid",
                                new UUID[]{markierung, weitereMarkierung, abgelehnteMarkierung}));
                        loeschen.executeUpdate();
                    }
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + mandant.schema() + ".steuer_markierung where id = any (?)")) {
                        loeschen.setArray(1, verbindung.createArrayOf("uuid",
                                new UUID[]{markierung, weitereMarkierung, abgelehnteMarkierung}));
                        loeschen.executeUpdate();
                    }
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + mandant.schema()
                                    + ".steuer_jahresfreigabe where treuhaender_id = ?")) {
                        loeschen.setString(1, treuhaender);
                        loeschen.executeUpdate();
                    }
                    verbindung.commit();
                } catch (Exception e) {
                    verbindung.rollback();
                    throw e;
                }
            }
            Testdokumente.loeschen(datenbank, mandant.wert(), dokumente);
            konfigurationWiederherstellen(mandant, vorherigeKonfiguration);
        }
    }

    private void markierungAufNeuesJahrSetzen(MandantCode mandant, UUID id, int jahr) throws Exception {
        markierungVersionAnlegen(mandant, id, jahr, "BESTAETIGT");
    }

    private void markierungVersionAnlegen(MandantCode mandant, UUID id, int jahr, String status) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("""
                     insert into %s.steuer_markierung_version
                         (markierung_id, version, steuerjahr, kategorie_code, kategorie_name, kategorie_bereich,
                          status, status_vorher, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                          begruendung, konfigurationsversion, geaendert_von, zeit_utc)
                     select markierung_id, 2, ?, kategorie_code, kategorie_name, kategorie_bereich,
                            ?, status, betrag_uebernommen, waehrung, betrag_quelle, teilbetrag,
                            begruendung, konfigurationsversion, geaendert_von, now()
                     from %s.steuer_markierung_version where markierung_id = ? and version = 1
                     """.formatted(mandant.schema(), mandant.schema()))) {
            p.setInt(1, jahr);
            p.setString(2, status);
            p.setObject(3, id);
            p.executeUpdate();
        }
    }

    private void mandantVorhanden(String code) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("select 1 from public.mandant where code = ?")) {
            p.setString(1, code);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) provisionierung.anlegen(code, null, null);
            }
        }
    }

    private String konfiguration(MandantCode mandant) throws Exception {
        try (Connection c = datenbank.getConnection();
             Statement s = c.createStatement();
             ResultSet r = s.executeQuery("select inhalt::text from " + mandant.schema()
                     + ".konfiguration_version order by version desc limit 1")) {
            assertThat(r.next()).isTrue();
            return r.getString(1);
        }
    }

    private void mandantenartPrivat(MandantCode mandant, String inhalt) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("""
                     with naechste as (
                         select coalesce(max(version), 0) + 1 as nummer from %s.konfiguration_version
                     ), neu as (
                         select nummer, jsonb_set(
                             jsonb_set(?::jsonb, '{steuer,mandantenart}', '"PRIVAT"'::jsonb, true),
                             '{version}', to_jsonb(nummer), true) as inhalt
                         from naechste
                     )
                     insert into %s.konfiguration_version (version, wer, quelle, inhalt, sha256)
                     select nummer, 'synthetischer-test', 'DATEI', inhalt,
                         encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                     from neu
                     """.formatted(mandant.schema(), mandant.schema()))) {
            p.setString(1, inhalt);
            p.executeUpdate();
        }
    }

    private void konfigurationWiederherstellen(MandantCode mandant, String inhalt) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("""
                     with naechste as (
                         select coalesce(max(version), 0) + 1 as nummer from %s.konfiguration_version
                     ), neu as (
                         select nummer, jsonb_set(?::jsonb, '{version}', to_jsonb(nummer), true) as inhalt
                         from naechste
                     )
                     insert into %s.konfiguration_version (version, wer, quelle, inhalt, sha256)
                     select nummer, 'synthetischer-test', 'DATEI', inhalt,
                         encode(sha256(convert_to(inhalt::text, 'UTF8')), 'hex')
                     from neu
                     """.formatted(mandant.schema(), mandant.schema()))) {
            p.setString(1, inhalt);
            p.executeUpdate();
        }
    }

    private void markierungAnlegen(MandantCode mandant, UUID id, UUID dokument, String treuhaender, int jahr)
            throws Exception {
        Instant jetzt = Instant.now();
        try (Connection c = datenbank.getConnection();
             PreparedStatement markierungEinfuegen = c.prepareStatement("insert into " + mandant.schema()
                     + ".steuer_markierung (id, dokument_id, erstellt_von, erstellt_am) values (?, ?, ?, ?)");
             PreparedStatement versionEinfuegen = c.prepareStatement("insert into " + mandant.schema()
                     + ".steuer_markierung_version (markierung_id, version, steuerjahr, kategorie_code, "
                     + "kategorie_name, kategorie_bereich, status, status_vorher, betrag_uebernommen, waehrung, "
                     + "betrag_quelle, teilbetrag, begruendung, konfigurationsversion, geaendert_von, zeit_utc) "
                     + "values (?, 1, ?, 'SYNTHETISCH', 'Synthetisch', 'PRIVAT', 'BESTAETIGT', null, "
                     + "0, 'CHF', 'DOKUMENT', false, null, 'test', ?, ?)")) {
            markierungEinfuegen.setObject(1, id);
            markierungEinfuegen.setObject(2, dokument);
            markierungEinfuegen.setString(3, treuhaender);
            markierungEinfuegen.setTimestamp(4, Timestamp.from(jetzt));
            markierungEinfuegen.executeUpdate();
            versionEinfuegen.setObject(1, id);
            versionEinfuegen.setInt(2, jahr);
            versionEinfuegen.setString(3, treuhaender);
            versionEinfuegen.setTimestamp(4, Timestamp.from(jetzt));
            versionEinfuegen.executeUpdate();
        }
    }

    private void jahresfreigabeAnlegen(MandantCode mandant, String treuhaender, int jahr, boolean widerrufen)
            throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("insert into " + mandant.schema()
                     + ".steuer_jahresfreigabe (mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am, "
                     + "widerrufen_von, widerrufen_am) values (?, ?, ?, 'synthetischer-inhaber', ?, ?, ?)")) {
            Timestamp freigegeben = Timestamp.from(Instant.now());
            p.setString(1, mandant.wert());
            p.setInt(2, jahr);
            p.setString(3, treuhaender);
            p.setTimestamp(4, freigegeben);
            p.setString(5, widerrufen ? "synthetischer-inhaber" : null);
            p.setTimestamp(6, widerrufen ? Timestamp.from(Instant.now()) : null);
            p.executeUpdate();
        }
    }

    private void geschaeftsjahrSetzen(MandantCode mandant, UUID dokument, int jahr) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("update " + mandant.schema()
                     + ".dokument set geschaeftsjahr = ? where id = ?")) {
            p.setInt(1, jahr);
            p.setObject(2, dokument);
            p.executeUpdate();
        }
    }

    private UUID dokument(String code, String vertraulichkeit, boolean hauptfassung, List<UUID> ids) throws Exception {
        UUID id = Testdokumente.anlegen(datenbank,
                new Testdokumente.Angaben(code, null, vertraulichkeit, true, "test-person", null, "ARCHIVIERT"));
        ids.add(id);
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("update " + new MandantCode(code).schema()
                     + ".dokument set geschaeftsjahr = ?, hauptfassung = ? where id = ?")) {
            p.setInt(1, JAHR);
            p.setBoolean(2, hauptfassung);
            p.setObject(3, id);
            p.executeUpdate();
        }
        return id;
    }

    private void beziehung(MandantCode mandant, UUID von, UUID zu) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("insert into " + mandant.schema()
                     + ".dokument_beziehung (id, von_id, zu_id, typ, erstellt_von) values (?, ?, ?, 'FASSUNG', ?)")) {
            p.setObject(1, UUID.randomUUID());
            p.setObject(2, von);
            p.setObject(3, zu);
            p.setString(4, "synthetischer-test");
            p.executeUpdate();
        }
    }

    private void vertraulichkeit(MandantCode mandant, UUID id, String stufe) throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement p = c.prepareStatement("update " + mandant.schema()
                     + ".dokument set vertraulichkeit = ? where id = ?")) {
            p.setString(1, stufe);
            p.setObject(2, id);
            p.executeUpdate();
        }
    }
}
