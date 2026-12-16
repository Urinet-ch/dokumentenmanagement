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
import ch.urinet.archiv.stapel.application.StapelAnalyse;
import ch.urinet.archiv.stapel.application.StapelDokumentErzeuger;
import ch.urinet.archiv.verarbeitung.AuftragTestHilfe;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragHandler;
import ch.urinet.archiv.verarbeitung.application.StapelAuftragstypen;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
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
    @Inject StapelAnalyse analyse;
    @Inject StapelDokumentErzeuger trenner;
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

    byte[] rundlaufPdf() throws Exception {
            try (PDDocument dokument = org.apache.pdfbox.Loader.loadPDF(StapelRundlaufPdf.erzeugen())) {
                PDDocumentInformation info = new PDDocumentInformation();
                info.setTitle(UUID.randomUUID().toString());
                dokument.setDocumentInformation(info);
                var ausgabe = new java.io.ByteArrayOutputStream();
                dokument.save(ausgabe);
                return ausgabe.toByteArray();
            }
        }

        void analysierenUndTrennen(MandantCode mandant, String hash) throws Exception {
            UUID id = stapelId(mandant, hash);
            ausfuehren(mandant, id, StapelAuftragstypen.ANALYSE, analyse);
            ausfuehren(mandant, id, StapelAuftragstypen.TRENNEN, trenner);
        }

        private void ausfuehren(MandantCode mandant, UUID stapel, AuftragTyp typ, AuftragHandler handler)
                throws Exception {
            long id;
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement("""
                    update public.auftrag set status = 'LAEUFT', versuche = 1, gestartet = now(), lebenszeichen = now()
                    where mandant = ? and typ = ? and nutzlast ->> 'stapelId' = ? and status = 'OFFEN'
                    returning id
                    """)) {
                s.setString(1, mandant.wert());
                s.setString(2, typ.wert());
                s.setString(3, stapel.toString());
                try (ResultSet r = s.executeQuery()) {
                    if (!r.next()) {
                        throw new IllegalStateException("Erwarteter Stapelauftrag fehlt: " + typ);
                    }
                    id = r.getLong(1);
                    if (r.next()) {
                        throw new IllegalStateException("Mehrere Stapelaufträge: " + typ);
                    }
                }
            }
            Auftrag auftrag = new Auftrag(id, mandant, typ, new Nutzlast(Map.of("stapelId", stapel)), 1);
            try (var thread = Executors.newSingleThreadExecutor()) {
                thread.submit(() -> kontext.mit(mandant, () -> {
                    try {
                        handler.ausfuehren(auftrag);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                })).get();
            }
        }

        void dokumentePruefen(MandantCode mandant, String hash, String profil, int anzahl) throws Exception {
            UUID id = stapelId(mandant, hash);
            List<Integer> seiten = new ArrayList<>();
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement(
                    "select nr from " + mandant.schema()
                            + ".stapel_seite where stapel_id = ? and dokument_id is not null order by nr")) {
                s.setObject(1, id);
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        seiten.add(r.getInt(1));
                    }
                }
            }
            org.assertj.core.api.Assertions.assertThat(seiten).isEqualTo(
                    profil.equals("STAPEL") ? List.of(1, 4, 6) : List.of(1, 2, 3, 4, 5, 6));
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement("""
                    select d.quelle, d.dateiname, d.hinweis, d.stapel_von, d.stapel_bis
                    from %s.dokument d where d.stapel_id = ? order by d.stapel_von
                    """.formatted(mandant.schema()))) {
                s.setObject(1, id);
                int gefunden = 0;
                try (ResultSet r = s.executeQuery()) {
                    while (r.next()) {
                        gefunden++;
                        org.assertj.core.api.Assertions.assertThat(r.getString(1)).isEqualTo("SCAN");
                        org.assertj.core.api.Assertions.assertThat(r.getString(2)).isNull();
                        var hinweis = new com.fasterxml.jackson.databind.ObjectMapper().readTree(r.getString(3));
                        org.assertj.core.api.Assertions.assertThat(hinweis.path("profil").asText()).isEqualTo(profil);
                        org.assertj.core.api.Assertions.assertThat(hinweis.path("stapel").asText()).isEqualTo(id.toString());
                        org.assertj.core.api.Assertions.assertThat(hinweis.path("seiten").path("von").asInt())
                                .isEqualTo(r.getInt(4));
                        org.assertj.core.api.Assertions.assertThat(hinweis.path("seiten").path("bis").asInt())
                                .isEqualTo(r.getInt(5));
                    }
                }
                org.assertj.core.api.Assertions.assertThat(gefunden).isEqualTo(anzahl);
            }
            org.assertj.core.api.Assertions.assertThat(wert("select count(*) from " + mandant.schema()
                    + ".stapel where id = ? and status = 'GETRENNT' and bilanz_ok", id)).isEqualTo(1);
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement("""
                    select empfangen, profil, sha256, seiten, inhalt, trenn, ordner, leer, dokumente,
                           status, bilanz_ok, meldungen::text
                    from %s.stapel where id = ?
                    """.formatted(mandant.schema()))) {
                s.setObject(1, id);
                try (ResultSet r = s.executeQuery()) {
                    org.assertj.core.api.Assertions.assertThat(r.next()).isTrue();
                    org.assertj.core.api.Assertions.assertThat(r.getTimestamp(1)).isNotNull();
                    org.assertj.core.api.Assertions.assertThat(r.getString(2)).isEqualTo(profil);
                    org.assertj.core.api.Assertions.assertThat(r.getString(3)).isEqualTo(hash);
                    int seitenGesamt = r.getInt(4);
                    org.assertj.core.api.Assertions.assertThat(seitenGesamt).isEqualTo(7);
                    org.assertj.core.api.Assertions.assertThat(r.getInt(5) + r.getInt(6) + r.getInt(7) + r.getInt(8))
                            .isEqualTo(seitenGesamt);
                    org.assertj.core.api.Assertions.assertThat(r.getInt(9)).isEqualTo(anzahl);
                    org.assertj.core.api.Assertions.assertThat(r.getString(10)).isEqualTo("GETRENNT");
                    org.assertj.core.api.Assertions.assertThat(r.getBoolean(11)).isTrue();
                    org.assertj.core.api.Assertions.assertThat(r.getString(12)).doesNotContain("rundlauf.pdf");
                    org.assertj.core.api.Assertions.assertThat(r.next()).isFalse();
                }
            }
            try (Connection c = datenbank.get().getConnection(); PreparedStatement s = c.prepareStatement("""
                    select details::text from %s.zugriff_protokoll
                    where aktion = 'STAPEL_EMPFANGEN' and details ->> 'sha256' = ?
                    """.formatted(mandant.schema()))) {
                s.setString(1, hash);
                try (ResultSet r = s.executeQuery()) {
                    org.assertj.core.api.Assertions.assertThat(r.next()).isTrue();
                    org.assertj.core.api.Assertions.assertThat(r.getString(1)).contains(hash)
                            .doesNotContain("rundlauf.pdf", "dateiname", "inhalt");
                    org.assertj.core.api.Assertions.assertThat(r.next()).isFalse();
                }
            }
        }

    void beobachten(Path wurzel) throws IOException {
        beobachten(wurzel, "scan-urinet=urinet,scan-vhf-gsk=vhf-gsk");
    }

    void beobachten(Path wurzel, String zuordnung) throws IOException {
        scan = new ScanDateien(wurzel,
                ScanVerzeichnisse.lesen(zuordnung),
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
            List<UUID> dokumentIds = new ArrayList<>();
            try (Connection c = datenbank.get().getConnection()) {
                try (PreparedStatement s = c.prepareStatement("select id from " + mandant.schema()
                        + ".dokument where stapel_id = ?")) {
                    s.setObject(1, id);
                    try (ResultSet r = s.executeQuery()) {
                        while (r.next()) {
                            dokumentIds.add(r.getObject(1, UUID.class));
                        }
                    }
                }
                try (PreparedStatement s = c.prepareStatement(
                        "delete from public.auftrag where nutzlast ->> 'stapelId' = ? and mandant = ?")) {
                    s.setString(1, id.toString());
                    s.setString(2, mandant.wert());
                    s.executeUpdate();
                }
                try (PreparedStatement s = c.prepareStatement(
                        "delete from " + mandant.schema() + ".stapel_seite where stapel_id = ?")) {
                    s.setObject(1, id);
                    s.executeUpdate();
                }
                for (UUID dokumentId : dokumentIds) {
                    try (PreparedStatement s = c.prepareStatement(
                            "delete from public.auftrag where mandant = ? and nutzlast ->> 'dokumentId' = ?")) {
                        s.setString(1, mandant.wert());
                        s.setString(2, dokumentId.toString());
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement(
                            "delete from " + mandant.schema() + ".dokument_datei where dokument_id = ?")) {
                        s.setObject(1, dokumentId);
                        s.executeUpdate();
                    }
                    try (PreparedStatement s = c.prepareStatement(
                            "delete from " + mandant.schema() + ".dokument where id = ? returning "
                                    + "extract(year from eingang at time zone 'Europe/Zurich')::int")) {
                        s.setObject(1, dokumentId);
                        try (ResultSet r = s.executeQuery()) {
                            if (!r.next()) {
                                throw new IllegalStateException("Testdokument fehlt");
                            }
                            ablage.loeschenEingang(mandant, r.getInt(1), dokumentId);
                        }
                    }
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
