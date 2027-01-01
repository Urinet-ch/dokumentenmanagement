package ch.urinet.archiv.export.adapter.out.persistence;

import ch.urinet.archiv.export.application.ExportVerwaltung;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportFehlerart;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeRepository;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reihenfolge und Begrenzung von {@code neueste} gegen die echte Abfrage (Req 7.1): neueste zuerst, bei gleichem
 * Erstellzeitpunkt nach Id, höchstens die verlangte Anzahl. Die Testzeilen liegen im Jahr 2100 und verdrängen damit
 * Zeilen anderer Tests; sie sind {@code FEHLER}, weil höchstens ein Export gleichzeitig {@code OFFEN} sein darf.
 */
@QuarkusTest
class JdbcExportRepositoryTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Instant BASIS = Instant.parse("2100-01-01T00:00:00Z");

    @Inject
    JdbcExportRepository repository;

    @Inject
    JahresfreigabeRepository freigaben;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    AgroalDataSource datenbank;

    private final ExecutorService thread = Executors.newSingleThreadExecutor();
    private final List<UUID> angelegt = new ArrayList<>();

    @AfterEach
    void aufraeumen() throws SQLException {
        thread.shutdownNow();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement(
                     "delete from " + MANDANT.schema() + ".export where id = ?")) {
            for (UUID id : angelegt) {
                loeschen.setObject(1, id);
                loeschen.executeUpdate();
            }
        }
    }

    @Test
    void neuesteLiefertHoechstensDieAnzahlNeuesteZuerstUndBeiGleichheitNachId() throws Exception {
        mandantVorhanden();
        // 24 Zeilen, je zwei mit gleichem Zeitpunkt; in gemischter Reihenfolge eingefügt
        List<Zeile> zeilen = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            zeilen.add(new Zeile(new UUID(0xE000, i + 1), BASIS.minusSeconds(i / 2)));
        }
        List<Zeile> erwartet = zeilen.stream()
                .sorted(Comparator.comparing(Zeile::erstellt).reversed().thenComparing(Zeile::id))
                .limit(ExportVerwaltung.LISTE).toList();
        List<Zeile> gemischt = new ArrayList<>(zeilen);
        Collections.shuffle(gemischt, new java.util.Random(7));
        for (Zeile zeile : gemischt) {
            einfuegen(zeile);
        }

        List<Export> liste = thread.submit(() -> kontext.mit(MANDANT, () -> QuarkusTransaction.requiringNew()
                .call(() -> repository.neueste(ExportVerwaltung.LISTE)))).get(30, TimeUnit.SECONDS);

        assertThat(liste).hasSize(ExportVerwaltung.LISTE);
        assertThat(liste).extracting(Export::id).containsExactlyElementsOf(erwartet.stream().map(Zeile::id).toList());
        assertThat(liste).extracting(Export::erstellt)
                .containsExactlyElementsOf(erwartet.stream().map(Zeile::erstellt).toList());
    }

    @Test
    void jahresfreigabeFilterGreiftVorDerGrenzeDerTreuhanderliste() throws Exception {
        mandantVorhanden();
        String benutzer = "probe-" + UUID.randomUUID();
        List<Zeile> widerrufene = new ArrayList<>();
        for (int i = 0; i < ExportVerwaltung.LISTE + 5; i++) {
            int jahr = 2025 - i;
            Zeile zeile = new Zeile(UUID.randomUUID(), BASIS.minusSeconds(i));
            widerrufene.add(zeile);
            exportzeile(zeile, jahr, benutzer, "TREUHAENDER");
            jahresfreigabe(jahr, benutzer, true);
        }
        Zeile freigegeben = new Zeile(UUID.randomUUID(), BASIS.minusSeconds(100));
        exportzeile(freigegeben, 1999, benutzer, "TREUHAENDER");
        jahresfreigabe(1999, benutzer, false);

        List<Export> liste = imMandanten(() -> repository.neuesteEigeneFreigegebene(
                ExportVerwaltung.LISTE, benutzer, "TREUHAENDER"));

        assertThat(liste).extracting(Export::id).containsExactly(freigegeben.id());
    }

    @Test
    void widerrufSchreibtAuchOhneOderNachVorherigemWiderrufEineZeile() throws Exception {
        mandantVorhanden();
        String benutzer = "probe-" + UUID.randomUUID();
        int jahr = 8492;
        try {
            imMandanten(() -> {
                freigaben.widerrufen(MANDANT, jahr, benutzer, "probe-inhaber", BASIS);
                freigaben.widerrufen(MANDANT, jahr, benutzer, "probe-inhaber", BASIS.plusSeconds(1));
                return null;
            });
            assertThat(imMandanten(() -> freigaben.letzterStand(jahr, benutzer)).orElseThrow().aktiv()).isFalse();
            imMandanten(() -> {
                freigaben.freigeben(MANDANT, jahr, benutzer, "probe-inhaber", BASIS.plusSeconds(2));
                return null;
            });
            assertThat(imMandanten(() -> freigaben.letzterStand(jahr, benutzer)).orElseThrow().aktiv()).isTrue();
            imMandanten(() -> {
                freigaben.widerrufen(MANDANT, jahr, benutzer, "probe-inhaber", BASIS.plusSeconds(3));
                return null;
            });
            assertThat(imMandanten(() -> freigaben.letzterStand(jahr, benutzer)).orElseThrow().aktiv()).isFalse();
            try (Connection c = datenbank.getConnection();
                 PreparedStatement p = c.prepareStatement("select count(*) from " + MANDANT.schema()
                         + ".steuer_jahresfreigabe where jahr = ? and treuhaender_id = ?")) {
                p.setInt(1, jahr);
                p.setString(2, benutzer);
                try (ResultSet r = p.executeQuery()) {
                    assertThat(r.next()).isTrue();
                    assertThat(r.getInt(1)).isEqualTo(4);
                }
            }
        } finally {
            try (Connection c = datenbank.getConnection()) {
                c.setAutoCommit(false);
                try (var s = c.createStatement()) {
                    s.execute("set local session_replication_role = replica");
                    try (PreparedStatement p = c.prepareStatement("delete from " + MANDANT.schema()
                            + ".steuer_jahresfreigabe where jahr = ? and treuhaender_id = ?")) {
                        p.setInt(1, jahr);
                        p.setString(2, benutzer);
                        p.executeUpdate();
                    }
                    c.commit();
                } catch (Exception e) {
                    c.rollback();
                    throw e;
                }
            }
        }
    }

    @Test
    void aktiveFreigabenGebenNurDenLetztenAktivenStandDesMandantenZurueck() throws Exception {
        MandantCode vhfGsk = new MandantCode("vhf-gsk");
        mandantVorhanden();
        mandantVorhanden(vhfGsk);
        String benutzer = "probe-" + UUID.randomUUID();
        int jahr = 8431;
        Instant erteilt = BASIS.plusSeconds(10);
        try {
            imMandanten(() -> {
                freigaben.freigeben(MANDANT, jahr, benutzer, "probe-inhaber", BASIS);
                freigaben.widerrufen(MANDANT, jahr, benutzer, "probe-inhaber", BASIS.plusSeconds(1));
                freigaben.freigeben(MANDANT, jahr, benutzer, "probe-inhaber", erteilt);
                return null;
            });
            imMandanten(vhfGsk, () -> {
                freigaben.freigeben(vhfGsk, jahr, benutzer, "probe-inhaber", BASIS);
                return null;
            });

            List<Jahresfreigabe> urinet = nurVon(benutzer, imMandanten(() -> freigaben.aktiveFreigaben(MANDANT)));
            List<Jahresfreigabe> vhf = nurVon(benutzer, imMandanten(vhfGsk, () -> freigaben.aktiveFreigaben(vhfGsk)));

            assertThat(urinet).singleElement().satisfies(freigabe -> {
                assertThat(freigabe.mandant()).isEqualTo(MANDANT.wert());
                assertThat(freigabe.jahr()).isEqualTo(jahr);
                assertThat(freigabe.treuhaenderId()).isEqualTo(benutzer);
                assertThat(freigabe.freigegebenAm()).isEqualTo(erteilt);
                assertThat(freigabe.aktiv()).isTrue();
            });
            assertThat(vhf).singleElement().satisfies(freigabe -> {
                assertThat(freigabe.mandant()).isEqualTo(vhfGsk.wert());
                assertThat(freigabe.treuhaenderId()).isEqualTo(benutzer);
            });
        } finally {
            freigabenEntfernen(MANDANT, jahr, benutzer);
            freigabenEntfernen(vhfGsk, jahr, benutzer);
        }
    }

    @Test
    void fehlerzeilenVorDerFehlerartLassenSichLadenUndLeseneKeineArtVor() throws Exception {
        mandantVorhanden();
        UUID ohneAlles = new UUID(0xE001, 1);
        UUID nurFehlerId = new UUID(0xE001, 2);
        UUID fehlerId = UUID.randomUUID();
        fehlerzeile(ohneAlles, null, null);
        fehlerzeile(nurFehlerId, fehlerId, null);

        Export a = imMandanten(() -> repository.laden(ohneAlles)).orElseThrow();
        Export b = imMandanten(() -> repository.laden(nurFehlerId)).orElseThrow();

        assertThat(a.status()).isEqualTo(ExportStatus.FEHLER);
        assertThat(a.fehlerId()).isEmpty();
        assertThat(a.fehlerart()).isEmpty();
        assertThat(b.fehlerId()).contains(fehlerId);
        assertThat(b.fehlerart()).isEmpty();
    }

    @Test
    void fehlerSchreibtIdUndArtNurBeiOffenenExporten() throws Exception {
        mandantVorhanden();
        UUID offen = new UUID(0xE002, 1);
        UUID fertigerFehler = new UUID(0xE002, 2);
        UUID alteId = UUID.randomUUID();
        fehlerzeile(fertigerFehler, alteId, ExportFehlerart.ZEITGRENZE.name());
        offen(offen);

        boolean schonFehler = imMandanten(() -> repository.fehler(fertigerFehler, UUID.randomUUID(),
                ExportFehlerart.VERWAIST));
        UUID neueId = UUID.randomUUID();
        boolean geschrieben = imMandanten(() -> repository.fehler(offen, neueId, ExportFehlerart.VERWAIST));
        boolean zweimal = imMandanten(() -> repository.fehler(offen, UUID.randomUUID(), ExportFehlerart.FEHLGESCHLAGEN));

        assertThat(schonFehler).as("ein Fehler wird nicht überschrieben").isFalse();
        assertThat(geschrieben).isTrue();
        assertThat(zweimal).as("der erste Fehlversuch bleibt stehen").isFalse();
        Export unveraendert = imMandanten(() -> repository.laden(fertigerFehler)).orElseThrow();
        assertThat(unveraendert.fehlerId()).contains(alteId);
        assertThat(unveraendert.fehlerart()).contains(ExportFehlerart.ZEITGRENZE);
        Export gesetzt = imMandanten(() -> repository.laden(offen)).orElseThrow();
        assertThat(gesetzt.status()).isEqualTo(ExportStatus.FEHLER);
        assertThat(gesetzt.fehlerId()).contains(neueId);
        assertThat(gesetzt.fehlerart()).contains(ExportFehlerart.VERWAIST);
    }

    @Test
    void dieDatenbankLehntEineUnbekannteFehlerartAb() throws Exception {
        mandantVorhanden();
        UUID id = new UUID(0xE003, 1);

        assertThatThrownBy(() -> fehlerzeile(id, UUID.randomUUID(), "verwaist")).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> fehlerzeile(id, UUID.randomUUID(), "ABGESTUERZT")).isInstanceOf(SQLException.class);
    }

    private <T> T imMandanten(java.util.concurrent.Callable<T> arbeit) throws Exception {
        return imMandanten(MANDANT, arbeit);
    }

    private <T> T imMandanten(MandantCode mandant, java.util.concurrent.Callable<T> arbeit) throws Exception {
        return thread.submit(() -> kontext.mit(mandant, () -> QuarkusTransaction.requiringNew().call(arbeit)))
                .get(30, TimeUnit.SECONDS);
    }

    /** Die Tabelle ist append-only, andere Tests lassen darum eigene Freigaben stehen. */
    private static List<Jahresfreigabe> nurVon(String benutzer, List<Jahresfreigabe> freigaben) {
        return freigaben.stream().filter(f -> f.treuhaenderId().equals(benutzer)).toList();
    }

    private void freigabenEntfernen(MandantCode mandant, int jahr, String benutzer) throws SQLException {
        try (Connection verbindung = datenbank.getConnection()) {
            verbindung.setAutoCommit(false);
            try (var befehl = verbindung.createStatement()) {
                befehl.execute("set local session_replication_role = replica");
                try (PreparedStatement loeschen = verbindung.prepareStatement(
                        "delete from " + mandant.schema()
                                + ".steuer_jahresfreigabe where jahr = ? and treuhaender_id = ?")) {
                    loeschen.setInt(1, jahr);
                    loeschen.setString(2, benutzer);
                    loeschen.executeUpdate();
                }
                verbindung.commit();
            } catch (SQLException e) {
                verbindung.rollback();
                throw e;
            }
        }
    }

    private void fehlerzeile(UUID id, UUID fehlerId, String art) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".export (id, geschaeftsjahr, status, benutzer, rolle, erstellt, fehler_id, fehler_art) "
                     + "values (?, 2025, 'FEHLER', 'probe-export', 'INHABER', ?, ?, ?)")) {
            einfuegen.setObject(1, id);
            einfuegen.setTimestamp(2, Timestamp.from(BASIS.minusSeconds(5000)));
            einfuegen.setObject(3, fehlerId);
            einfuegen.setObject(4, art);
            angelegt.add(id);
            einfuegen.executeUpdate();
        }
    }

    private void offen(UUID id) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".export (id, geschaeftsjahr, status, benutzer, rolle, erstellt) "
                     + "values (?, 2025, 'OFFEN', 'probe-export', 'INHABER', ?)")) {
            einfuegen.setObject(1, id);
            einfuegen.setTimestamp(2, Timestamp.from(BASIS.minusSeconds(5000)));
            angelegt.add(id);
            einfuegen.executeUpdate();
        }
    }

    private record Zeile(UUID id, Instant erstellt) {
    }

    private void einfuegen(Zeile zeile) throws SQLException {
        exportzeile(zeile, 2025, "probe-export", "INHABER");
    }

    private void exportzeile(Zeile zeile, int jahr, String benutzer, String rolle) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".export (id, geschaeftsjahr, status, benutzer, rolle, erstellt, fehler_id) "
                     + "values (?, ?, 'FEHLER', ?, ?, ?, ?)")) {
            einfuegen.setObject(1, zeile.id());
            einfuegen.setInt(2, jahr);
            einfuegen.setString(3, benutzer);
            einfuegen.setString(4, rolle);
            einfuegen.setTimestamp(5, Timestamp.from(zeile.erstellt()));
            einfuegen.setObject(6, UUID.randomUUID());
            einfuegen.executeUpdate();
            angelegt.add(zeile.id());
        }
    }

    private void jahresfreigabe(int jahr, String benutzer, boolean widerrufen) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement("insert into " + MANDANT.schema()
                     + ".steuer_jahresfreigabe (mandant, jahr, treuhaender_id, freigegeben_von, freigegeben_am, "
                     + "widerrufen_von, widerrufen_am) values (?, ?, ?, ?, ?, ?, ?)")) {
            einfuegen.setString(1, MANDANT.wert());
            einfuegen.setInt(2, jahr);
            einfuegen.setString(3, benutzer);
            einfuegen.setString(4, "probe-inhaber");
            einfuegen.setTimestamp(5, Timestamp.from(BASIS.minusSeconds(1000)));
            einfuegen.setString(6, widerrufen ? "probe-inhaber" : null);
            einfuegen.setTimestamp(7, widerrufen ? Timestamp.from(BASIS.minusSeconds(500)) : null);
            einfuegen.executeUpdate();
        }
    }

    private void mandantVorhanden() throws SQLException {
        mandantVorhanden(MANDANT);
    }

    private void mandantVorhanden(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, mandant.wert());
            try (ResultSet zeile = abfrage.executeQuery()) {
                if (zeile.next()) {
                    return;
                }
            }
        }
        provisionierung.anlegen(mandant.wert(), null, null);
    }
}
