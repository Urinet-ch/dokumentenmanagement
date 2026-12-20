package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ProtokollZeilenSerialisierung;
import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MandantVollexportSchreiberTest {

    private final List<String> manifestKopien = new java.util.ArrayList<>();

    @Test
    void csvEntschaerftFormelnUndEscapedAnfuehrungszeichen() {
        String zeile = MandantVollexportSchreiber.csvZeile("=1+1", "+1", "-1", "@cmd", "a\"b");

        assertThat(zeile).isEqualTo("\"'=1+1\",\"'+1\",\"'-1\",\"'@cmd\",\"a\"\"b\"\r\n");
    }

    @Test
    void csvEntschaerftAuchTabulatorUndWagenruecklauf() {
        assertThat(MandantVollexportSchreiber.csvZeile("\t=cmd", "\rx")).isEqualTo("\"'\t=cmd\",\"'\rx\"\r\n");
    }

    @Test
    void beideCsvDateienImZipSchuetzenTextfelder(@TempDir Path temp) throws Exception {
        List<String> werte = List.of("=1", "+1", "-1", "@test", "\ttest", "\rtest");
        List<MandantVollexportDaten.Dokument> dokumente = new java.util.ArrayList<>();
        List<MandantVollexportDaten.Manifestdatei> manifeste = new java.util.ArrayList<>();
        Map<String, byte[]> inhalt = new java.util.HashMap<>();
        for (int i = 0; i < werte.size(); i++) {
            String wert = werte.get(i);
            String schluessel = wert + i;
            byte[] daten = ("manifest" + i).getBytes(StandardCharsets.UTF_8);
            inhalt.put(schluessel, daten);
            dokumente.add(new MandantVollexportDaten.Dokument(new UUID(0, i + 1), wert, wert, "{}", List.of()));
            manifeste.add(new MandantVollexportDaten.Manifestdatei(LocalDate.of(2026, 1, i + 1),
                    wert, schluessel, wert, sha(daten)));
        }

        Path zipPfad = schreiben(temp, daten(dokumente, manifeste), ablage(inhalt));
        try (ZipFile zip = new ZipFile(zipPfad.toFile())) {
            var metadaten = CSVFormat.DEFAULT.parse(new StringReader(text(zip, "metadaten.csv"))).getRecords();
            var manifest = CSVFormat.DEFAULT.parse(new StringReader(text(zip, "manifeste.csv"))).getRecords();
            assertThat(metadaten).hasSize(werte.size() + 1);
            assertThat(manifest).hasSize(werte.size() + 1);
            for (int i = 0; i < werte.size(); i++) {
                String wert = werte.get(i);
                assertThat(metadaten.get(i + 1).get(1)).isEqualTo("'" + wert);
                assertThat(metadaten.get(i + 1).get(2)).isEqualTo("'" + wert);
                assertThat(manifest.get(i + 1).get(0)).isEqualTo(LocalDate.of(2026, 1, i + 1).toString());
                assertThat(manifest.get(i + 1).get(1)).isEqualTo("'" + wert);
                assertThat(manifest.get(i + 1).get(2)).isEqualTo("'" + wert + i);
                assertThat(manifest.get(i + 1).get(3)).isEqualTo("'" + wert);
            }
        }
    }

    @Test
    void zipEnthaeltOriginalArbeitsfassungPdfaMetadatenManifestUndPruefsummen(@TempDir Path temp) throws Exception {
        UUID id = UUID.randomUUID();
        Map<String, byte[]> inhalt = Map.of(
                "archiv/o", "original".getBytes(), "archiv/a", "arbeit".getBytes(),
                "archiv/p", "pdfa".getBytes(), "manifest/m", "manifest".getBytes());
        var dokument = new MandantVollexportDaten.Dokument(id, "ARCHIVIERT", "BELEG", "{\"id\":\"" + id + "\"}", List.of(
                datei("archiv/o", inhalt, "dateien/" + id + "/ORIGINAL-1.bin"),
                datei("archiv/a", inhalt, "dateien/" + id + "/ARBEITSFASSUNG-1.bin"),
                datei("archiv/p", inhalt, "dateien/" + id + "/pdfa.pdf")));
        var manifest = new MandantVollexportDaten.Manifestdatei(java.time.LocalDate.of(2026, 1, 2), "json",
                "manifest/m", "versions-id-der-quelle", sha(inhalt.get("manifest/m")));

        Path zipPfad = schreiben(temp, daten(List.of(dokument), List.of(manifest)), ablage(inhalt),
                konfiguration());

        assertThat(manifestKopien).containsExactly("manifest/m");
        try (ZipFile zip = new ZipFile(zipPfad.toFile())) {
            assertThat(text(zip, "dateien/" + id + "/ORIGINAL-1.bin")).isEqualTo("original");
            assertThat(text(zip, "dateien/" + id + "/ARBEITSFASSUNG-1.bin")).isEqualTo("arbeit");
            assertThat(text(zip, "dateien/" + id + "/pdfa.pdf")).isEqualTo("pdfa");
            assertThat(text(zip, "manifeste/2026-01-02/0.bin")).isEqualTo("manifest");
            assertThat(text(zip, "metadaten.json")).contains(id.toString());
            assertThat(text(zip, "metadaten.csv")).contains(id.toString(), "ARCHIVIERT");
            assertThat(text(zip, "manifeste.csv")).contains("manifest/m");
            assertThat(text(zip, "zugriff_protokoll.jsonl")).contains("\"aktion\":\"ANZEIGEN\"");
            assertThat(text(zip, "benutzer_verzeichnis.jsonl")).contains("\"benutzer\":\"synthetic-user\"");
            String zeile = text(zip, "zugriff_protokoll.jsonl").strip();
            String blatt = text(zip, "protokoll_blatt.jsonl");
            String erwarteterHash = ProtokollZeilenSerialisierung.sha256("zugriff_protokoll", zugriffszeile());
            assertThat(zeile).contains("\"bearbeiter\":\"synthetic-user\"");
            assertThat(blatt).contains("\"tabelle\":\"zugriff_protokoll\"")
                    .contains("\"zeile_id\":1").contains("\"sha256\":\"" + erwarteterHash + "\"");
            assertThat(text(zip, "wissensbasis.zip")).isEqualTo("Wissenspaket");
            assertThat(text(zip, "konfiguration.json")).isEqualTo("{\"version\":2}");
            assertThat(text(zip, "konfiguration/versionen.json"))
                    .isEqualTo("[{\"version\":1,\"inhalt\":{\"version\":1}},"
                            + "{\"version\":2,\"inhalt\":{\"version\":2}}]");
            assertThat(text(zip, "pruefsummen.sha256"))
                    .contains(sha(inhalt.get("archiv/o")) + "  dateien/" + id + "/ORIGINAL-1.bin")
                    .contains(sha(inhalt.get("archiv/p")) + "  dateien/" + id + "/pdfa.pdf")
                    .contains(sha(inhalt.get("manifest/m")) + "  manifeste/2026-01-02/0.bin")
                    .contains("  metadaten.json")
                    .contains(sha("Wissenspaket".getBytes()) + "  wissensbasis.zip");
        }
    }

    @Test
    void seitenwechselUeberZweihundertDokumenteSchreibtAlleEinmal(@TempDir Path temp) throws Exception {
        List<MandantVollexportDaten.Dokument> alle = new java.util.ArrayList<>();
        for (int i = 0; i < 405; i++) {
            alle.add(new MandantVollexportDaten.Dokument(new UUID(0, i + 1), "NEU", "BELEG", "{\"n\":" + i + "}",
                    List.of()));
        }

        Path zipPfad = schreiben(temp, daten(alle, List.of()), ablage(Map.of()));

        try (ZipFile zip = new ZipFile(zipPfad.toFile())) {
            String csv = text(zip, "metadaten.csv");
            assertThat(csv.lines().count()).isEqualTo(406);
            assertThat(text(zip, "metadaten.json")).contains("{\"n\":0}", "{\"n\":404}");
        }
    }

    @Test
    void abweichendePruefsummeBrichtAbOhneZip(@TempDir Path temp) {
        UUID id = UUID.randomUUID();
        Map<String, byte[]> inhalt = Map.of("archiv/o", "original".getBytes());
        var dokument = new MandantVollexportDaten.Dokument(id, "ARCHIVIERT", "BELEG", "{}", List.of(
                new MandantVollexportDaten.Datei("archiv/o", "v1", sha("anderer Inhalt".getBytes()),
                        "dateien/" + id + "/ORIGINAL-1.bin")));

        assertThatThrownBy(() -> schreiben(temp, daten(List.of(dokument), List.of()), ablage(inhalt)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Prüfsumme weicht ab");
    }

    @Test
    void fehlerDerAktuellenKonfigurationSchreibtKeinTeilZip(@TempDir Path temp) {
        MandantVollexportKonfiguration konfiguration = new MandantVollexportKonfiguration() {
            @Override
            public Version aktuell() {
                throw new IllegalStateException("Konfiguration nicht exportierbar");
            }

            @Override
            public void versionen(Versionsausgabe ausgabe) {
                throw new AssertionError("Historie darf nicht gelesen werden");
            }
        };
        ByteArrayOutputStream ziel = new ByteArrayOutputStream();
        MandantVollexportSchreiber schreiber = new MandantVollexportSchreiber(daten(List.of(), List.of()),
                ablage(Map.of()), (mandant, strom) -> { throw new AssertionError("Wissen darf nicht gelesen werden"); },
                konfiguration);

        assertThatThrownBy(() -> schreiber.schreiben(new MandantCode("vhf-gsk"), UUID.randomUUID(), temp, ziel))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Konfiguration nicht exportierbar");
        assertThat(ziel.size()).isZero();
    }

    @Test
    void ungueltigeZipPfadeWerdenAbgelehnt(@TempDir Path temp) {
        for (String pfad : List.of("../aussen.bin", "/absolut.bin", "dateien\\x.bin", "dateien/a b.bin")) {
            Map<String, byte[]> inhalt = Map.of("archiv/o", "x".getBytes());
            var dokument = new MandantVollexportDaten.Dokument(UUID.randomUUID(), "NEU", "BELEG", "{}",
                    List.of(new MandantVollexportDaten.Datei("archiv/o", "v1", sha("x".getBytes()), pfad)));

            assertThatThrownBy(() -> schreiben(temp, daten(List.of(dokument), List.of()), ablage(inhalt)))
                    .as(pfad).isInstanceOf(IllegalStateException.class).hasMessageContaining("Ungültiger ZIP-Pfad");
        }
    }

    private static MandantVollexportDaten.Datei datei(String schluessel, Map<String, byte[]> inhalt, String zipPfad) {
        return new MandantVollexportDaten.Datei(schluessel, "v1", sha(inhalt.get(schluessel)), zipPfad);
    }

    private static Path schreiben(Path temp, MandantVollexportDaten daten, AblagePort ablage) throws Exception {
        return schreiben(temp, daten, ablage, MandantVollexportKonfiguration.leer());
    }

    private static MandantVollexportKonfiguration konfiguration() {
        return new MandantVollexportKonfiguration() {
            @Override
            public Version aktuell() {
                return new Version(2, "{\"version\":2}");
            }

            @Override
            public void versionen(Versionsausgabe ausgabe) throws java.io.IOException {
                for (int nummer = 1; nummer <= 2; nummer++) {
                    int version = nummer;
                    ausgabe.schreiben(version, ziel -> ziel.write(
                            ("{\"version\":" + version + "}").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                }
            }
        };
    }

    private static Path schreiben(Path temp, MandantVollexportDaten daten, AblagePort ablage,
                                  MandantVollexportKonfiguration konfiguration) throws Exception {
        Path zipPfad = temp.resolve("export-" + UUID.randomUUID() + ".zip");
        try (OutputStream ziel = Files.newOutputStream(zipPfad)) {
            new MandantVollexportSchreiber(daten, ablage, (mandant, strom) -> {
                assertThat(mandant).isEqualTo(new MandantCode("vhf-gsk"));
                strom.write("Wissenspaket".getBytes());
            }, konfiguration).schreiben(new MandantCode("vhf-gsk"), UUID.randomUUID(), temp, ziel);
        }
        return zipPfad;
    }

    private static MandantVollexportDaten daten(List<MandantVollexportDaten.Dokument> dokumente,
                                                List<MandantVollexportDaten.Manifestdatei> manifeste) {
        return new MandantVollexportDaten() {
            @Override
            public List<Dokument> seite(Optional<UUID> nach, int anzahl) {
                return dokumente.stream().filter(d -> nach.isEmpty() || d.id().compareTo(nach.get()) > 0)
                        .limit(anzahl).toList();
            }

            @Override
            public List<Manifestdatei> manifeste() {
                return manifeste;
            }

            @Override
            public List<ProtokollZeile> zugriffProtokoll(Optional<Long> nach, int anzahl) {
                return nach.isEmpty() ? List.of(new ProtokollZeile(1,
                        ProtokollZeilenSerialisierung.jsonMitZusatz("zugriff_protokoll", zugriffszeile(),
                                Map.of("bearbeiter", "synthetic-user"))))
                        : List.of();
            }

            @Override
            public List<ProtokollZeile> benutzerVerzeichnis(Optional<Long> nach, int anzahl) {
                return nach.isEmpty()
                        ? List.of(new ProtokollZeile(1, "{\"id\":1,\"benutzer\":\"synthetic-user\"}"))
                        : List.of();
            }

            @Override
            public List<ProtokollBlattZeile> protokollBlaetter(Optional<ProtokollBlattMarke> nach, int anzahl) {
                return nach.isEmpty()
                        ? List.of(new ProtokollBlattZeile(new ProtokollBlattMarke("zugriff_protokoll", 1),
                                "{\"tabelle\":\"zugriff_protokoll\",\"zeile_id\":1,\"manifest_datum\":"
                                        + "\"2026-01-02\",\"sha256\":\""
                                        + ProtokollZeilenSerialisierung.sha256("zugriff_protokoll", zugriffszeile())
                                        + "\"}"))
                        : List.of();
            }
        };
    }

    private static Map<String, Object> zugriffszeile() {
        Map<String, Object> zeile = new java.util.LinkedHashMap<>();
        zeile.put("id", 1L);
        zeile.put("zeit", java.time.Instant.parse("2026-01-02T10:00:00Z"));
        zeile.put("benutzer", "synthetic-user");
        zeile.put("rolle", "INHABER");
        zeile.put("aktion", "ANZEIGEN");
        zeile.put("dokument_id", null);
        zeile.put("ip", "192.0.2.1");
        zeile.put("details", Map.of());
        return zeile;
    }

    private AblagePort ablage(Map<String, byte[]> inhalt) {
        return (AblagePort) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{AblagePort.class},
                (proxy, methode, argumente) -> {
                    if (!methode.getName().equals("sicherungsKopie")
                            && !methode.getName().equals("sicherungsManifestKopie")) {
                        throw new AssertionError("Unerwarteter Ablageaufruf: " + methode.getName());
                    }
                    byte[] daten = inhalt.get((String) argumente[1]);
                    if (methode.getName().equals("sicherungsManifestKopie")) {
                        assertThat(sha(daten)).isEqualTo(argumente[2]);
                        manifestKopien.add((String) argumente[1]);
                    }
                    ((OutputStream) argumente[3]).write(daten);
                    return new Kopie(sha(daten), daten.length);
                });
    }

    private static String text(ZipFile zip, String name) throws java.io.IOException {
        var eintrag = zip.getEntry(name);
        assertThat(eintrag).as(name).isNotNull();
        return new String(zip.getInputStream(eintrag).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String sha(byte[] daten) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(daten));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
