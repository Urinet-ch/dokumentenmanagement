package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.Verarbeitungsergebnis;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.Seitentext;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.DokumentSuche;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class ScanqualitaetIntegrationTest {
    private static final MandantCode A = new MandantCode("urinet");
    private static final MandantCode B = new MandantCode("vhf-gsk");
    private final UUID stapel = UUID.randomUUID();
    private final UUID dokument = UUID.randomUUID();
    private final UUID zweitesDokument = UUID.randomUUID();

    @Inject MandantProvisionierung provisionierung;
    @Inject MandantKontext kontext;
    @Inject AgroalDataSource datenbank;
    @Inject Instance<EntityManager> entityManager;
    @Inject PanacheDokumentVerarbeitung verarbeitung;
    @Inject DokumentSuche suche;

    @BeforeEach
    void vorbereiten() throws Exception {
        for (MandantCode mandant : List.of(A, B)) {
            try (Connection db = datenbank.getConnection();
                 PreparedStatement vorhanden = db.prepareStatement("select 1 from public.mandant where code = ?")) {
                vorhanden.setString(1, mandant.wert());
                try (var result = vorhanden.executeQuery()) {
                    if (!result.next()) {
                        provisionierung.anlegen(mandant.wert(), null, null);
                    }
                }
            }
            try (Connection db = datenbank.getConnection();
                 PreparedStatement stapelInsert = db.prepareStatement("""
                         insert into %s.stapel (id, profil, eingang, sha256, groesse, s3_schluessel, status, empfangen)
                         values (?, 'STAPEL', 'SFTP', ?, 1, 'synthetisch', 'GETRENNT', now())
                         """.formatted(mandant.schema()));
                 PreparedStatement dokumentInsert = db.prepareStatement("""
                         insert into %s.dokument (id, quelle, erstellt_von, status)
                         values (?, 'SCAN', 'synthetisch', 'VERARBEITUNG')
                         """.formatted(mandant.schema()));
                 PreparedStatement seiteInsert = db.prepareStatement("""
                         insert into %s.stapel_seite
                             (stapel_id, nr, typ, dokument_id, seite_im_dokument, aufloesung_dpi)
                         values (?, ?, ?, ?, ?, ?)
                         """.formatted(mandant.schema()))) {
                stapelInsert.setObject(1, stapel);
                stapelInsert.setString(2, stapel.toString().replace("-", "") + "0".repeat(32));
                stapelInsert.executeUpdate();
                dokumentInsert.setObject(1, dokument);
                dokumentInsert.executeUpdate();
                dokumentInsert.setObject(1, zweitesDokument);
                dokumentInsert.executeUpdate();
                for (int nr = 1; nr <= 4; nr++) {
                    seiteInsert.setObject(1, stapel);
                    seiteInsert.setInt(2, nr);
                    seiteInsert.setString(3, nr == 3 ? "LEER" : nr == 2 ? "TRENN" : "INHALT");
                    seiteInsert.setObject(4, nr == 4 ? zweitesDokument : dokument);
                    seiteInsert.setInt(5, nr == 4 ? 1 : nr);
                    seiteInsert.setBigDecimal(6, BigDecimal.valueOf(nr == 1 || nr == 4 ? 150 : 300));
                    seiteInsert.executeUpdate();
                }
            }
        }
    }

    @AfterEach
    void aufraeumen() throws Exception {
        for (MandantCode mandant : List.of(A, B)) {
            try (Connection db = datenbank.getConnection()) {
                for (String tabelle : List.of("dokument_seite_vermerk", "stapel_seite", "dokument", "stapel")) {
                    String spalte = switch (tabelle) {
                        case "dokument_seite_vermerk" -> "dokument_id";
                        case "stapel_seite" -> "stapel_id";
                        default -> "id";
                    };
                    try (PreparedStatement loeschen = db.prepareStatement(
                            "delete from " + mandant.schema() + "." + tabelle + " where " + spalte + " in (?, ?)")) {
                        boolean stapelDaten = tabelle.equals("stapel_seite") || tabelle.equals("stapel");
                        loeschen.setObject(1, stapelDaten ? stapel : dokument);
                        loeschen.setObject(2, stapelDaten ? stapel : zweitesDokument);
                        loeschen.executeUpdate();
                    }
                }
            }
        }
    }

    @Test
    void speichertVermerkeAtomarUndGetrenntNachMandant() throws Exception {
        var aktiv = new PanacheSeitenvermerke(entityManager, true, "290", "20");
        var inaktiv = new PanacheSeitenvermerke(entityManager, false, "ungueltig", "ungueltig");
        var ergebnis = new Verarbeitungsergebnis(null, null, null, true, "PDF/A fehlt", 3,
                "kurz\f1234567890123456789\f\f");

        assertThatThrownBy(() -> ausfuehren(A, () -> QuarkusTransaction.requiringNew().run(() -> {
            new PanacheDokumentVerarbeitung(aktiv).ergebnisSpeichern(dokument, ergebnis, DokumentStatus.EINGANGSKORB);
            throw new IllegalStateException("Rollback");
        }))).hasRootCauseInstanceOf(IllegalStateException.class);
        assertThat(vermerke(A, aktiv)).isEmpty();

        ausfuehren(A, () -> QuarkusTransaction.requiringNew().run(() ->
                assertThat(new PanacheDokumentVerarbeitung(aktiv)
                        .ergebnisSpeichern(dokument, ergebnis, DokumentStatus.EINGANGSKORB)).isPresent()));
        ausfuehren(B, () -> QuarkusTransaction.requiringNew().run(() ->
                assertThat(new PanacheDokumentVerarbeitung(inaktiv)
                        .ergebnisSpeichern(dokument, ergebnis, DokumentStatus.EINGANGSKORB)).isPresent()));
        assertThat(vermerke(A, aktiv)).extracting(v -> v.seite() + ":" + v.grund())
                .containsExactly("1:AUFLOESUNG", "1:WENIG_ZEICHEN", "2:WENIG_ZEICHEN");
        assertThat(vermerke(B, inaktiv)).isEmpty();
        ausfuehren(A, () -> QuarkusTransaction.requiringNew().run(() ->
                new PanacheDokumentVerarbeitung(aktiv)
                        .ergebnisSpeichern(zweitesDokument, ergebnis, DokumentStatus.EINGANGSKORB)));
        var gebuendelt = batchVermerke(A, aktiv);
        assertThat(gebuendelt).containsOnlyKeys(dokument, zweitesDokument);
        assertThat(gebuendelt.get(zweitesDokument)).extracting(v -> v.seite() + ":" + v.grund())
                .containsExactly("1:AUFLOESUNG", "1:WENIG_ZEICHEN");
    }

    @Test
    void normalisiertVolltextBeimSpeichernUndFindetIhnInBeidenSuchen() throws Exception {
        String volltext = "Tu\u0308r im Beru\u0000\u0308cht\f";
        Verarbeitungsergebnis ergebnis = new Verarbeitungsergebnis("0".repeat(64), "synthetisch", "version",
                false, null, 1, volltext);

        try {
            ausfuehren(A, () -> {
                QuarkusTransaction.requiringNew().run(() -> {
                    assertThat(verarbeitung.ergebnisSpeichern(dokument, ergebnis, DokumentStatus.ARCHIVIERT))
                            .isPresent();
                    entityManager.get().createNativeQuery("""
                            update m_urinet.dokument
                            set bestaetigt = clock_timestamp(), bestaetigt_von = 'probe',
                                archiviert = clock_timestamp(), vertraulichkeit = 'NORMAL',
                                zusatz = '{"zugriff":"oeffentlich","veroeffentlicht":true}'::jsonb
                            where id = :id
                            """).setParameter("id", dokument).executeUpdate();
                    String gespeichert = (String) entityManager.get().createNativeQuery(
                            "select volltext from m_urinet.dokument where id = :id")
                            .setParameter("id", dokument).getSingleResult();
                    assertThat(gespeichert).isEqualTo("Tür im Berücht\f");
                    assertThat(Seitentext.von(gespeichert, 1).orElseThrow().seiten())
                            .containsExactly("Tür im Berücht");
                });

                Suchanfrage anfrage = new Suchanfrage("Tür", null, null, null, null, null, null, null, List.of(),
                        null, null, null, Sortierung.RELEVANZ, 0, 10);
                assertThat(QuarkusTransaction.requiringNew().call(() ->
                        suche.suchen(new Benutzer("probe", Rolle.INHABER), anfrage).treffer()))
                        .extracting(Suchtreffer::id).contains(dokument);
                assertThat(QuarkusTransaction.requiringNew().call(() -> suche.suchen(
                        Sichtregel.fuerWebseite(new Sichtregel.Webseite(List.of("oeffentlich"), null, null)),
                        anfrage, false)
                        .treffer()))
                        .extracting(Suchtreffer::id).contains(dokument);
            });
        } finally {
            // Archivierte Zeilen sind geschützt; nur für das Aufräumen setzt der Test den Schutz in dieser Transaktion aus
            QuarkusTransaction.requiringNew().run(() -> {
                try (Connection db = datenbank.getConnection();
                     Statement befehl = db.createStatement();
                     PreparedStatement zuruecksetzen = db.prepareStatement(
                             "update m_urinet.dokument set status = 'VERARBEITUNG', archiviert = null where id = ?")) {
                    befehl.execute("set local session_replication_role = replica");
                    zuruecksetzen.setObject(1, dokument);
                    zuruecksetzen.executeUpdate();
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    private List<ch.urinet.archiv.dokument.domain.Scanqualitaet.Vermerk> vermerke(
            MandantCode mandant, PanacheSeitenvermerke speicher) throws Exception {
        return CompletableFuture.supplyAsync(() -> kontext.mit(mandant, () ->
                QuarkusTransaction.requiringNew().call(() -> speicher.laden(List.of(dokument))
                        .getOrDefault(dokument, List.of()))))
                .get(1, TimeUnit.MINUTES);
    }

    private Map<UUID, List<ch.urinet.archiv.dokument.domain.Scanqualitaet.Vermerk>> batchVermerke(
            MandantCode mandant, PanacheSeitenvermerke speicher) throws Exception {
        return CompletableFuture.supplyAsync(() -> kontext.mit(mandant, () ->
                QuarkusTransaction.requiringNew().call(() -> speicher.laden(List.of(dokument, zweitesDokument)))))
                .get(1, TimeUnit.MINUTES);
    }

    private void ausfuehren(MandantCode mandant, Runnable arbeit) throws Exception {
        CompletableFuture.runAsync(() -> kontext.mit(mandant, arbeit)).get(1, TimeUnit.MINUTES);
    }
}
