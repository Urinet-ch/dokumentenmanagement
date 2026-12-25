package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class ScanDateienTest {
    @TempDir
    Path wurzel;

    @Test
    void uebernimmtNurStabileDateienImKonfiguriertenMandantenUndProfil() throws Exception {
        for (String benutzer : List.of("scan-urinet", "scan-vhf-gsk", "scan-fremd")) {
            for (String profil : List.of("stapel", "einzeln", "glas")) {
                Files.createDirectories(wurzel.resolve(benutzer).resolve(profil));
            }
        }
        Path a = Files.writeString(wurzel.resolve("scan-urinet/stapel/a.pdf"), "a");
        Path b = Files.writeString(wurzel.resolve("scan-vhf-gsk/glas/b.pdf"), "b");
        Files.writeString(wurzel.resolve("scan-urinet/stapel/.teil"), "x");
        Files.writeString(wurzel.resolve("scan-vhf-gsk/glas/teil.part"), "x");
        Files.writeString(wurzel.resolve("scan-fremd/stapel/fremd.pdf"), "x");
        var scanner = new ScanDateien(wurzel, ScanVerzeichnisse.lesen("scan-urinet=urinet,scan-vhf-gsk=vhf-gsk"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.(tmp|part)")));
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        List<String> empfangen = new ArrayList<>();
        ScanDateien.Empfang empfang = (mandant, profil, pfad, attribute) ->
                empfangen.add(mandant.wert() + ":" + profil + ":" + pfad.getFileName());
        scanner.abrufen(start, empfang);
        Files.writeString(b, "neu");
        scanner.abrufen(start.plusSeconds(30), empfang);
        assertThat(empfangen).containsExactly("urinet:STAPEL:a.pdf");
        empfangen.clear();
        Files.delete(a);
        scanner.abrufen(start.plusSeconds(60), empfang);
        assertThat(empfangen).containsExactly("vhf-gsk:GLAS:b.pdf");
    }

    @Test
    void verweigertFehlendeProfilverzeichnisse() throws Exception {
        Files.createDirectory(wurzel.resolve("scan-a"));
        var scanner = new ScanDateien(wurzel, java.util.Map.of("scan-a", new MandantCode("urinet")),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        assertThatIOException().isThrownBy(() -> scanner.abrufen(Instant.now(), (m, p, d, a) -> { }));
    }

    @Test
    void profilverzeichnisAlsLinkWirdNichtGelesen() throws Exception {
        Path benutzer = Files.createDirectory(wurzel.resolve("scan-a"));
        Path ziel = Files.createDirectory(wurzel.resolve("ziel"));
        Files.createSymbolicLink(benutzer.resolve("stapel"), ziel);
        Files.createDirectories(benutzer.resolve("einzeln"));
        Files.createDirectories(benutzer.resolve("glas"));
        Files.writeString(ziel.resolve("datei.pdf"), "synthetisch");
        var scanner = new ScanDateien(wurzel, java.util.Map.of("scan-a", new MandantCode("urinet")),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        List<Path> empfangen = new ArrayList<>();
        assertThatIOException().isThrownBy(() ->
                scanner.abrufen(Instant.now(), (m, p, d, a) -> empfangen.add(d)));
        assertThat(empfangen).isEmpty();
    }

    @Test
    void dateiAlsLinkWirdAuchNachStabilitaetsfristNichtUebernommen() throws Exception {
        Path benutzer = Files.createDirectory(wurzel.resolve("scan-a"));
        for (String profil : List.of("stapel", "einzeln", "glas")) {
            Files.createDirectory(benutzer.resolve(profil));
        }
        Path ziel = Files.writeString(wurzel.resolve("ziel.pdf"), "synthetisch");
        Files.createSymbolicLink(benutzer.resolve("stapel/datei.pdf"), ziel);
        var scanner = new ScanDateien(wurzel, java.util.Map.of("scan-a", new MandantCode("urinet")),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        List<Path> empfangen = new ArrayList<>();
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        scanner.abrufen(start, (m, p, d, a) -> empfangen.add(d));
        scanner.abrufen(start.plusSeconds(30), (m, p, d, a) -> empfangen.add(d));
        assertThat(empfangen).isEmpty();
    }

    @Test
    void liestEndnamenAuchWennEinHardlinkImStagingVerbleibt() throws Exception {
        for (String profil : List.of("stapel", "einzeln", "glas")) {
            Files.createDirectories(wurzel.resolve("scan-urinet").resolve(profil));
        }
        Path staging = Files.createDirectories(wurzel.resolve("scan-urinet/.sftp-staging"));
        Path teil = Files.writeString(staging.resolve("unfertig.pdf"), "unvollständig");
        Path gemeinsam = Files.writeString(staging.resolve("veroeffentlicht.part"), "fertig");
        Path ziel = Files.createLink(wurzel.resolve("scan-urinet/stapel/fertig.pdf"), gemeinsam);
        var scanner = new ScanDateien(wurzel, ScanVerzeichnisse.lesen("scan-urinet=urinet"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        Instant start = Instant.parse("2026-01-01T00:00:00Z");
        List<Path> empfangen = new ArrayList<>();
        ScanDateien.Empfang empfang = (mandant, profil, pfad, attribute) -> empfangen.add(pfad);
        scanner.abrufen(start, empfang);
        scanner.abrufen(start.plusSeconds(30), empfang);
        assertThat(empfangen).containsExactly(ziel);
        assertThat(teil).hasContent("unvollständig");
        assertThat(Files.isSameFile(ziel, gemeinsam)).isTrue();
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void nimmtNachAbbruchBeanspruchteDateiBeimNaechstenTaktWiederAuf() throws Exception {
        for (String profil : List.of("stapel", "einzeln", "glas")) {
            Files.createDirectories(wurzel.resolve("scan-urinet").resolve(profil));
        }
        Path beansprucht = Files.createDirectories(wurzel.resolve(".worker/urinet/stapel"))
                .resolve("zufall.pdf");
        Files.writeString(beansprucht, "synthetischer Scan");
        var scanner = new ScanDateien(wurzel, ScanVerzeichnisse.lesen("scan-urinet=urinet"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        List<String> aufnahmen = new ArrayList<>();

        scanner.abrufen(Instant.now(), (mandant, profil, datei, attribute) ->
                aufnahmen.add(mandant.wert() + ":" + profil + ":" + datei.getFileName()));

        assertThat(aufnahmen).containsExactly("urinet:STAPEL:zufall.pdf");
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-24")
    void nimmtVerschachtelteClaimsMitUrsprungsnamenBeimNaechstenTaktWiederAuf() throws Exception {
        for (String profil : List.of("stapel", "einzeln", "glas")) {
            Files.createDirectories(wurzel.resolve("scan-urinet").resolve(profil));
        }
        Path beansprucht = Files.createDirectories(wurzel.resolve(".worker/urinet/stapel")
                .resolve(UUID.randomUUID().toString())).resolve("ursprung.pdf");
        Files.writeString(beansprucht, "synthetischer Scan");
        var scanner = new ScanDateien(wurzel, ScanVerzeichnisse.lesen("scan-urinet=urinet"),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        List<String> aufnahmen = new ArrayList<>();

        scanner.abrufen(Instant.now(), (mandant, profil, datei, attribute) ->
                aufnahmen.add(mandant.wert() + ":" + profil + ":" + datei.getFileName()));

        assertThat(aufnahmen).containsExactly("urinet:STAPEL:ursprung.pdf");
    }

    @Test
    void meldetNichtZugeordneteClaimsOhneDateiOderMandantennamen() throws Exception {
        Path claim = Files.createDirectories(wurzel.resolve(".worker/fremd/stapel")
                .resolve(UUID.randomUUID().toString())).resolve("geheim.pdf");
        Files.writeString(claim, "synthetisch");
        var scanner = new ScanDateien(wurzel, java.util.Map.of(),
                new ScanStabilitaet(Duration.ofSeconds(30), Pattern.compile(".*\\.part")));
        List<Path> empfangen = new ArrayList<>();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            scanner.abrufen(Instant.now(), (mandant, profil, datei, attribute) -> empfangen.add(datei));
            assertThat(log.eintraege()).anySatisfy(eintrag -> {
                assertThat(eintrag.getLevel()).isEqualTo(java.util.logging.Level.WARNING);
                assertThat(log.nachricht(eintrag)).contains("ohne Mandantenzuordnung")
                        .doesNotContain("fremd", "geheim.pdf");
            });
        }
        assertThat(empfangen).isEmpty();
        assertThat(claim).exists();
    }
}
