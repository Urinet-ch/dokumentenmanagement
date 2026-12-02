package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelTrennungSpeicher;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class PanacheSeitenAnalyseSpeicherTest {
    private static final MandantCode A = new MandantCode("urinet");
    private static final MandantCode B = new MandantCode("vhf-gsk");
    private final UUID stapel = UUID.randomUUID();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    @Inject PanacheSeitenAnalyseSpeicher speicher;
    @Inject PanacheStapelTrennungSpeicher trennungSpeicher;
    @Inject MandantKontext kontext;
    @Inject MandantProvisionierung provisionierung;
    @Inject Instance<AgroalDataSource> datenbank;

    @BeforeEach
    void anlegen() throws SQLException {
        for (MandantCode mandant : List.of(A, B)) {
            if (!vorhanden(mandant)) {
                provisionierung.anlegen(mandant.wert(), null, null);
            }
            try (Connection verbindung = datenbank.get().getConnection();
                 PreparedStatement insert = verbindung.prepareStatement("""
                         insert into %s.stapel (id, profil, eingang, sha256, groesse, s3_schluessel, status, empfangen)
                         values (?, 'STAPEL', 'SFTP', ?, 1, 'synthetisch', 'EMPFANGEN', now())
                         """.formatted(mandant.schema()))) {
                insert.setObject(1, stapel);
                insert.setString(2, stapel.toString().replace("-", "") + "0".repeat(32));
                insert.executeUpdate();
            }
        }
    }

    @AfterEach
    void entfernen() throws SQLException {
        worker.shutdownNow();
        try (Connection verbindung = datenbank.get().getConnection()) {
            for (MandantCode mandant : List.of(A, B)) {
                for (String tabelle : List.of("stapel_seite", "dokument", "stapel")) {
                    String spalte = tabelle.equals("stapel") ? "id" : "stapel_id";
                    try (PreparedStatement loeschen = verbindung.prepareStatement(
                            "delete from " + mandant.schema() + "." + tabelle + " where " + spalte + " = ?")) {
                        loeschen.setObject(1, stapel);
                        loeschen.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void speichertUndErsetztNurSeitenDesAktuellenMandanten() throws Exception {
        var trenn = new AnalysierteSeite(1, AnalysierteSeite.Typ.TRENN,
                TrennblattCode.trenn("QUITTUNG"), new BigDecimal("0.001"));
        var inhalt = new AnalysierteSeite(2, AnalysierteSeite.Typ.INHALT, null, new BigDecimal("0.12"),
                new BigDecimal("150.123456"));
        var leer = new AnalysierteSeite(1, AnalysierteSeite.Typ.LEER, null, BigDecimal.ZERO);
        speichern(A, List.of(trenn, inhalt));
        speichern(B, List.of(leer));
        assertThat(seiten(A)).containsExactly("1:TRENN:URINET-TRENN;v=1;art=QUITTUNG", "2:INHALT:");
        assertThat(seiten(B)).containsExactly("1:LEER:");
        assertThat(tintenanteil(A, 2)).isEqualByComparingTo("0.12");
        assertThat(knappLeer(B, 1)).isFalse();
        var geladenA = CompletableFuture.supplyAsync(() -> kontext.mit(A,
                () -> trennungSpeicher.laden(stapel).orElseThrow()), worker).get(1, TimeUnit.MINUTES);
        var geladenB = CompletableFuture.supplyAsync(() -> kontext.mit(B,
                () -> trennungSpeicher.laden(stapel).orElseThrow()), worker).get(1, TimeUnit.MINUTES);
        assertThat(geladenA.seiten().get(1).aufloesungDpi()).isEqualByComparingTo("150.123456");
        assertThat(geladenB.seiten().getFirst().aufloesungDpi()).isNull();

        anhalten(A);
        speichern(A, List.of(leer));
        assertThat(seiten(A)).containsExactly("1:LEER:");
        assertThat(seiten(B)).containsExactly("1:LEER:");

        assertThatThrownBy(() -> speichern(A, List.of(inhalt))).isInstanceOf(IllegalArgumentException.class);
        assertThat(seiten(A)).containsExactly("1:LEER:");
        assertThat(seiten(B)).containsExactly("1:LEER:");
    }

    @Test
    void abgeschlossenerStapelWirdNichtUeberschrieben() throws SQLException {
        var leer = new AnalysierteSeite(1, AnalysierteSeite.Typ.LEER, null, BigDecimal.ZERO);
        speichern(A, List.of(leer));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update " + A.schema() + ".stapel set status = 'GETRENNT' where id = ?")) {
            update.setObject(1, stapel);
            update.executeUpdate();
        }
        assertThatThrownBy(() -> speichern(A, List.of(leer))).isInstanceOf(IllegalStateException.class);
        assertThat(seiten(A)).containsExactly("1:LEER:");
    }

    @Test
    void speichertKnappLeereSeiteMitMesswertUndKennzeichen() throws SQLException {
        var knappLeer = new AnalysierteSeite(1, AnalysierteSeite.Typ.LEER, null, new BigDecimal("0.000000062500"));
        speichern(A, List.of(knappLeer));

        assertThat(tintenanteil(A, 1)).isEqualByComparingTo("0.000000062500");
        assertThat(knappLeer(A, 1)).isTrue();
    }

    @Test
    void angehaltenerStapelMitDokumentverweisWirdNichtUeberschrieben() throws SQLException {
        var leer = new AnalysierteSeite(1, AnalysierteSeite.Typ.LEER, null, BigDecimal.ZERO);
        speichern(A, List.of(leer));
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update " + A.schema() + ".stapel set status = 'ANGEHALTEN' where id = ?");
             PreparedStatement insert = verbindung.prepareStatement("""
                     insert into %s.dokument (id, quelle, erstellt_von, status, stapel_id, stapel_von, stapel_bis)
                     values (?, 'SCAN', 'test', 'EINGANGSKORB', ?, 1, 1)
                     """.formatted(A.schema()))) {
            update.setObject(1, stapel);
            update.executeUpdate();
            insert.setObject(1, UUID.randomUUID());
            insert.setObject(2, stapel);
            insert.executeUpdate();
        }
        assertThatThrownBy(() -> speichern(A, List.of(leer))).isInstanceOf(IllegalStateException.class);
        assertThat(seiten(A)).containsExactly("1:LEER:");
    }

    @Test
    void trenntDokumenteUndSeitenAtomarNurImAktuellenMandanten() throws SQLException {
        UUID dokumentA = UUID.randomUUID();
        UUID dokumentB = UUID.randomUUID();
        for (MandantCode mandant : List.of(A, B)) {
            vorbereitenFuerTrennung(mandant, mandant.equals(A) ? dokumentA : dokumentB);
        }

        List<AnalysierteSeite> analysierteSeiten = List.of(
                new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, null, new BigDecimal("0.12")),
                new AnalysierteSeite(2, AnalysierteSeite.Typ.INHALT, null, new BigDecimal("0.08")),
                new AnalysierteSeite(3, AnalysierteSeite.Typ.LEER, null, new BigDecimal("0.000001")));
        StapelTrenner.Ergebnis ergebnis = StapelTrenner.trennen(StapelTrenner.Profil.STAPEL, 3,
                analysierteSeiten, java.util.Set.of());

        assertThatThrownBy(() -> trennen(A, ergebnis, List.of(
                new StapelTrennungSpeicher.Zuordnung(dokumentA, List.of(1)),
                new StapelTrennungSpeicher.Zuordnung(UUID.randomUUID(), List.of(2)))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(stapelStatus(A)).isEqualTo("ANALYSIERT");
        assertThat(dokumentBereich(A, dokumentA)).isEqualTo("null:null:null");
        assertThat(seitenDokument(A)).containsExactly("1:null", "2:null", "3:null");

        trennen(A, ergebnis, List.of(new StapelTrennungSpeicher.Zuordnung(dokumentA, List.of(1, 2))));

        assertThat(stapelStatus(A)).isEqualTo("GETRENNT");
        assertThat(stapelStatus(B)).isEqualTo("ANALYSIERT");
        assertThat(dokumentBereich(A, dokumentA)).isEqualTo(stapel + ":1:2");
        assertThat(dokumentBereich(B, dokumentB)).isEqualTo("null:null:null");
        assertThat(seitenDokument(A)).containsExactly("1:" + dokumentA, "2:" + dokumentA, "3:null");
        assertThat(seitenDokument(B)).containsExactly("1:null", "2:null", "3:null");
        assertThat(stapelMeldungen(A).replace(" ", ""))
                .contains("\"code\":\"SEITE_KNAPP_LEER\",\"seite\":3");
        assertThat(stapelMeldungen(B)).isEqualTo("[]");
    }

    @Test
    void anhaltenIstBeiBereitsGeaendertemStatusIdempotentUndMandantengetrennt() throws Exception {
        vorbereitenFuerTrennung(A, UUID.randomUUID());
        vorbereitenFuerTrennung(B, UUID.randomUUID());
        StapelTrennungSpeicher.Meldung meldung = new StapelTrennungSpeicher.Meldung("AUSZUG_ABGELEHNT", 2);

        CompletableFuture.runAsync(() -> kontext.mit(A, () -> {
            trennungSpeicher.anhalten(stapel, meldung);
            trennungSpeicher.anhalten(stapel, meldung);
            trennungSpeicher.anhalten(UUID.randomUUID(), meldung);
        }), worker).get(1, TimeUnit.MINUTES);

        assertThat(stapelStatus(A)).isEqualTo("ANGEHALTEN");
        assertThat(stapelMeldungen(A).replace(" ", ""))
                .isEqualTo("[{\"code\":\"AUSZUG_ABGELEHNT\",\"seite\":2}]");
        assertThat(stapelStatus(B)).isEqualTo("ANALYSIERT");
        assertThat(stapelMeldungen(B)).isEqualTo("[]");
    }

    private void vorbereitenFuerTrennung(MandantCode mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement status = verbindung.prepareStatement(
                     "update " + mandant.schema() + ".stapel set status = 'ANALYSIERT' where id = ?");
             PreparedStatement seite = verbindung.prepareStatement("""
                     insert into %s.stapel_seite
                         (stapel_id, nr, typ, tinte_anteil, tinte_anteil_genau, knapp_leer)
                     values (?, ?, ?, ?, ?, ?)
                     """.formatted(mandant.schema()));
             PreparedStatement dokumentInsert = verbindung.prepareStatement("""
                     insert into %s.dokument (id, quelle, erstellt_von, status)
                     values (?, 'SCAN', 'scan-test', 'NEU')
                     """.formatted(mandant.schema()))) {
            status.setObject(1, stapel);
            status.executeUpdate();
            List<AnalysierteSeite> seiten = List.of(
                    new AnalysierteSeite(1, AnalysierteSeite.Typ.INHALT, null, new BigDecimal("0.12")),
                    new AnalysierteSeite(2, AnalysierteSeite.Typ.INHALT, null, new BigDecimal("0.08")),
                    new AnalysierteSeite(3, AnalysierteSeite.Typ.LEER, null, new BigDecimal("0.000001")));
            for (AnalysierteSeite analysierte : seiten) {
                seite.setObject(1, stapel);
                seite.setInt(2, analysierte.nummer());
                seite.setString(3, analysierte.typ().name());
                seite.setBigDecimal(4, analysierte.tintenanteil());
                seite.setBigDecimal(5, analysierte.tintenanteil());
                seite.setBoolean(6, analysierte.knappLeer());
                seite.executeUpdate();
            }
            dokumentInsert.setObject(1, dokument);
            dokumentInsert.executeUpdate();
        }
    }

    private void trennen(MandantCode mandant, StapelTrenner.Ergebnis ergebnis,
                         List<StapelTrennungSpeicher.Zuordnung> zuordnungen) {
        try {
            CompletableFuture.runAsync(() -> kontext.mit(mandant, () -> trennungSpeicher.getrennt(stapel,
                    ergebnis, zuordnungen, List.of(new StapelTrennungSpeicher.Meldung("SEITE_KNAPP_LEER", 3)))),
                    worker).get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException fehler ? fehler : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private String stapelStatus(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select status from " + mandant.schema() + ".stapel where id = ?")) {
            abfrage.setObject(1, stapel);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1);
            }
        }
    }

    private String dokumentBereich(MandantCode mandant, UUID dokument) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select stapel_id, stapel_von, stapel_bis from " + mandant.schema() + ".dokument where id = ?")) {
            abfrage.setObject(1, dokument);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1) + ":" + ergebnis.getString(2) + ":" + ergebnis.getString(3);
            }
        }
    }

    private List<String> seitenDokument(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select nr, dokument_id from " + mandant.schema()
                             + ".stapel_seite where stapel_id = ? order by nr")) {
            abfrage.setObject(1, stapel);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                var zeilen = new java.util.ArrayList<String>();
                while (ergebnis.next()) {
                    zeilen.add(ergebnis.getInt(1) + ":" + ergebnis.getString(2));
                }
                return List.copyOf(zeilen);
            }
        }
    }

    private String stapelMeldungen(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select meldungen::text from " + mandant.schema() + ".stapel where id = ?")) {
            abfrage.setObject(1, stapel);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getString(1);
            }
        }
    }

    private void speichern(MandantCode mandant, List<AnalysierteSeite> seiten) {
        try {
            CompletableFuture.runAsync(() -> kontext.mit(mandant, () -> speicher.speichern(stapel, seiten)),
                    worker).get(1, TimeUnit.MINUTES);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException fehler ? fehler : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private void anhalten(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement update = verbindung.prepareStatement(
                     "update " + mandant.schema() + ".stapel set status = 'ANGEHALTEN' where id = ?")) {
            update.setObject(1, stapel);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private boolean vorhanden(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement("select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, mandant.wert());
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                return ergebnis.next();
            }
        }
    }

    private BigDecimal tintenanteil(MandantCode mandant, int nummer) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select tinte_anteil_genau from " + mandant.schema() + ".stapel_seite where stapel_id = ? and nr = ?")) {
            abfrage.setObject(1, stapel);
            abfrage.setInt(2, nummer);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getBigDecimal(1);
            }
        }
    }

    private boolean knappLeer(MandantCode mandant, int nummer) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select knapp_leer from " + mandant.schema() + ".stapel_seite where stapel_id = ? and nr = ?")) {
            abfrage.setObject(1, stapel);
            abfrage.setInt(2, nummer);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                assertThat(ergebnis.next()).isTrue();
                return ergebnis.getBoolean(1);
            }
        }
    }

    private List<String> seiten(MandantCode mandant) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select nr, typ, qr_inhalt from " + mandant.schema() + ".stapel_seite where stapel_id = ? order by nr")) {
            abfrage.setObject(1, stapel);
            try (ResultSet ergebnis = abfrage.executeQuery()) {
                var zeilen = new java.util.ArrayList<String>();
                while (ergebnis.next()) {
                    String qr = ergebnis.getString(3);
                    zeilen.add(ergebnis.getInt(1) + ":" + ergebnis.getString(2) + ":" + (qr == null ? "" : qr));
                }
                return List.copyOf(zeilen);
            }
        }
    }
}
