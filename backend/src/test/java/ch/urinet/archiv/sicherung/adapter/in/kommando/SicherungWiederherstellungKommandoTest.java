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

class SicherungWiederherstellungKommandoTest {

    private static final MandantCode CODE = new MandantCode("probe");
    private static final Instant LAST_MODIFIED = Instant.parse("2026-01-01T00:00:00Z");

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
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null);
        var zweite = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, "archiv/b", "v2",
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null);
        Files.writeString(inventar, json.writeValueAsString(erste) + "\n" + json.writeValueAsString(zweite) + "\n");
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
                false, inhalt.length, LAST_MODIFIED.toString(), "", null, null);
        Files.writeString(inventar, new ObjectMapper().writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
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
        assertThat(status.size()).isEqualTo(6);
        assertThat(status.path("versionen").asLong()).isEqualTo(1);
        assertThat(status.path("fehlendInKette").asLong()).isZero();
        assertThat(status.path("ueberzaehlig").asLong()).isZero();
        assertThat(stdout.toString(StandardCharsets.UTF_8)).doesNotContain("archiv/a", strom.toString(),
                inventar.toString());
        assertThat(stderr.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(ziel.geschriebene).containsExactly("archiv/a@v1");
    }

    @Test
    void kappungAusserhalbProbeWirdMitExitZweiUndOhneDateidatenAbgelehnt(
            @org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        String schluessel = "archiv/synthetische-geheimdatei.pdf";
        Path inventar = temp.resolve("inventar-mit-synthetischem-schluessel.jsonl");
        var zeile = new SicherungBucketExport.InventarZeile(SicherungBucketExport.INVENTAR_FORMAT, schluessel, "v1",
                false, 1, LAST_MODIFIED.toString(), "", null, null);
        Files.writeString(inventar, new ObjectMapper().writeValueAsString(zeile) + "\n", StandardCharsets.UTF_8);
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
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream aus = new DataOutputStream(bytes)) {
            aus.write(SicherungBucketExport.BUCKET_FORMAT.getBytes(StandardCharsets.US_ASCII));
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
