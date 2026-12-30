package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Pruefsumme;
import ch.urinet.archiv.ablage.domain.Sperrmodus;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import ch.urinet.archiv.sicherung.application.SicherungBucketExport;
import ch.urinet.archiv.sicherung.application.BucketExportLeser;
import ch.urinet.archiv.sicherung.application.SicherungExportSpeicher;
import ch.urinet.archiv.sicherung.application.SicherungExportVerwaltung;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZiel;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZiel.Quittung;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielKeinZugriff;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielNichtGeeignet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SicherungWiederherstellungKommandoTest {

    private static final MandantCode CODE = new MandantCode("probe");
    private static final String LAUF_ID = "lauf-test";
    private static final Instant LAST_MODIFIED = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void prueftAlleZieleVorDerErstenBereinigung() {
        MandantCode erster = new MandantCode("erster");
        MandantCode zweiter = new MandantCode("zweiter");
        MandantCode dritter = new MandantCode("dritter");
        List<MandantCode> alle = List.of(erster, zweiter, dritter);
        for (List<MandantCode> ungeeignet : List.of(List.of(zweiter), List.of(erster, dritter), List.<MandantCode>of())) {
            List<String> aufrufe = new ArrayList<>();
            WiederherstellungsZiel ziel = (WiederherstellungsZiel) Proxy.newProxyInstance(
                    WiederherstellungsZiel.class.getClassLoader(), new Class<?>[]{WiederherstellungsZiel.class},
                    (proxy, methode, args) -> {
                        MandantCode mandant = (MandantCode) args[0];
                        aufrufe.add(methode.getName() + ":" + mandant.wert());
                        if (methode.getName().equals("leer")) {
                            if (ungeeignet.contains(mandant)) {
                                throw new WiederherstellungsZielNichtGeeignet(mandant);
                            }
                            return false;
                        }
                        if (methode.getName().equals("probeBereinigen")) {
                            return null;
                        }
                        throw new AssertionError("Unerwarteter Zielzugriff");
                    });
            SicherungKommando kommando = kommando(ziel);
            if (ungeeignet.isEmpty()) {
                kommando.probeZieleBereinigen(alle);
                assertThat(aufrufe).containsExactly("leer:erster", "leer:zweiter", "leer:dritter",
                        "probeBereinigen:erster", "probeBereinigen:zweiter", "probeBereinigen:dritter");
            } else {
                assertThatThrownBy(() -> kommando.probeZieleBereinigen(alle))
                        .isInstanceOfSatisfying(WiederherstellungsZielNichtGeeignet.class,
                                fehler -> assertThat(fehler.mandanten()).containsExactlyElementsOf(ungeeignet));
                assertThat(aufrufe).containsExactly("leer:erster", "leer:zweiter", "leer:dritter");
            }
        }
    }

    @Test
    void inventarUndStromTragenMandantenUndLaufbezug() throws Exception {
        SicherungKommando kommando = kommando(new InMemoryZiel());
        ByteArrayOutputStream inventarBytes = new ByteArrayOutputStream();
        int inventarExit = kommando.ausfuehren(List.of("inventar", "--mandant", CODE.wert(), "--lauf-id", LAUF_ID),
                new PrintStream(inventarBytes, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        var kopf = new ObjectMapper().readValue(inventarBytes.toByteArray(),
                SicherungBucketExport.InventarKopf.class);
        ByteArrayOutputStream stromBytes = new ByteArrayOutputStream();
        int stromExit = kommando.ausfuehren(List.of("zuwachs", "--mandant", CODE.wert(), "--lauf-id", LAUF_ID),
                new PrintStream(stromBytes, true, StandardCharsets.UTF_8),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        var stromLeser = new BucketExportLeser(new ByteArrayInputStream(stromBytes.toByteArray()));

        assertThat(inventarExit).isZero();
        assertThat(kopf.format()).isEqualTo(SicherungBucketExport.INVENTAR_FORMAT);
        assertThat(kopf.mandant()).isEqualTo(CODE.wert());
        assertThat(kopf.laufId()).isEqualTo(LAUF_ID);
        assertThat(stromExit).isZero();
        assertThat(stromLeser.naechstes()).isEmpty();
        assertThat(stromLeser.koepfe()).containsExactly(new BucketExportLeser.StromKopf(
                SicherungBucketExport.BUCKET_FORMAT_ID, CODE.wert(), LAUF_ID));
        assertThat(SicherungKommando.lesen(List.of("inventar", "--mandant", CODE.wert()))).isEmpty();
    }

    @Test
    void liestPflichtargumenteUndOptionaleKappung() {
        var aufruf = SicherungKommando.lesen(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                "inventar.jsonl", "--strom", "strom.bin", "--kappen"));

        assertThat(aufruf).isPresent();
        assertThat(aufruf.orElseThrow().kappen()).isTrue();
        assertThat(SicherungKommando.lesen(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                "inventar.jsonl", "--strom", "voll", "--strom", "zuwachs")).orElseThrow().stroeme())
                .containsExactly(Path.of("voll"), Path.of("zuwachs"));
        assertThat(SicherungKommando.lesen(List.of("wiederherstellen", "--mandant", "probe", "--strom", "strom.bin")))
                .isEmpty();
        assertThat(SicherungKommando.lesen(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                "inventar.jsonl"))).isEmpty();
        assertThat(SicherungKommando.lesen(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                "inventar.jsonl", "--strom", "strom.bin", "--kappen", "--kappen"))).isEmpty();
    }

    @Test
    void kommandoStelltMehrereStroemeOhneZusammenkopierenWiederHer(@org.junit.jupiter.api.io.TempDir Path temp)
            throws Exception {
        byte[] inhalt = "synthetisch".getBytes(StandardCharsets.UTF_8);
        Path voll = temp.resolve("voll.bin");
        Path zuwachs = temp.resolve("zuwachs.bin");
        Files.write(voll, frame("archiv/a", "v1", inhalt));
        Files.write(zuwachs, frame("archiv/b", "v2", inhalt));
        Path inventar = temp.resolve("inventar.jsonl");
        ObjectMapper json = new ObjectMapper();
        var erste = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, "archiv/a", "v1",
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null, CODE.wert(), LAUF_ID);
        var zweite = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, "archiv/b", "v2",
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null, CODE.wert(), LAUF_ID);
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n"
                + json.writeValueAsString(erste) + "\n" + json.writeValueAsString(zweite) + "\n");
        InMemoryZiel ziel = new InMemoryZiel();
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(ziel).ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", voll.toString(), "--strom", zuwachs.toString(), "--kappen"),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isZero();
        assertThat(json.readTree(stdout.toByteArray()).path("versionen").asLong()).isEqualTo(2);
        assertThat(ziel.geschriebene).containsExactly("archiv/a@v1", "archiv/b@v2");
        assertThat(ziel.bereinigungen).isZero();
        assertThat(SicherungKommando.lesen(List.of("bereinigen", "--mandant", "probe"))).isEmpty();
        assertThat(stderr.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void kommandoRuftAnwendungUeberZielPortAufUndGibtNurZaehlerAus(@org.junit.jupiter.api.io.TempDir Path temp)
            throws Exception {
        byte[] inhalt = "synthetisch".getBytes(StandardCharsets.UTF_8);
        Path strom = temp.resolve("strom.bin");
        Files.write(strom, frame("archiv/a", "v1", inhalt));
        Path inventar = temp.resolve("inventar.jsonl");
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, "archiv/a", "v1",
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null, CODE.wert(), LAUF_ID);
        ObjectMapper json = new ObjectMapper();
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n"
                + json.writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
        InMemoryZiel ziel = new InMemoryZiel();
        SicherungKommando kommando = kommando(ziel);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", strom.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isZero();
        JsonNode status = new ObjectMapper().readTree(stdout.toByteArray());
        assertThat(status.size()).isEqualTo(8);
        assertThat(status.path("versionen").asLong()).isEqualTo(1);
        assertThat(status.path("fehlendInKette").asLong()).isZero();
        assertThat(status.path("ueberzaehlig").asLong()).isZero();
        assertThat(status.path("seitherGeloescht").asLong()).isZero();
        assertThat(status.path("seitherGeloeschtArchiv").asLong()).isZero();
        assertThat(stdout.toString(StandardCharsets.UTF_8))
                .contains("\"seitherGeloescht\":0,\"seitherGeloeschtArchiv\":0}");
        assertThat(stdout.toString(StandardCharsets.UTF_8)).doesNotContain("archiv/a", strom.toString(),
                inventar.toString());
        assertThat(stderr.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(ziel.geschriebene).containsExactly("archiv/a@v1");
    }

    @Test
    void jsonZaehltVersionenAusAelterenStroemenAlsSeitherGeloescht(@org.junit.jupiter.api.io.TempDir Path temp)
            throws Exception {
        byte[] alt = "frueher".getBytes(StandardCharsets.UTF_8);
        byte[] aktuell = "aktuell".getBytes(StandardCharsets.UTF_8);
        Path voll = temp.resolve("voll.bin");
        Path zuwachs = temp.resolve("zuwachs.bin");
        ByteArrayOutputStream alteFrames = new ByteArrayOutputStream();
        alteFrames.writeBytes(frame(CODE, "lauf-alt", "archiv/alt", "v1", alt));
        alteFrames.writeBytes(frame(CODE, "lauf-alt", "archiv/alt", "v1", alt));
        alteFrames.writeBytes(frame(CODE, "lauf-alt", "manifest/alt", "v3", alt));
        alteFrames.writeBytes(frame(CODE, "lauf-alt", "eingang/alt", "v4", alt));
        Files.write(voll, alteFrames.toByteArray());
        Files.write(zuwachs, frame(CODE, LAUF_ID, "archiv/aktuell", "v2", aktuell));
        Path inventar = temp.resolve("inventar.jsonl");
        ObjectMapper json = new ObjectMapper();
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT,
                "archiv/aktuell", "v2", false, aktuell.length, LAST_MODIFIED.toString(), "", null, null,
                CODE.wert(), LAUF_ID);
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n"
                + json.writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
        InMemoryZiel ziel = new InMemoryZiel();
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(ziel).ausfuehren(List.of("wiederherstellen", "--mandant", CODE.wert(), "--inventar",
                        inventar.toString(), "--strom", voll.toString(), "--strom", zuwachs.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        JsonNode status = json.readTree(stdout.toByteArray());
        assertThat(exit).isZero();
        assertThat(status.path("versionen").asLong()).isEqualTo(1);
        assertThat(status.path("ueberzaehlig").asLong()).isZero();
        assertThat(status.path("seitherGeloescht").asLong()).isEqualTo(3);
        assertThat(status.path("seitherGeloeschtArchiv").asLong()).isEqualTo(2);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .isEqualTo("Warnung: 2 seither gelöschte Archiv- oder Manifestversionen (Mandant probe)."
                        + System.lineSeparator())
                .doesNotContain("archiv/alt", "manifest/alt", "eingang/alt");
        assertThat(ziel.geschriebene).containsExactly("archiv/aktuell@v2");

        var fehlt = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT,
                "archiv/fehlt", "v5", false, aktuell.length, LAST_MODIFIED.toString(), "", null, null,
                CODE.wert(), LAUF_ID);
        Files.writeString(inventar, json.writeValueAsString(fehlt) + "\n", StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);
        stdout.reset();
        stderr.reset();
        int fehlerExit = kommando(new InMemoryZiel()).ausfuehren(List.of("wiederherstellen", "--mandant", CODE.wert(),
                        "--inventar", inventar.toString(), "--strom", voll.toString(), "--strom", zuwachs.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(fehlerExit).isEqualTo(4);
        assertThat(json.readTree(stdout.toByteArray()).path("seitherGeloeschtArchiv").asLong()).isEqualTo(2);
        assertThat(stderr.toString(StandardCharsets.UTF_8)).contains("Warnung: 2", "Mandant probe")
                .doesNotContain("archiv/alt", "manifest/alt", "eingang/alt");
    }

    @Test
    void geloeschterEingangErzeugtKeineArchivwarnung(@org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        byte[] inhalt = "synthetisch".getBytes(StandardCharsets.UTF_8);
        Path voll = temp.resolve("voll.bin");
        Path aktuell = temp.resolve("aktuell.bin");
        Path inventar = temp.resolve("inventar.jsonl");
        Files.write(voll, frame(CODE, "lauf-alt", "eingang/alt", "v1", inhalt));
        Files.write(aktuell, frame(CODE, LAUF_ID, "archiv/aktuell", "v2", inhalt));
        ObjectMapper json = new ObjectMapper();
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT,
                "archiv/aktuell", "v2", false, inhalt.length, LAST_MODIFIED.toString(), "", null, null,
                CODE.wert(), LAUF_ID);
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n"
                + json.writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(new InMemoryZiel()).ausfuehren(List.of("wiederherstellen", "--mandant", CODE.wert(),
                        "--inventar", inventar.toString(), "--strom", voll.toString(), "--strom", aktuell.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        JsonNode status = json.readTree(stdout.toByteArray());
        assertThat(exit).isZero();
        assertThat(status.path("seitherGeloescht").asLong()).isEqualTo(1);
        assertThat(status.path("seitherGeloeschtArchiv").asLong()).isZero();
        assertThat(stderr.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void weistV1InventarBeimRestoreOhneSchreibzugriffAb(@org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        Path strom = temp.resolve("strom.bin");
        Files.write(strom, frame("archiv/a", "v1", "synthetisch".getBytes(StandardCharsets.UTF_8)));
        Path inventar = temp.resolve("inventar-v1.jsonl");
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT_V1, "archiv/a",
                "v1", false, 11, LAST_MODIFIED.toString(), "", null, null);
        Files.writeString(inventar, new ObjectMapper().writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
        InMemoryZiel ziel = new InMemoryZiel();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(ziel).ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", strom.toString()),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(3);
        assertThat(ziel.geschriebene).isEmpty();
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Inventarformat V1 wird nicht unterstützt", "ARCHIV_VOLLEXPORT=1", "V2-Inventar");
    }

    @Test
    void weistV1StromMitV2InventarVorDemSchreibenAbUndNenntNeuenVollexport(
            @org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        Path strom = temp.resolve("strom-v1.bin");
        Files.writeString(strom, SicherungBucketExport.BUCKET_FORMAT_V1, StandardCharsets.US_ASCII);
        Path inventar = temp.resolve("inventar-v2.jsonl");
        ObjectMapper json = new ObjectMapper();
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n", StandardCharsets.UTF_8);
        InMemoryZiel ziel = new InMemoryZiel();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(ziel).ausfuehren(List.of("wiederherstellen", "--mandant", CODE.wert(), "--inventar",
                        inventar.toString(), "--strom", strom.toString()),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(3);
        assertThat(ziel.geschriebene).isEmpty();
        assertThat(stderr.toString(StandardCharsets.UTF_8)).contains("V1-Inventar oder -Strom",
                "ARCHIV_VOLLEXPORT=1");
    }

    @Test
    void kappungAusserhalbProbeWirdMitExitZweiUndOhneDateidatenAbgelehnt(
            @org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        String schluessel = "archiv/synthetische-geheimdatei.pdf";
        Path inventar = temp.resolve("inventar-mit-synthetischem-schluessel.jsonl");
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, schluessel, "v1",
                false, 1, LAST_MODIFIED.toString(), "", null, null, CODE.wert(), LAUF_ID);
        ObjectMapper json = new ObjectMapper();
        Files.writeString(inventar, json.writeValueAsString(new SicherungBucketExport.InventarKopf(
                SicherungBucketExport.INVENTAR_FORMAT, CODE.wert(), LAUF_ID)) + "\n"
                + json.writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
        Path strom = temp.resolve("synthetischer-strom-dateiname.bin");
        InMemoryZiel ziel = new InMemoryZiel("urinet-archiv-a-probe");
        SicherungKommando kommando = kommando(ziel);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", strom.toString(), "--kappen"),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(2);
        assertThat(stdout.toString(StandardCharsets.UTF_8)).doesNotContain(schluessel, inventar.toString(),
                strom.toString());
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Wiederherstellung abgebrochen: Ziel nicht leer oder Kappung nicht zulässig.")
                .doesNotContain(schluessel, inventar.toString(), strom.toString());
        assertThat(ziel.geschriebene).isEmpty();
    }

    @Test
    void ablageStubBrichtVorDemLesenMitExitZweiAb(@org.junit.jupiter.api.io.TempDir Path temp) {
        InMemoryZiel ziel = new InMemoryZiel("archiv-test-");
        SicherungKommando kommando = kommando(ziel, true);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Path inventar = temp.resolve("nicht-vorhandenes-inventar.jsonl");
        Path strom = temp.resolve("nicht-vorhandener-strom.bin");

        int exit = kommando.ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", strom.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(2);
        assertThat(stdout.toString(StandardCharsets.UTF_8)).contains("\"versionen\":0");
        assertThat(stderr.toString(StandardCharsets.UTF_8)).contains("Ablage-Stub", "Mandant probe")
                .doesNotContain(inventar.toString(), strom.toString(), "archiv-test-probe");
        assertThat(ziel.geschriebene).isEmpty();
    }

    @Test
    void ungeeignetesS3ZielGibtExitZweiOhneBucketOderDateiangaben(@org.junit.jupiter.api.io.TempDir Path temp)
            throws Exception {
        InMemoryZiel ziel = new InMemoryZiel("archiv-test-", true);
        SicherungKommando kommando = kommando(ziel);
        Path inventar = temp.resolve("inventar.jsonl");
        Path strom = temp.resolve("strom.bin");
        Files.writeString(inventar, "", StandardCharsets.UTF_8);
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", strom.toString()),
                new PrintStream(stdout, true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(2);
        assertThat(stdout.toString(StandardCharsets.UTF_8)).contains("\"versionen\":0");
        assertThat(stderr.toString(StandardCharsets.UTF_8)).contains("Mandant probe")
                .doesNotContain("archiv-test-probe", inventar.toString(), strom.toString());
        assertThat(ziel.geschriebene).isEmpty();
    }

    @Test
    void fehlenderZugriffWirdAuchBeimSicherungskommandoKlarGemeldet(
            @org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        WiederherstellungsZiel ziel = (WiederherstellungsZiel) Proxy.newProxyInstance(
                WiederherstellungsZiel.class.getClassLoader(), new Class<?>[]{WiederherstellungsZiel.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("leer")) {
                        throw new WiederherstellungsZielKeinZugriff(new IllegalStateException("geheim"));
                    }
                    throw new AssertionError("Unerwarteter Zielzugriff");
                });
        Path inventar = temp.resolve("inventar.jsonl");
        Files.writeString(inventar, "");
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        int exit = kommando(ziel).ausfuehren(List.of("wiederherstellen", "--mandant", "probe", "--inventar",
                        inventar.toString(), "--strom", temp.resolve("strom").toString()),
                new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                new PrintStream(stderr, true, StandardCharsets.UTF_8));

        assertThat(exit).isEqualTo(3);
        assertThat(stderr.toString(StandardCharsets.UTF_8))
                .contains("Wiederherstellung fehlgeschlagen: WiederherstellungsZielKeinZugriff")
                .doesNotContain("geheim", inventar.toString());
    }

    private static SicherungKommando kommando(WiederherstellungsZiel ziel) {
        return kommando(ziel, false);
    }

    private static SicherungKommando kommando(WiederherstellungsZiel ziel, boolean ablageStub) {
        return new SicherungKommando(new SicherungBucketExport(ablage()),
                new SicherungExportVerwaltung(new SicherungExportSpeicher() {
                    @Override
                    public void festhalten(SicherungsArt art, Optional<MandantCode> mandant, String sha256) { }

                    @Override
                    public Optional<Instant> juengsterEintrag(SicherungsArt art, Optional<MandantCode> mandant) {
                        return Optional.empty();
                    }
                }, mandantRegister()),
                new ObjectMapper(), ziel, Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
                ablageStub);
    }

    private static MandantRegister mandantRegister() {
        return new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return code.equals(CODE);
            }

            @Override
            public void eintragen(Mandant mandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return List.of(new Mandant(CODE, "Probe", "m_probe", "urinet-archiv-p-probe",
                        Geschaeftsjahresende.STANDARD, true));
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                return Optional.empty();
            }
        };
    }

    private static AblagePort ablage() {
        return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, methode, argumente) -> switch (methode.getName()) {
                    case "versionen" -> new Versionsseite(List.of(), Optional.empty());
                    case "toString" -> "AblageTest";
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static byte[] frame(String schluessel, String versionId, byte[] inhalt) throws IOException {
        return frame(CODE, LAUF_ID, schluessel, versionId, inhalt);
    }

    private static byte[] frame(MandantCode mandant, String laufId, String schluessel, String versionId,
                                byte[] inhalt) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream aus = new DataOutputStream(bytes)) {
            aus.write(SicherungBucketExport.BUCKET_FORMAT.getBytes(StandardCharsets.US_ASCII));
            text(aus, mandant.wert());
            text(aus, laufId);
            aus.writeInt(0x55424a31);
            text(aus, schluessel);
            text(aus, versionId);
            aus.writeLong(inhalt.length);
            aus.writeLong(LAST_MODIFIED.toEpochMilli());
            aus.write(inhalt);
            aus.writeInt(0x53484131);
            aus.write(Pruefsumme.sha256().digest(inhalt));
        }
        return bytes.toByteArray();
    }

    private static void text(DataOutputStream aus, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        aus.writeInt(bytes.length);
        aus.write(bytes);
    }

    private static final class InMemoryZiel implements WiederherstellungsZiel {
        private final List<String> geschriebene = new ArrayList<>();
        private final String praefix;
        private final boolean nichtGeeignet;
        private int bereinigungen;

        private InMemoryZiel() {
            this("urinet-archiv-p-", false);
        }

        private InMemoryZiel(String praefix) {
            this(praefix, false);
        }

        private InMemoryZiel(String praefix, boolean nichtGeeignet) {
            this.praefix = praefix;
            this.nichtGeeignet = nichtGeeignet;
        }

        @Override
        public Quittung schreiben(String schluessel, String versionId, Instant lastModified, InputStream inhalt,
                                  long groesse) {
            try {
                byte[] daten = inhalt.readAllBytes();
                geschriebene.add(schluessel + "@" + versionId);
                return new Quittung("restored-" + versionId, HexFormat.of().formatHex(
                        Pruefsumme.sha256().digest(daten)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public void sperren(Quittung quittung, Sperrmodus modus, Instant bis) {
            throw new AssertionError("Inventar enthält keine Sperre");
        }

        @Override
        public void verwerfen(Quittung quittung) {
            throw new AssertionError("Der gültige Export muss bleiben");
        }

        @Override
        public String praefix() {
            return praefix;
        }

        @Override
        public boolean leer(MandantCode mandant) {
            if (nichtGeeignet) {
                throw new WiederherstellungsZielNichtGeeignet(mandant);
            }
            return true;
        }

        @Override
        public void probeBereinigen(MandantCode mandant) {
            bereinigungen++;
        }
    }
}
