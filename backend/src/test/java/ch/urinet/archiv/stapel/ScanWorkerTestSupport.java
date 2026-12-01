package ch.urinet.archiv.stapel;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.ScanDateien;
import ch.urinet.archiv.stapel.application.ScanPdfPort;
import ch.urinet.archiv.stapel.application.ScanProfil;
import ch.urinet.archiv.stapel.application.ScanStabilitaet;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@ApplicationScoped
public class ScanWorkerTestSupport {
    private final Map<UUID, MandantCode> empfangene = new ConcurrentHashMap<>();
    private ScanDateien scan;
    private Instant beobachtet;

    @Inject StapelEmpfang empfang;
    @Inject MandantKontext kontext;
    @Inject AuftragTestHilfe auftraege;
    @Inject MandantBucket buckets;
    @Inject AblagePort ablage;
    @Inject ScanPdfPort pdf;
    @Inject Instance<AgroalDataSource> datenbank;
    @ConfigProperty(name = "archiv.ablage.bucket-praefix") String bucketPraefix;

    void vorbereiten() throws Exception {
        auftraege.vorbereiten();
        for (String code : List.of("urinet", "vhf-gsk")) {
            buckets.einrichten(new MandantCode(code).bucket(bucketPraefix));
        }
    }

    byte[] pdf() throws IOException {
        Path output = Files.createTempFile("scan-test-", ".pdf");
        try (PDDocument dokument = new PDDocument()) {
            dokument.addPage(new PDPage());
            PDDocumentInformation info = new PDDocumentInformation();
            info.setTitle(UUID.randomUUID().toString());
            dokument.setDocumentInformation(info);
            dokument.save(output.toFile());
            return Files.readAllBytes(output);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    void beobachten(Path wurzel) throws IOException {
        scan = new ScanDateien(wurzel,
                ScanVerzeichnisse.lesen("scan-urinet=urinet,scan-vhf-gsk=vhf-gsk"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile("(?i).*[.](tmp|part)$")));
        beobachtet = Instant.now();
        scan.abrufen(beobachtet, this::annehmen);
    }

    void nachRuhezeit() throws IOException {
        scan.abrufen(beobachtet.plusSeconds(30), this::annehmen);
    }

    void nachWeitererRuhezeit() throws IOException {
        scan.abrufen(beobachtet.plusSeconds(60), this::annehmen);
    }

    String sha256(Path datei) throws IOException {
        return pdf.pruefsumme(datei).sha256();
    }

    UUID stapelId(MandantCode mandant, String hash) {
        return UUID.nameUUIDFromBytes(("scan:" + mandant.wert() + ":" + hash)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    long dublettenProtokoll(MandantCode mandant, String hash) throws Exception {
        return protokollAnzahl(mandant, "STAPEL_DUBLETTE", hash);
    }

    private void annehmen(MandantCode mandant, ScanProfil profil, Path datei, BasicFileAttributes attribute)
            throws IOException {
        var geprueft = pdf.pruefsumme(datei);
        UUID id = UUID.nameUUIDFromBytes(("scan:" + mandant.wert() + ":" + geprueft.sha256())
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        empfangene.put(id, mandant);
        try (var thread = Executors.newSingleThreadExecutor()) {
            thread.submit(() -> kontext.mit(mandant, () -> {
                try {
                    empfang.annehmen(mandant, profil, datei, attribute);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            })).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Scan-Test unterbrochen", e);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable ursache = e.getCause();
            if (ursache instanceof UncheckedIOException ioe) {
                throw ioe.getCause();
            }
            throw new IOException("Scan-Test fehlgeschlagen", ursache);
        }
    }

    long stapelAnzahl(MandantCode mandant, String hash) throws Exception {
        return wert("select count(*) from " + mandant.schema() + ".stapel where sha256 = ?", hash);
    }

    String profil(MandantCode mandant, String hash) throws Exception {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(
                "select profil from " + mandant.schema() + ".stapel where sha256 = ?")) {
            s.setString(1, hash);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? r.getString(1) : null;
            }
        }
    }

    long analyseAuftraege(MandantCode mandant, String hash) throws Exception {
        return wert("select count(*) from public.auftrag where typ = 'STAPEL_ANALYSE' "
                + "and mandant = ? and nutzlast ->> 'stapelId' in (select id::text from "
                + mandant.schema() + ".stapel where sha256 = ?)", mandant.wert(), hash);
    }

    long dokumenteAusStapel(MandantCode mandant, String hash) throws Exception {
        return wert("select count(*) from " + mandant.schema() + ".dokument where stapel_id = ?",
                stapelId(mandant, hash));
    }

    long protokollAnzahl(MandantCode mandant, String aktion, String hash) throws Exception {
        return wert("select count(*) from " + mandant.schema()
                + ".zugriff_protokoll where aktion = ? and details ->> 'sha256' = ?", aktion, hash);
    }

    boolean alarmVorhanden(MandantCode mandant, UUID id, String grund) throws Exception {
        return wert("select count(*) from " + mandant.schema() + ".alarm where schluessel = ?",
                "scan:" + id + ":SCAN_" + grund) > 0;
    }

    void aufraeumen(Path wurzel) throws Exception {
        for (var eintrag : empfangene.entrySet()) {
            UUID id = eintrag.getKey();
            MandantCode mandant = eintrag.getValue();
            try (Connection c = datenbank.get().getConnection()) {
                try (PreparedStatement s = c.prepareStatement(
                        "delete from public.auftrag where typ = 'STAPEL_ANALYSE' and nutzlast ->> 'stapelId' = ?")) {
                    s.setString(1, id.toString());
                    s.executeUpdate();
                }
                try (PreparedStatement s = c.prepareStatement(
                        "delete from " + mandant.schema() + ".stapel_seite where stapel_id = ?")) {
                    s.setObject(1, id);
                    s.executeUpdate();
                }
                try (PreparedStatement s = c.prepareStatement(
                        "delete from " + mandant.schema() + ".stapel where id = ?")) {
                    s.setObject(1, id);
                    s.executeUpdate();
                }
                try (PreparedStatement s = c.prepareStatement(
                        "delete from " + mandant.schema() + ".alarm where schluessel like ?")) {
                    s.setString(1, "scan:" + id + ":%");
                    s.executeUpdate();
                }
            }
            ablage.loeschenStapelEingang(mandant, id);
        }
        empfangene.clear();
        if (wurzel != null && Files.exists(wurzel)) {
            try (var pfade = Files.walk(wurzel)) {
                for (Path path : pfade.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    if (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".pdf")) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }

    private long wert(String sql, Object... parameter) throws Exception {
        try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < parameter.length; i++) {
                s.setObject(i + 1, parameter[i]);
            }
            try (ResultSet r = s.executeQuery()) {
                r.next();
                return r.getLong(1);
            }
        }
    }
}
