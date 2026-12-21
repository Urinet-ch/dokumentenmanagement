package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.protokoll.application.ZeitstempelPort;
import ch.urinet.archiv.protokoll.domain.ManifestFenster;
import ch.urinet.archiv.protokoll.domain.ManifestInhalt;
import ch.urinet.archiv.protokoll.domain.ManifestSignatur;
import ch.urinet.archiv.protokoll.domain.Pruefdaten;
import ch.urinet.archiv.protokoll.domain.Sha256;
import ch.urinet.archiv.protokoll.domain.Stempel;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Status;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class SicherungsregisterAbgleichDateienTest {
    private static final MandantCode MANDANT = new MandantCode("synthetisch");
    private static final LocalDate DATUM = LocalDate.of(2026, 1, 2);
    private static final Instant BIS = ManifestFenster.bis(DATUM);
    private static final Instant ERSTELLT = Instant.parse("2026-01-02T10:00:00Z");
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void gleichtZweiSynthetischeLaeufeMitOfflineGeprueftemManifestAb(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path pruefordner = pruefordnerAnlegen(temp, schluessel);
        var kommando = kommando(schluessel, true, "P");
        var ausgabe = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of("register-abgleichen", pruefordner.toString(),
                "lauf-auswahl", "lauf-spaeter"), stream(ausgabe), stream(fehler));

        assertThat(exit).isZero();
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .contains("\"status\":\"UEBEREINSTIMMUNG\"", "\"laeufe\":2", "\"geprueft\":6")
                .doesNotContain("sha256", "hash");
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void weistUeberzaehligesChiffratZurueckOhneHashausgabe(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path pruefordner = pruefordnerAnlegen(temp, schluessel);
        Files.writeString(pruefordner.resolve("laeufe/lauf-auswahl/zusaetzlich.age"), "synthetisch");
        var ausgabe = new ByteArrayOutputStream();

        int exit = kommando(schluessel, true, "P").ausfuehren(List.of("register-abgleichen",
                pruefordner.toString(), "lauf-auswahl", "lauf-spaeter"), stream(ausgabe),
                stream(new ByteArrayOutputStream()));

        assertThat(exit).isEqualTo(Status.UEBERZAEHLIG.exitCode());
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .contains("\"status\":\"UEBERZAEHLIG\"")
                .doesNotContain("sha256", "hash");
    }

    @Test
    void verweigertAufrufOhneIsoliertePruefumgebungVorDateizugriff() {
        var ausgabe = new ByteArrayOutputStream();
        var kommando = new SicherungsregisterAbgleichKommando(null, json, Optional.of("P"), false);

        int exit = kommando.ausfuehren(List.of("register-abgleichen", "/nicht-vorhanden",
                "lauf-auswahl", "lauf-spaeter"), stream(ausgabe), stream(new ByteArrayOutputStream()));

        assertThat(exit).isEqualTo(Status.PRUEFUMGEBUNG_NICHT_ISOLIERT.exitCode());
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .contains("\"status\":\"PRUEFUMGEBUNG_NICHT_ISOLIERT\"");
    }

    @Test
    void verweigertAuchIsolationsmarkierungAusserhalbStufeP() {
        var ausgabe = new ByteArrayOutputStream();
        var kommando = new SicherungsregisterAbgleichKommando(null, json, Optional.of("A"), true);

        int exit = kommando.ausfuehren(List.of("register-abgleichen", "/nicht-vorhanden",
                "lauf-auswahl", "lauf-spaeter"), stream(ausgabe), stream(new ByteArrayOutputStream()));

        assertThat(exit).isEqualTo(Status.PRUEFUMGEBUNG_NICHT_ISOLIERT.exitCode());
    }

    private SicherungsregisterAbgleichKommando kommando(KeyPair schluessel, boolean isoliert, String stufe) {
        ManifestSchluessel manifest = new ManifestSchluessel() {
            @Override
            public java.security.PrivateKey privat() {
                return schluessel.getPrivate();
            }

            @Override
            public java.security.PublicKey oeffentlich() {
                return schluessel.getPublic();
            }
        };
        ZeitstempelPort zeitstempel = new ZeitstempelPort() {
            @Override
            public List<String> dienste() {
                return List.of("test");
            }

            @Override
            public Stempel stempeln(String dienst, byte[] imprint) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Stempel pruefen(String dienst, byte[] tsr, byte[] imprint) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Pruefdaten pruefdaten(String dienst, Stempel stempel) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Instant pruefenAbgelegt(String dienst, byte[] tsr, byte[] imprint, String kettePem,
                                           Pruefdaten pruefdaten) {
                return BIS;
            }
        };
        var dateien = new SicherungsregisterAbgleichDateien(manifest, json, zeitstempel);
        return new SicherungsregisterAbgleichKommando(dateien, json, Optional.of(stufe), isoliert);
    }

    private Path pruefordnerAnlegen(Path temp, KeyPair schluessel) throws Exception {
        Path wurzel = Files.createDirectory(temp.resolve("pruefordner"));
        Path laeufe = Files.createDirectory(wurzel.resolve("laeufe"));
        Path manifeste = Files.createDirectory(wurzel.resolve("manifeste"));
        Path mandant = Files.createDirectory(manifeste.resolve(MANDANT.wert()));
        List<String> targetHashes = new ArrayList<>();
        List<byte[]> targetDaten = new ArrayList<>();
        List<String> targetIndex = new ArrayList<>();
        int number = 1;
        for (SicherungsArt art : SicherungsArt.values()) {
            if (art.mandantPflicht()) {
                String hash = hash("auswahl-" + number);
                targetIndex.add(art.code() + "\t" + MANDANT.wert() + "\t"
                        + (art == SicherungsArt.INVENTAR ? "-" : "0") + "\t" + hash);
                targetHashes.add(hash);
                targetDaten.add(bytes("auswahl-" + number));
                number++;
            } else {
                String hash = hash("auswahl-" + number);
                targetIndex.add(art.code() + "\t-\t-\t" + hash);
                targetHashes.add(hash);
                targetDaten.add(bytes("auswahl-" + number));
                number++;
            }
        }
        String targetIndexText = String.join("\n", targetIndex) + "\n";
        String sourceDbHash = hash("spaeter-db");
        List<String> sourceIndex = new ArrayList<>(targetIndex);
        sourceIndex.set(0, "db\t-\t-\t" + sourceDbHash);
        List<byte[]> sourceDaten = new ArrayList<>(targetDaten);
        sourceDaten.set(0, bytes("spaeter-db"));
        Files.writeString(wurzel.resolve("index"), targetIndexText);
        Files.createDirectory(laeufe.resolve("lauf-auswahl"));
        Files.createDirectory(laeufe.resolve("lauf-spaeter"));
        laufAnlegen(laeufe.resolve("lauf-auswahl"), "lauf-auswahl", targetIndex, targetDaten);
        laufAnlegen(laeufe.resolve("lauf-spaeter"), "lauf-spaeter", sourceIndex, sourceDaten);

        List<String> register = new ArrayList<>(List.of(SicherungsregisterAbgleichDateien.REGISTER_KOPF));
        for (int i = 0; i < targetIndex.size(); i++) {
            String[] felder = targetIndex.get(i).split("\t");
            register.add(felder[0] + "\t" + felder[1] + "\t" + felder[3] + "\t" + ERSTELLT);
        }
        register.add("db\t-\t" + sourceDbHash + "\t" + ERSTELLT.plusSeconds(60));
        Files.writeString(wurzel.resolve(SicherungsregisterAbgleichDateien.REGISTER),
                String.join("\n", register) + "\n");
        manifestAnlegen(mandant, targetHashes, sourceDbHash, schluessel);
        return wurzel;
    }

    private void laufAnlegen(Path ordner, String id, List<String> index, List<byte[]> daten) throws Exception {
        List<String> summen = new ArrayList<>();
        List<String> zeilen = new ArrayList<>();
        for (int i = 0; i < index.size(); i++) {
            String hash = index.get(i).substring(index.get(i).lastIndexOf('\t') + 1);
            String name = "artefakt-" + i + ".age";
            byte[] inhalt = daten.get(i);
            Files.write(ordner.resolve(name), inhalt);
            summen.add(hash(inhalt) + "  " + name);
            zeilen.add(index.get(i));
        }
        Files.writeString(ordner.resolve(SicherungsregisterAbgleichDateien.FERTIG), "fertig\n");
        Files.writeString(ordner.resolve(SicherungsregisterAbgleichDateien.LAUF_MANIFEST),
                "urinet-probe-lauf-v1\t" + id + "\n" + String.join("\n", zeilen) + "\n");
        Files.writeString(ordner.resolve(SicherungsregisterAbgleichDateien.SUMMEN), String.join("\n", summen) + "\n");
    }

    private void manifestAnlegen(Path mandant, List<String> hashes, String sourceDbHash,
                                 KeyPair schluessel) throws Exception {
        List<String> sicherungen = new ArrayList<>(hashes);
        sicherungen.add(sourceDbHash);
        ManifestInhalt inhalt = new ManifestInhalt(MANDANT.wert(), DATUM, null, BIS, null, null,
                List.of(), new TreeMap<>(), sicherungen);
        byte[] manifest = inhalt.kanonisch();
        byte[] signatur = ManifestSignatur.signieren(schluessel.getPrivate(), manifest);
        Path dateipraefix = mandant.resolve(DATUM.toString());
        Files.write(dateipraefix.resolveSibling(dateipraefix.getFileName() + ".json"), manifest);
        Files.write(dateipraefix.resolveSibling(dateipraefix.getFileName() + ".sig"), signatur);
        Files.write(dateipraefix.resolveSibling(dateipraefix.getFileName() + ".test.tsr"), bytes("tsr"));
        Files.write(dateipraefix.resolveSibling(dateipraefix.getFileName() + ".test.kette.pem"), bytes("chain"));
        Files.write(dateipraefix.resolveSibling(dateipraefix.getFileName() + ".test.ocsp.der"), bytes("ocsp"));
    }

    private static String hash(String inhalt) {
        return hash(bytes(inhalt));
    }

    private static String hash(byte[] inhalt) {
        return HexFormat.of().formatHex(Sha256.von(inhalt));
    }

    private static byte[] bytes(String inhalt) {
        return inhalt.getBytes(StandardCharsets.UTF_8);
    }

    private static PrintStream stream(ByteArrayOutputStream output) {
        return new PrintStream(output, true, StandardCharsets.UTF_8);
    }
}
