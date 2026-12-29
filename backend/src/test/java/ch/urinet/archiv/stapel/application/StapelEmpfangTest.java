package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.StapelSchluessel;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.adapter.out.pdf.ScanPdfPruefung;
import ch.urinet.archiv.verarbeitung.application.DokumentArchivierungSperre;
import ch.urinet.archiv.verarbeitung.application.SpeicherAlarm;
import ch.urinet.archiv.verarbeitung.application.SpeicherMessung;
import ch.urinet.archiv.verarbeitung.application.SpeicherUeberwachung.Stufe;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StapelEmpfangTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    @TempDir
    Path wurzel;
    private final ScanPdfPruefung pruefung = new ScanPdfPruefung();
    private final Speicher speichern = new Speicher();
    private final List<String> schritte = new ArrayList<>();
    private boolean ablageFehler;
    private Runnable beimSperren;

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void protokolliertVorAblageUndLoeschtErstNachFesthalten() throws Exception {
        Path datei = pdf();
        BasicFileAttributes beobachtet = attribute(datei);
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.GLAS, datei, beobachtet);
        assertThat(schritte).containsExactly("empfangen", "vorhanden", "ablage", "anlegen");
        assertThat(Files.exists(datei)).isFalse();
        assertThat(speichern.profil).isEqualTo(ScanProfil.GLAS);
        assertThat(speichern.seiten).isEqualTo(1);
        assertThat(speichern.dateiname).isEqualTo("synthetisch.pdf");
    }

    @Test
    void nichtEntfernbaresBeanspruchungsverzeichnisBrichtErfolgreichenEmpfangNichtAb() throws Exception {
        Path datei = pdf();
        speichern.beimAnlegen = () -> {
            try {
                Files.writeString(beanspruchteDatei().getParent().resolve("rest"), "synthetisch");
            } catch (Exception e) {
                throw new java.io.UncheckedIOException(new java.io.IOException(e));
            }
        };

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));

            assertThat(Files.exists(datei)).isFalse();
            assertThat(speichern.dateiname).isEqualTo("synthetisch.pdf");
            assertThat(log.eintraege()).anySatisfy(eintrag ->
                    assertThat(log.nachricht(eintrag))
                            .contains("Scan-Beanspruchungsverzeichnis konnte nicht entfernt werden"));
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void dateinameWirdOhnePfadteileAuf255CodepointsBegrenzt() {
        String dateiname = "a".repeat(300) + ".pdf";

        assertThat(StapelEmpfang.dateiname(Path.of("privat", dateiname)))
                .isEqualTo(dateiname.substring(0, 255))
                .hasSize(255);
    }

    @Test
    void dubletteWirdProtokolliertUndNichtNochmalsAbgelegt() throws Exception {
        Path datei = pdf();
        speichern.vorhanden = true;
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));
        assertThat(schritte).containsExactly("empfangen", "vorhanden", "dublette");
        assertThat(Files.exists(datei)).isFalse();
        try (var beanspruchte = Files.list(wurzel.resolve(".worker/urinet/stapel"))) {
            assertThat(beanspruchte).isEmpty();
        }
    }

    @Test
    void ungueltigesPdfWirdMitAlarmInFehlerverzeichnisVerschoben() throws Exception {
        Path datei = eingang("kaputt.pdf");
        Files.writeString(datei, "%PDF-kaputt");
        Files.setLastModifiedTime(datei, FileTime.from(Instant.now().minus(Duration.ofDays(31))));
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.EINZELN, datei, attribute(datei));
        assertThat(schritte).containsExactly("empfangen", "vorhanden", "fehler");
        assertThat(speichern.grund).isEqualTo("PDF");
        assertThat(Files.exists(datei)).isFalse();
        try (var dateien = Files.list(datei.getParent().getParent().resolve("fehler"))) {
            assertThat(dateien.map(p -> p.getFileName().toString()).toList())
                    .hasSize(2).noneMatch(n -> n.contains("kaputt"));
        }
        assertThat(StapelEmpfang.fehlerAufraeumen(wurzel, Set.of("scan-urinet"), Duration.ofDays(30),
                Instant.now())).isZero();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void nichtPdfMitPdfEndungWirdOhneDateinameOderInhaltGemeldet() throws Exception {
        Path datei = eingang("synthetischer-name.pdf");
        Files.writeString(datei, "synthetischer Fremdinhalt ohne PDF-Signatur");

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.EINZELN, datei, attribute(datei));

            assertThat(speichern.grund).isEqualTo("PDF");
            assertThat(Files.exists(datei)).isFalse();
            assertThat(log.eintraege()).allSatisfy(eintrag ->
                    assertThat(log.nachricht(eintrag))
                            .doesNotContain("synthetischer-name.pdf", "synthetischer Fremdinhalt"));
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void nachAblagefehlerWirdBeanspruchteDateiWiederAufgenommen() throws Exception {
        Path datei = pdf();
        ablageFehler = true;
        BasicFileAttributes beobachtet = attribute(datei);
        assertThatThrownBy(() -> empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, beobachtet))
                .isInstanceOf(IllegalStateException.class);
        Path beansprucht = beanspruchteDatei();
        assertThat(Files.exists(datei)).isFalse();
        assertThat(Files.exists(beansprucht)).isTrue();
        ablageFehler = false;
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, beansprucht, attribute(beansprucht));
        assertThat(schritte).containsExactly("empfangen", "vorhanden", "ablage", "empfangen", "vorhanden",
                "ablage", "anlegen");
        assertThat(Files.exists(beansprucht)).isFalse();
        assertThat(speichern.seiten).isEqualTo(1);
        assertThat(speichern.dateiname).isEqualTo("synthetisch.pdf");
    }

    @Test
    void beiBelegtemUrsprungsnamenWirdDerBeanspruchteScanEindeutigZurueckgelegt() throws Exception {
        Path datei = pdf();
        speichern.beimAblage = () -> {
            try {
                Files.writeString(datei, "neuer Scan");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        ablageFehler = true;
        assertThatThrownBy(() -> empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(Files.readString(datei)).isEqualTo("neuer Scan");
        try (var dateien = Files.list(datei.getParent())) {
            Path original = dateien.filter(p -> p.getFileName().toString().contains("-wiederhergestellt-"))
                    .findFirst().orElseThrow();
            assertThat(new String(Files.readAllBytes(original), java.nio.charset.StandardCharsets.ISO_8859_1))
                    .startsWith("%PDF-");
        }
        assertThat(speichern.grund).isEqualTo("SCAN");
    }

    @Test
    void dateisystemfehlerWirdNichtAlsUngueltigesPdfBehandelt() throws Exception {
        Path datei = pdf();
        ScanPdfPort mitLesefehler = new ScanPdfPort() {
            @Override
            public Pruefsumme pruefsumme(Path datei) throws java.io.IOException {
                return pruefung.pruefsumme(datei);
            }

            @Override
            public int seiten(Path datei, long groesse, long maxGroesse, Path arbeit) throws java.io.IOException {
                throw new java.io.IOException("synthetischer Lesefehler");
            }
        };
        assertThatThrownBy(() -> empfang(mitLesefehler, 1024 * 1024)
                .annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei)))
                .isInstanceOf(java.io.IOException.class)
                .hasMessage("synthetischer Lesefehler");
        assertThat(Files.exists(datei)).isFalse();
        assertThat(beanspruchteDatei()).exists();
        assertThat(speichern.grund).isNull();
        assertThat(schritte).containsExactly("empfangen", "vorhanden");
    }

    @Test
    void dateiDieBeimBeanspruchenErsetztWirdWirdZurueckgelegt() throws Exception {
        Path datei = pdf();
        speichern.beimEmpfang = () -> {
            try {
                Files.writeString(datei, "ersetzte synthetische Datei");
            } catch (Exception e) {
                throw new java.io.UncheckedIOException(new java.io.IOException(e));
            }
        };
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));
        assertThat(Files.readString(datei)).isEqualTo("ersetzte synthetische Datei");
        assertThat(schritte).containsExactly("empfangen", "vorhanden", "ablage", "anlegen");
    }

    @Test
    void zuGrossePdfWirdInsFehlerverzeichnisVerschoben() throws Exception {
        Path datei = pdf();
        empfang(10).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));
        assertThat(speichern.grund).isEqualTo("GROESSE");
        assertThat(Files.exists(datei)).isFalse();
    }

    @Test
    void pdfGenauAnDerGroessengrenzeWirdUebernommen() throws Exception {
        Path datei = pdf();
        long groesse = Files.size(datei);

        empfang(groesse).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));

        assertThat(speichern.grund).isNull();
        assertThat(speichern.dateiname).isEqualTo("synthetisch.pdf");
        assertThat(Files.exists(datei)).isFalse();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void leereDateiWirdInsFehlerverzeichnisVerschoben() throws Exception {
        Path datei = eingang("leer.pdf");
        Files.createFile(datei);

        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));

        assertThat(speichern.grund).isEqualTo("GROESSE");
        assertThat(Files.exists(datei)).isFalse();
        try (var dateien = Files.list(datei.getParent().getParent().resolve("fehler"))) {
            var gespeicherteDateien = dateien.toList();
            assertThat(gespeicherteDateien).hasSize(2)
                    .noneMatch(pfad -> pfad.getFileName().toString().contains("leer.pdf"));
            Path begruendung = gespeicherteDateien.stream()
                    .filter(pfad -> pfad.getFileName().toString().endsWith(".grund.txt"))
                    .findFirst().orElseThrow();
            assertThat(Files.readString(begruendung))
                    .contains("GROESSE")
                    .doesNotContain("leer.pdf");
        }
    }

    @Test
    void nachAenderungSeitBeobachtungKeineUebernahme() throws Exception {
        Path datei = pdf();
        BasicFileAttributes alt = attribute(datei);
        Files.writeString(datei, "neuer Inhalt");
        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, alt);
        assertThat(schritte).isEmpty();
        assertThat(Files.exists(datei)).isTrue();
    }

    @Test
    void beiUnterschrittenerPlatzgrenzeBleibtDerScanUnveraendert() throws Exception {
        Path datei = pdf();
        ScanPlatzWaechter platz = new ScanPlatzWaechter(2 * 1024 * 1024, 1024 * 1024, 1024 * 1024,
                new SpeicherAlarm() {
            @Override
            public boolean speicherKnapp(Stufe stufe, SpeicherMessung messung) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean scanEingangPlatzKnapp(Stufe stufe, long freieBytes) {
                return true;
            }
        }, ignoriert -> 10);

        assertThatThrownBy(() -> empfang(pruefung, 1024 * 1024, platz)
                .annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei)))
                .isInstanceOf(java.io.IOException.class).hasMessageContaining("Mindestgrenze");

        assertThat(datei).exists();
        assertThat(schritte).isEmpty();
    }

    @Test
    void fehlerdateienWerdenErstNachAblaufDerAufbewahrungEntfernt() throws Exception {
        Path fehler = Files.createDirectories(wurzel.resolve("scan-urinet/fehler"));
        UUID stapelId = UUID.randomUUID();
        String kennung = stapelId + "-" + UUID.randomUUID();
        Path abgelaufen = Files.writeString(fehler.resolve(kennung + ".pdf"), "synthetisch");
        Path abgelaufenerGrund = Files.writeString(fehler.resolve(kennung + ".grund.txt"), "synthetischer Grund");
        String aktuelleKennung = UUID.randomUUID() + "-" + UUID.randomUUID();
        Path aktuell = Files.writeString(fehler.resolve(aktuelleKennung + ".pdf"), "synthetisch");
        Path aktuellerGrund = Files.writeString(fehler.resolve(aktuelleKennung + ".grund.txt"), "synthetischer Grund");
        Path verknuepfung = fehler.resolve("link.pdf");
        Files.createSymbolicLink(verknuepfung, abgelaufen.getFileName());
        Files.setLastModifiedTime(abgelaufen, FileTime.from(Instant.now().minus(Duration.ofDays(31))));
        Files.setLastModifiedTime(abgelaufenerGrund, FileTime.from(Instant.now().minus(Duration.ofDays(31))));

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            int entfernt = StapelEmpfang.fehlerAufraeumen(wurzel, Set.of("scan-urinet"), Duration.ofDays(30),
                    Instant.now());

            assertThat(entfernt).isEqualTo(2);
            assertThat(abgelaufen).doesNotExist();
            assertThat(abgelaufenerGrund).doesNotExist();
            assertThat(aktuell).exists();
            assertThat(aktuellerGrund).exists();
            assertThat(Files.isSymbolicLink(verknuepfung)).isTrue();
            assertThat(log.eintraege()).anySatisfy(eintrag ->
                    assertThat(log.nachricht(eintrag)).contains(kennung + ".pdf", stapelId.toString()));
            assertThat(log.eintraege()).anySatisfy(eintrag ->
                    assertThat(log.nachricht(eintrag)).contains(kennung + ".grund.txt", stapelId.toString()));
            assertThat(log.eintraege()).allSatisfy(eintrag ->
                    assertThat(log.nachricht(eintrag)).doesNotContain("synthetischer Grund", "synthetisch"));
        }
    }

    @Test
    void pdfUndGrundBleibenGemeinsamWennPdfNichtEntferntWerdenKann() throws Exception {
        Path fehler = Files.createDirectories(wurzel.resolve("scan-urinet/fehler"));
        UUID stapelId = UUID.randomUUID();
        String kennung = stapelId + "-" + UUID.randomUUID();
        Path pdf = Files.writeString(fehler.resolve(kennung + ".pdf"), "synthetisch");
        Path grund = Files.writeString(fehler.resolve(kennung + ".grund.txt"), "synthetischer Grund");
        FileTime alt = FileTime.from(Instant.now().minus(Duration.ofDays(31)));
        Files.setLastModifiedTime(pdf, alt);
        Files.setLastModifiedTime(grund, alt);

        try {
            Files.setPosixFilePermissions(fehler, Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_EXECUTE));

            assertThat(StapelEmpfang.fehlerAufraeumen(wurzel, Set.of("scan-urinet"), Duration.ofDays(30),
                    Instant.now())).isZero();
            assertThat(pdf).exists();
            assertThat(grund).exists();
        } finally {
            Files.setPosixFilePermissions(fehler, Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
    }

    @Test
    void beanspruchterScanVerwendetDasKonfigurierteVerzeichnis() throws Exception {
        Path datei = privateDatei();
        Files.writeString(datei, "%PDF-kaputt");

        empfang(pruefung, 1024 * 1024, platz(1024 * 1024), Map.of("scan-eingang", MANDANT))
                .annehmen(MANDANT, ScanProfil.STAPEL, datei, attribute(datei));

        Path fehler = wurzel.resolve("scan-eingang/fehler");
        assertThat(fehler).isDirectory();
        try (var dateien = Files.list(fehler)) {
            assertThat(dateien).hasSize(2);
        }
    }

    @Test
    void wiederaufnahmeIgnoriertBereitsVonAnderemWorkerVerarbeiteteDatei() throws Exception {
        Path datei = privateDatei();
        BasicFileAttributes beobachtet = attribute(datei);
        speichern.vorhanden = true;
        beimSperren = () -> {
            try {
                Files.delete(datei);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };

        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, beobachtet);

        assertThat(schritte).isEmpty();
        assertThat(datei).doesNotExist();
    }

    @Test
    void wiederaufnahmeIgnoriertNachDerBeobachtungErsetzteDatei() throws Exception {
        Path datei = privateDatei();
        BasicFileAttributes beobachtet = attribute(datei);
        beimSperren = () -> {
            try {
                Files.writeString(datei, "neuer synthetischer Inhalt");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };

        empfang(1024 * 1024).annehmen(MANDANT, ScanProfil.STAPEL, datei, beobachtet);

        assertThat(schritte).isEmpty();
        assertThat(datei).hasContent("neuer synthetischer Inhalt");
    }

    private Path privateDatei() throws Exception {
        Path datei = pdf();
        Path privat = Files.createDirectories(wurzel.resolve(".worker/urinet/stapel")
                .resolve(UUID.randomUUID().toString())).resolve(datei.getFileName());
        return Files.move(datei, privat);
    }

    private StapelEmpfang empfang(long max) {
        return empfang(pruefung, max);
    }

    private StapelEmpfang empfang(ScanPdfPort scanPruefung, long max) {
        ScanPlatzWaechter platz = new ScanPlatzWaechter(max + 2, max + 1, max, new SpeicherAlarm() {
            @Override
            public boolean speicherKnapp(Stufe stufe, SpeicherMessung messung) {
                throw new UnsupportedOperationException();
            }
        }, ignored -> Long.MAX_VALUE);
        return empfang(scanPruefung, max, platz);
    }

    private StapelEmpfang empfang(ScanPdfPort scanPruefung, long max, ScanPlatzWaechter platz) {
        return empfang(scanPruefung, max, platz, Map.of("scan-urinet", MANDANT));
    }

    private StapelEmpfang empfang(ScanPdfPort scanPruefung, long max, ScanPlatzWaechter platz,
                                  Map<String, MandantCode> scanZuordnung) {
        AblagePort ablage = (AblagePort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, args) -> {
                    if (!methode.getName().equals("ablegenStapelEingang")) {
                        throw new UnsupportedOperationException(methode.getName());
                    }
                    schritte.add("ablage");
                    if (ablageFehler) {
                        speichern.beimAblage();
                        throw new IllegalStateException("Ablagefehler");
                    }
                    UUID id = (UUID) args[1];
                    var summe = scanPruefung.pruefsumme((Path) args[2]);
                    return new AbgelegteDatei(StapelSchluessel.eingang(id), "version", summe.sha256(),
                            summe.groesse(), Optional.empty());
                });
        DokumentArchivierungSperre sperre = (mandant, id) -> {
            if (beimSperren != null) {
                beimSperren.run();
            }
            return () -> { };
        };
        return new StapelEmpfang(scanPruefung, speichern, ablage, sperre, wurzel.resolve("arbeit").toString(),
                wurzel.toString(), scanZuordnung, Duration.ofDays(30), max, platz);
    }

    private ScanPlatzWaechter platz(long max) {
        return new ScanPlatzWaechter(max + 2, max + 1, max, new SpeicherAlarm() {
            @Override
            public boolean speicherKnapp(Stufe stufe, SpeicherMessung messung) {
                throw new UnsupportedOperationException();
            }
        }, ignored -> Long.MAX_VALUE);
    }

    private Path pdf() throws Exception {
        Path datei = eingang("synthetisch.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.save(datei.toFile());
        }
        return datei;
    }

    private Path eingang(String name) throws Exception {
        return Files.createDirectories(wurzel.resolve("scan-urinet/stapel")).resolve(name);
    }

    private Path beanspruchteDatei() throws Exception {
        try (var dateien = Files.walk(wurzel.resolve(".worker"))) {
            return dateien.filter(Files::isRegularFile).findFirst().orElseThrow();
        }
    }

    private static BasicFileAttributes attribute(Path datei) throws Exception {
        return Files.readAttributes(datei, BasicFileAttributes.class);
    }

    private class Speicher implements StapelEmpfangSpeicher {
        boolean vorhanden;
        String grund;
        ScanProfil profil;
        int seiten;
        String dateiname;
        Runnable beimEmpfang;
        Runnable beimAblage;
        Runnable beimAnlegen;

        @Override
        public void empfangen(UUID id, String sha256) {
            schritte.add("empfangen");
            if (beimEmpfang != null) {
                beimEmpfang.run();
            }
        }

        @Override
        public boolean vorhanden(String sha256) {
            schritte.add("vorhanden");
            return vorhanden;
        }

        @Override
        public void dublette(UUID id, String sha256) {
            schritte.add("dublette");
        }

        @Override
        public void anlegen(MandantCode mandant, UUID id, ScanProfil profil, String sha256, int seiten,
                            String dateiname, AbgelegteDatei datei) {
            schritte.add("anlegen");
            this.profil = profil;
            this.seiten = seiten;
            this.dateiname = dateiname;
            if (beimAnlegen != null) {
                beimAnlegen.run();
            }
        }

        @Override
        public void fehler(UUID id, String grund) {
            schritte.add("fehler");
            this.grund = grund;
        }

        @Override
        public void sftpSitzungskontingentAlarm(UUID id) {
        }

        private void beimAblage() {
            if (beimAblage != null) {
                beimAblage.run();
            }
        }
    }
}
