package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.services.s3.S3Client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reale Dokumenterfassung, PostgreSQL-Transaktion und MinIO-Ablage (Req 3.8, 3.9). */
@QuarkusTest
class StapelTrennungRollbackTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");

    @Inject StapelTrennungSpeichern speichern;
    @Inject MandantKontext kontext;
    @Inject MandantBucket buckets;
    @Inject S3Client s3;
    @Inject AgroalDataSource datenbank;
    @Inject AuftragTestHilfe auftraege;
    @ConfigProperty(name = "archiv.ablage.bucket-praefix") String bucketPraefix;
    @TempDir Path temp;
    private UUID stapelId;

    @BeforeEach
    void vorbereiten() throws Exception {
        auftraege.vorbereiten();
        buckets.einrichten(MANDANT.bucket(bucketPraefix));
    }

    @AfterEach
    void auftraegeAufraeumen() throws Exception {
        if (stapelId == null) {
            return;
        }
        try (Connection c = datenbank.getConnection();
             PreparedStatement ps = c.prepareStatement("""
                     delete from public.auftrag
                     where mandant = ? and (
                         (typ in ('STAPEL_TRENNEN', 'STAPEL_ABSCHLUSS') and nutzlast->>'stapelId' = ?)
                         or (typ = 'VERARBEITEN' and nutzlast->>'dokumentId' in (
                             select dokument_id::text from m_urinet.stapel_seite where stapel_id = ?
                         ))
                     )
                     """)) {
            ps.setString(1, MANDANT.wert());
            ps.setString(2, stapelId.toString());
            ps.setObject(3, stapelId);
            ps.executeUpdate();
        }
    }

    @Test
    void zweiteErfassungAlsDubletteRolltDokumenteUndMinioDateienZurueck() throws Exception {
        byte[] pdf = OcrTestdateien.textPdf("Synthetischer Stapelbeleg");
        StapelTrenner.Dokument erster = new StapelTrenner.Dokument(List.of(1), "QUITTUNG", null, false);
        StapelTrenner.Dokument zweiter = new StapelTrenner.Dokument(List.of(2), "QUITTUNG", null, false);
        StapelTeststand stand = stapelUndAuftrag(2);
        long docsVorher = scanDokumente();
        int dateienVorher = eingangDateien();

        assertThatThrownBy(() -> imMandantenKontext(() -> {
            try {
                speichern.erfassenUndTrennen(stand.auftrag(), stand.stapelId(),
                        new StapelTrenner.Ergebnis(List.of(erster, zweiter),
                                new StapelTrenner.Bilanz(2, 2, 0, 0, 0), List.of()),
                        List.of(auszug(erster, pdf, 0), auszug(zweiter, pdf, 1)), List.of());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        })).hasRootCauseInstanceOf(StapelTrennungSpeichern.StapelAuszugAbgelehnt.class);

        assertThat(scanDokumente()).isEqualTo(docsVorher);
        assertThat(eingangDateien()).isEqualTo(dateienVorher);
        assertThat(stapelStatus(stand.stapelId())).isEqualTo("ANALYSIERT");
        assertThat(anzahl("select count(*) from public.auftrag where typ = 'STAPEL_ABSCHLUSS' "
                + "and nutzlast->>'stapelId' = '" + stand.stapelId() + "'")).isZero();
    }

    @Test
    void erfolgreicheErfassungSpeichertArtUndReihtAbschlussEin() throws Exception {
        StapelTrenner.Dokument abschnitt = new StapelTrenner.Dokument(List.of(1), "QUITTUNG", null, false);
        StapelTeststand stand = stapelUndAuftrag(1);
        byte[] pdf = OcrTestdateien.textPdf("Anderer synthetischer Stapelbeleg");

        imMandantenKontext(() -> {
            try {
                speichern.erfassenUndTrennen(stand.auftrag(), stand.stapelId(),
                        new StapelTrenner.Ergebnis(List.of(abschnitt),
                                new StapelTrenner.Bilanz(1, 1, 0, 0, 0), List.of()),
                        List.of(auszug(abschnitt, pdf, 0)), List.of());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        assertThat(stapelStatus(stand.stapelId())).isEqualTo("GETRENNT");
        assertThat(anzahl("select count(*) from public.auftrag where typ = 'STAPEL_ABSCHLUSS' "
                + "and nutzlast->>'stapelId' = '" + stand.stapelId() + "'")).isEqualTo(1);
        assertThat(artDesDokuments(stand.stapelId())).isEqualTo("QUITTUNG");
    }

    private void imMandantenKontext(Runnable arbeit) {
        CompletableFuture.runAsync(() -> kontext.mit(MANDANT, arbeit)).join();
    }

    private StapelTrennungSpeichern.Auszug auszug(StapelTrenner.Dokument dokument, byte[] pdf, int index)
            throws Exception {
        Path pfad = temp.resolve("auszug-" + UUID.randomUUID() + "-" + index + ".pdf");
        Files.write(pfad, pdf);
        return new StapelTrennungSpeichern.Auszug(dokument, pfad);
    }

    private StapelTeststand stapelUndAuftrag(int seiten) throws Exception {
        stapelId = UUID.randomUUID();
        String nutzlast = "{\"stapelId\":\"" + stapelId + "\"}";
        long auftragId;
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement(
                "insert into public.auftrag (mandant, typ, nutzlast) values (?, ?, cast(? as jsonb)) returning id")) {
            ps.setString(1, MANDANT.wert());
            ps.setString(2, StapelAuftragstypen.TRENNEN.wert());
            ps.setString(3, nutzlast);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                auftragId = rs.getLong(1);
            }
        }
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement(
                "update public.auftrag set status = 'LAEUFT', versuche = 1, gestartet = now(), lebenszeichen = now() "
                        + "where id = ?")) {
            ps.setLong(1, auftragId);
            ps.executeUpdate();
        }
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement("""
                insert into m_urinet.stapel
                    (id, profil, eingang, sha256, groesse, s3_schluessel, status, empfangen)
                values (?, 'STAPEL', 'SFTP', ?, 1, ?, 'ANALYSIERT', now())
                """)) {
            ps.setObject(1, stapelId);
            ps.setString(2, UUID.randomUUID().toString().replace("-", "").repeat(2));
            ps.setString(3, "eingang/test/" + stapelId + ".pdf");
            ps.executeUpdate();
        }
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement("""
                insert into m_urinet.stapel_seite
                    (stapel_id, nr, typ, tinte_anteil, tinte_anteil_genau, knapp_leer)
                values (?, ?, 'INHALT', 0.1, 0.1, false)
                """)) {
            for (int nr = 1; nr <= seiten; nr++) {
                ps.setObject(1, stapelId);
                ps.setInt(2, nr);
                ps.executeUpdate();
            }
        }
        return new StapelTeststand(stapelId, new Auftrag(auftragId, MANDANT,
                new AuftragTyp(StapelAuftragstypen.TRENNEN.wert()),
                new Nutzlast(Map.of(StapelDokumentErzeuger.NUTZLAST_STAPEL, stapelId)), 1));
    }

    private long scanDokumente() throws Exception {
        return anzahl("select count(*) from m_urinet.dokument where quelle = 'SCAN' and stapel_id is null "
                + "and erstellt_von = 'scan-urinet'");
    }

    private String stapelStatus(UUID id) throws Exception {
        try (Connection c = datenbank.getConnection(); PreparedStatement ps =
                     c.prepareStatement("select status from m_urinet.stapel where id = ?")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    private String artDesDokuments(UUID stapelId) throws Exception {
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement(
                "select d.art from m_urinet.dokument d join m_urinet.stapel_seite s on s.dokument_id = d.id "
                        + "where s.stapel_id = ?")) {
            ps.setObject(1, stapelId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getString(1);
            }
        }
    }

    private int eingangDateien() {
        return s3.listObjectsV2(b -> b.bucket(MANDANT.bucket(bucketPraefix)).prefix("eingang/"))
                .contents().size();
    }

    private long anzahl(String sql) throws Exception {
        try (Connection c = datenbank.getConnection(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private record StapelTeststand(UUID stapelId, Auftrag auftrag) {
    }
}
