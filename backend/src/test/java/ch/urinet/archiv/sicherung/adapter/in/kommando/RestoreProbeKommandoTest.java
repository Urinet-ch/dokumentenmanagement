package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.ablage.adapter.out.AblageEinstellungen;
import ch.urinet.archiv.ablage.adapter.out.s3.BypassVerbot;
import ch.urinet.archiv.ablage.adapter.out.s3.S3Wiederherstellung;
import ch.urinet.archiv.ablage.domain.Sperrmodus;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Dateipruefung;
import ch.urinet.archiv.ablage.domain.SicherungsSperre;
import ch.urinet.archiv.ablage.domain.Sperrfrist;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.Versionsseite;
import ch.urinet.archiv.ablage.domain.Stufenregel;
import ch.urinet.archiv.dokument.application.DokumentPrueflaufPort;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestSchluessel;
import ch.urinet.archiv.sicherung.application.RestoreIndex;
import ch.urinet.archiv.sicherung.application.RestoreBucketNochGesperrt;
import ch.urinet.archiv.sicherung.application.OriginalSperren;
import ch.urinet.archiv.sicherung.application.Sperrpruefung;
import ch.urinet.archiv.sicherung.application.SperrpruefungDaten;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZiel;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielKeinZugriff;
import ch.urinet.archiv.sicherung.application.WiederherstellungsZielNichtGeeignet;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufProbe;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Zaehler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.head;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;

@Tag("spec-01")
class RestoreProbeKommandoTest {

    private static final List<String> sperrArgumente = new java.util.ArrayList<>();

    @Test
    @Tag("req-4.7")
    void stelltAlleArtefakteWiederHerUndFuehrtSperrpruefungVorPrueflaufAus(@TempDir Path temp) throws Exception {
        List<String> schritte = new ArrayList<>();
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
                assertThat(mandanten).containsExactly(new MandantCode("probe"));
                schritte.add("bucket-bereinigen");
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
                assertThat(mandanten).containsExactly(new MandantCode("probe"));
                schritte.add("bucket-leer");
            }

            @Override
            int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                           Optional<OriginalSperren> originalSperren) {
                assertThat(originalSperren).isPresent();
                schritte.add("restore");
                assertThat(argumente).contains("wiederherstellen", "--mandant", "probe", "--kappen");
                assertThat(argumente).containsSubsequence("--inventar", "--strom");
                aus.println("{\"versionen\":2,\"ueberzaehlig\":0,\"seitherGeloescht\":1,"
                        + "\"seitherGeloeschtArchiv\":1}");
                return 0;
            }
        };
        SperrpruefungKommando sperrpruefung =
                new SperrpruefungKommando(null, null, new ObjectMapper(), "", temp) {
                    @Override
                    int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                                   Optional<OriginalSperren> originalSperren) {
                        assertThat(originalSperren).isPresent();
                        schritte.add("sperren");
                        assertThat(argumente).containsExactly("sperren-pruefen", "--mandant", "probe", "--stichprobe", "0");
                        return 0;
                    }
                };
        PrueflaufProbe prueflauf =
                new PrueflaufProbe(null, null) {
                    @Override
                    public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                        assertThat(mandant).isEqualTo(new MandantCode("probe"));
                        schritte.add("prueflauf");
                        return new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false);
                    }
                };
        MandantRegister mandanten = mandanten();
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        ManifestSchluessel manifest = new ManifestSchluessel() {
            @Override
            public java.security.PrivateKey privat() {
                throw new AssertionError("Der Restore benötigt den privaten Konfigurationsschlüssel nicht.");
            }

            @Override
            public java.security.PublicKey oeffentlich() {
                return schluessel.getPublic();
            }
        };
        Path quelle = sammlungAnlegen(temp, schluessel);
        Files.writeString(quelle.resolve(".beginn"), "Sammelbeginn");
        Path artefakte = vorbereiten(temp, quelle, manifest, zaehlvergleich(true));
        try (var dateien = Files.list(artefakte)) {
            assertThat(dateien.map(pfad -> pfad.getFileName().toString()).toList())
                    .containsExactlyInAnyOrder("index", "wissenszaehler.tsv", hash(5), hash(6))
                    .doesNotContain(hash(1), hash(2), hash(3), hash(4));
        }
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, sperrpruefung, prueflauf, mandanten,
                new ObjectMapper(), null, zaehlvergleich(true), artefakte, Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(ausgabe), stream(fehler));

        assertThat(exit).isZero();
        assertThat(schritte).containsExactly("bucket-bereinigen", "bucket-leer", "restore", "sperren", "prueflauf");
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .contains("\"laufId\"", "\"zaehler\"", "\"abweichungen\":0",
                        "\"ueberzaehlig\":0,\"seitherGeloescht\":1,\"seitherGeloeschtArchiv\":1");
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void unvollstaendigeArtefaktsammlungBrichtVorDemBucketzugriffAb(@TempDir Path temp) throws Exception {
        int[] bucketZugriffe = {0};
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
                bucketZugriffe[0]++;
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
                bucketZugriffe[0]++;
            }
        };
        Path artefakte = artefakteAnlegen(temp, KeyPairGenerator.getInstance("Ed25519").generateKeyPair());
        Map<MandantCode, RestoreIndex.MandantArtefakte> index;
        try (var leser = Files.newBufferedReader(artefakte.resolve(RestoreProbeKommando.INDEX_DATEI))) {
            index = RestoreIndex.lesenBucket(leser);
        }
        Files.delete(artefakte.resolve(index.get(new MandantCode("probe")).bucket().getFirst()));
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, null, null, null, null,
                new ManifestSchluessel() {
                    @Override
                    public java.security.PrivateKey privat() {
                        throw new AssertionError();
                    }

                    @Override
                    public java.security.PublicKey oeffentlich() {
                        throw new AssertionError();
                    }
                }, null, artefakte, Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(bucketZugriffe[0]).isZero();
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .contains("Restore-Probe fehlgeschlagen: Phase «Artefaktliste prüfen», "
                        + "Artefaktliste abweichend (fehlend 1, überzählig 0).");
    }

    @Test
    @Tag("req-4.7")
    void aktiveMandantenMuessenImSicherungsindexEnthaltenSein(@TempDir Path temp) throws Exception {
        int[] bucketZugriffe = {0};
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
                bucketZugriffe[0]++;
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
                bucketZugriffe[0]++;
            }
        };
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Mandant weiterer = new Mandant(new MandantCode("anderer"), "Anderer", "anderer", "anderer", null, true);
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, null, null,
                mandanten(weiterer), new ObjectMapper(), manifestSchluessel(schluessel), zaehlvergleich(true),
                artefakteAnlegen(temp, schluessel), Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(bucketZugriffe[0]).isZero();
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .contains("Sicherungsindex enthält nicht alle aktiven Mandanten");
    }

    @Test
    void verweigertSammelbeginnMarkerAlsSymlink(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path quelle = sammlungAnlegen(temp, schluessel);
        Files.createSymbolicLink(quelle.resolve(".beginn"), quelle.resolve(hash(1)));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = vorbereitungsKommando(quelle, temp.resolve("bereitgestellt"),
                manifestSchluessel(schluessel),
                zaehlvergleich(true)).ausfuehren(List.of("vorbereiten"),
                stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .contains("Phase «Artefaktliste prüfen»", "IllegalArgumentException")
                .doesNotContain("Artefaktliste abweichend");
    }

    @Test
    void wiederholteVorbereitungErsetztDieVorherigeAuswahl(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Path quelle = sammlungAnlegen(temp, schluessel);
        Path ziel = temp.resolve("bereitgestellt");
        RestoreProbeKommando kommando = vorbereitungsKommando(quelle, ziel,
                manifestSchluessel(schluessel), zaehlvergleich(true));

        assertThat(kommando.ausfuehren(List.of("vorbereiten"),
                stream(new ByteArrayOutputStream()), stream(new ByteArrayOutputStream()))).isZero();
        Path veraltet = ziel.resolve("s3").resolve("veraltet");
        Files.writeString(veraltet, "veraltet");

        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        int exit = kommando.ausfuehren(List.of("vorbereiten"),
                stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isZero();
        assertThat(Files.exists(veraltet)).isFalse();
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void unbekannteDotdateiBleibtUeberzaehlig(@TempDir Path temp) throws Exception {
        Path artefakte = artefakteAnlegen(temp, KeyPairGenerator.getInstance("Ed25519").generateKeyPair());
        Files.writeString(artefakte.resolve(".x"), "fremd");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = pruefKommando(artefakte).ausfuehren(
                List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .contains("Artefaktliste abweichend (fehlend 0, überzählig 1).");
    }

    @Test
    void fehlerausgabeNenntPhaseOhneExceptionstext(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
                var fehler = new IllegalStateException("synthetische Geheiminformation");
                fehler.setStackTrace(new StackTraceElement[]{
                        new StackTraceElement("software.amazon.Client", "aufruf", "/sensitiver/pfad", 1),
                        new StackTraceElement("ch.urinet.archiv.TestOrt", "pruefen", "/sensitiver/pfad", 42),
                        new StackTraceElement("ch.urinet.archiv.Weiter", "aufruf", "/sensitiver/pfad", 43)
                });
                throw fehler;
            }
        };
        Path artefakte = artefakteAnlegen(temp, schluessel);
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, null, null, mandanten(),
                new ObjectMapper(), manifestSchluessel(schluessel), zaehlvergleich(true), artefakte,
                Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .isEqualTo("Restore-Probe fehlgeschlagen: Phase «Probe-Bucket prüfen», "
                        + "Fehlerklasse «IllegalStateException».\nRestore-Probe Ort: TestOrt.pruefen:42\n");
    }

    @Test
    void fehlenderZugriffWirdMitS3StatusDurchSicherungUndProbeGereicht(@TempDir Path temp) throws Exception {
        var builder = S3Exception.builder();
        builder.statusCode(403).message("vertrauliche Nachricht");
        var ursache = builder.build();
        WiederherstellungsZiel ziel = (WiederherstellungsZiel) Proxy.newProxyInstance(
                WiederherstellungsZiel.class.getClassLoader(), new Class<?>[]{WiederherstellungsZiel.class},
                (proxy, methode, args) -> {
                    if (methode.getName().equals("probeBereinigen")) {
                        return null;
                    }
                    if (methode.getName().equals("leer")) {
                        throw new WiederherstellungsZielKeinZugriff(ursache);
                    }
                    throw new AssertionError("Unerwarteter Zielzugriff");
                });
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper(), ziel, Clock.systemUTC());

        String ausgabe = bucketFehler(temp, sicherung);

        assertThat(ausgabe).contains("Fehlerklasse «WiederherstellungsZielKeinZugriff»",
                        "Restore-Probe S3: HTTP 403, Code «ohne»")
                .doesNotContain("vertrauliche Nachricht");
    }

    @Test
    void head403OhneBodyZeigtFehlerklasseUndStatusInDerProbe(@TempDir Path temp) throws Exception {
        WireMockServer server = new WireMockServer(options().dynamicPort().bindAddress("127.0.0.1"));
        server.start();
        try (S3Client s3 = S3Client.builder().endpointOverride(URI.create(server.baseUrl()))
                .region(Region.US_EAST_1).forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("id", "test")))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .overrideConfiguration(o -> o.addExecutionInterceptor(new BypassVerbot())
                        .retryStrategy(r -> r.maxAttempts(1))).build()) {
            String bucketPfad = "/" + new MandantCode("probe").bucket(Stufenregel.PRAEFIX_STUFE_P);
            server.stubFor(head(urlPathEqualTo(bucketPfad)).willReturn(aResponse().withStatus(403)));
            server.stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlPathEqualTo(bucketPfad))
                    .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/xml")
                            .withBody("<ListVersionsResult><IsTruncated>false</IsTruncated></ListVersionsResult>")));
            var einstellungen = new AblageEinstellungen(Stufenregel.PRAEFIX_STUFE_P, Optional.empty(), Sperrmodus.GOVERNANCE,
                    Optional.empty(), Duration.ofMinutes(5), temp);
            var ziel = new S3Wiederherstellung(s3, einstellungen, Optional.of("P"));
            var sicherung = new SicherungKommando(null, null, new ObjectMapper(), ziel, Clock.systemUTC());

            assertThat(bucketFehler(temp, sicherung))
                    .contains("Fehlerklasse «WiederherstellungsZielKeinZugriff»")
                    .containsPattern("Restore-Probe S3: HTTP 403, Code «(ohne|unbekannt)»")
                    .doesNotContain(bucketPfad, server.baseUrl());
        } finally {
            server.stop();
        }
    }

    @Test
    void s3FehlercodeWirdNurNachStrengerPruefungAusgegeben(@TempDir Path temp) throws Exception {
        for (String code : List.of("PermanentRedirect", "sensitive-info", "A".repeat(65), "")) {
            var builder = S3Exception.builder();
            builder.statusCode(301).awsErrorDetails(AwsErrorDetails.builder().errorCode(code)
                    .errorMessage("vertrauliche Nachricht").build());
            var ursache = builder.build();
            SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
                @Override
                void probeZieleBereinigen(List<MandantCode> mandanten) {
                }

                @Override
                public void probeZieleLeer(List<MandantCode> mandanten) {
                    throw ursache;
                }
            };
            String ausgabe = bucketFehler(Files.createDirectory(temp.resolve("fall" + code.length())), sicherung);
            assertThat(ausgabe).contains("Restore-Probe S3: HTTP 301, Code «"
                            + ("PermanentRedirect".equals(code) ? code : "unbekannt") + "»")
                    .doesNotContain("vertrauliche Nachricht", "sensitive-info", "A".repeat(65));
        }
    }

    private static String bucketFehler(Path temp, SicherungKommando sicherung) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, null, null, mandanten(),
                new ObjectMapper(), manifestSchluessel(schluessel), zaehlvergleich(true),
                artefakteAnlegen(temp, schluessel), Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(3);
        return fehler.toString(StandardCharsets.UTF_8);
    }

    @Test
    void ungeeigneteZieleWerdenOhneAusnahmetextOderOrtGemeldet(@TempDir Path temp) throws Exception {
        for (List<MandantCode> mandanten : List.of(List.of(new MandantCode("probe")),
                List.of(new MandantCode("probe"), new MandantCode("anderer")))) {
            SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
                @Override
                void probeZieleBereinigen(List<MandantCode> ignoriert) {
                    var fehler = new WiederherstellungsZielNichtGeeignet(mandanten);
                    fehler.initCause(new IllegalStateException("vertrauliche Nachricht"));
                    throw fehler;
                }
            };
            String ausgabe = bucketFehler(Files.createDirectory(temp.resolve("fall" + mandanten.size())), sicherung);
            assertThat(ausgabe).contains("Restore-Probe fehlgeschlagen: Phase «Probe-Bucket bereinigen», "
                            + "Fehlerklasse «WiederherstellungsZielNichtGeeignet».",
                    "Restore-Probe fehlgeschlagen: Mandant «probe»; Bucket, Versionierung und Object Lock prüfen.")
                    .doesNotContain("vertrauliche Nachricht", "Restore-Probe Ort:", "\tat ");
            if (mandanten.size() == 2) {
                assertThat(ausgabe).contains("Restore-Probe fehlgeschlagen: Mandant «anderer»;");
            } else {
                assertThat(ausgabe).doesNotContain("Mandant «anderer»");
            }
        }
    }

    @Test
    void verweigertRestoreAusserhalbStufePVorDemDateizugriff(@TempDir Path temp) {
        RestoreProbeKommando kommando = new RestoreProbeKommando(null, null, null, null, null, null, null,
                temp.resolve("nicht-vorhanden"), Optional.of("A"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).contains("nur in Stufe P");
    }

    @Test
    @Tag("req-4.7")
    void abweichendeWissenszahlMachtDieProbeRot(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
            }

            @Override
            int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                           Optional<OriginalSperren> originalSperren) {
                return 0;
            }
        };
        SperrpruefungKommando sperren = new SperrpruefungKommando(null, null, new ObjectMapper(), "", temp) {
            @Override
            int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                           Optional<OriginalSperren> originalSperren) {
                return 0;
            }
        };
        PrueflaufProbe prueflauf = new PrueflaufProbe(null, null) {
            @Override
            public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                return new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false);
            }
        };
        RestoreProbeKommando kommando = new RestoreProbeKommando(sicherung, sperren, prueflauf, mandanten(),
                new ObjectMapper(), manifestSchluessel(schluessel), zaehlvergleich(false),
                artefakteAnlegen(temp, schluessel), Optional.of("P"), Optional.of("A"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        assertThat(kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .isEqualTo("Restore-Probe fehlgeschlagen: Wissenszählvergleich abweichend.\n");
    }

    @Test
    void prueflaufMeldetAbweichungenUndPrueffehlerOhneKennungen(@TempDir Path temp) throws Exception {
        UUID laufId = UUID.randomUUID();
        Zaehler zaehler = new Zaehler(10, 0, 0, 0, 0, 4);
        for (boolean prueffehler : List.of(false, true)) {
            Path fall = Files.createDirectory(temp.resolve(Boolean.toString(prueffehler)));
            RestoreProbeKommando kommando = diagnoseKommando(fall,
                    new PrueflaufHandler.ErgebnisProbe(laufId, zaehler, prueffehler), 0, 0, "");
            ByteArrayOutputStream fehler = new ByteArrayOutputStream();

            int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

            assertThat(exit).isEqualTo(prueffehler ? 3 : 1);
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEqualTo(
                    "Restore-Probe fehlgeschlagen: Phase «Prüflauf ausführen», "
                            + (prueffehler ? "Prüffehler." : "Abweichungen 4.") + "\n");
        }
    }

    @Test
    void stummeTeilkommandosMeldenPhaseUndExitCode(@TempDir Path temp) throws Exception {
        for (boolean sperren : List.of(false, true)) {
            Path fall = Files.createDirectory(temp.resolve(Boolean.toString(sperren)));
            RestoreProbeKommando kommando = diagnoseKommando(fall, null, sperren ? 0 : 1, sperren ? 3 : 0, "");
            ByteArrayOutputStream fehler = new ByteArrayOutputStream();

            int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

            assertThat(exit).isEqualTo(sperren ? 3 : 1);
            assertThat(fehler.toString(StandardCharsets.UTF_8)).isEqualTo(
                    "Restore-Probe fehlgeschlagen: Phase «"
                            + (sperren ? "Sperren prüfen», Exit-Code 3." : "Bucket-Kette wiederherstellen», Exit-Code 1.")
                            + "\n");
        }
    }

    @Test
    void sperrabweichungAufStufeAIstNurMeldungUndDieProbeLaeuftWeiter(@TempDir Path temp) throws Exception {
        RestoreProbeKommando kommando = diagnoseKommando(temp,
                new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false), 0, 1, "");
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(ausgabe), stream(fehler));

        assertThat(exit).isZero();
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .contains("\"SPERRE_FEHLT\":2", "\"ORIGINAL_ZU_KURZ\":1", "\"laufId\"", "\"zaehler\"");
        // Stufe A: keine Löschprobe, sonst löscht sie ungesperrte Versionen vor dem Prüflauf.
        assertThat(sperrArgumente).containsSequence("--stichprobe", "0");
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void sperrprueffehlerAufStufeABrichtDieProbeAb(@TempDir Path temp) throws Exception {
        RestoreProbeKommando kommando = diagnoseKommando(temp, null, 0, 3, "");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .isEqualTo("Restore-Probe fehlgeschlagen: Phase «Sperren prüfen», Exit-Code 3.\n");
    }

    @Test
    void sperrabweichungAufStufeBBrichtMitBisherigerMeldungAb(@TempDir Path temp) throws Exception {
        RestoreProbeKommando kommando = diagnoseKommando(temp,
                new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false),
                0, 1, "", Optional.of("B"));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

        assertThat(exit).isEqualTo(1);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .isEqualTo("Restore-Probe fehlgeschlagen: Phase «Sperren prüfen», Exit-Code 1.\n");
        assertThat(sperrArgumente).doesNotContain("--stichprobe");
    }

    @Test
    @Tag("req-16.27")
    void originalsperreSteuertDasErgebnisDerRestoreProbe(@TempDir Path temp) throws Exception {
        LocalDate sperreBis = LocalDate.now(Sperrfrist.ZUERICH).plusYears(10);
        for (String stufe : List.of("A", "B")) {
            for (String fallart : List.of("fehlend", "eintag", "unterregel", "passend")) {
                Path fall = Files.createDirectory(temp.resolve(stufe + fallart));
                KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
                String key = "archiv/synthetisch";
                LocalDate gespeicherteSperre = fallart.equals("unterregel")
                        ? sperreBis.minusYears(5) : sperreBis;
                Instant originalBis = switch (fallart) {
                    case "eintag" -> Instant.now().plusSeconds(86400);
                    case "unterregel" -> gespeicherteSperre.atTime(12, 0)
                            .atZone(Sperrfrist.ZUERICH).toInstant();
                    default -> sperreBis.atTime(12, 0).atZone(Sperrfrist.ZUERICH).toInstant();
                };
                SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
                    @Override
                    void probeZieleBereinigen(List<MandantCode> mandanten) { }
                    @Override
                    public void probeZieleLeer(List<MandantCode> mandanten) { }
                    @Override
                    int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                                   Optional<OriginalSperren> originalSperren) {
                        originalSperren.orElseThrow().erfassen(key, "ziel",
                                fallart.equals("fehlend") ? Optional.empty()
                                        : Optional.of(new SicherungsSperre("GOVERNANCE", originalBis)));
                        return 0;
                    }
                };
                var dokument = new DokumentPrueflaufPort.Pruefdokument(UUID.randomUUID(), DokumentStatus.ARCHIVIERT,
                        Sperrvorgabe.unbefristet(), Optional.of(Instant.now()), Optional.of(gespeicherteSperre), List.of(
                        new DokumentPrueflaufPort.Datei(key, Optional.of("ziel"), Optional.of("hash"),
                                "original", 1, true)));
                SperrpruefungDaten daten = new SperrpruefungDaten() {
                    @Override
                    public List<DokumentPrueflaufPort.Pruefdokument> dokumente(MandantCode m, Optional<UUID> nach,
                                                                                int anzahl) {
                        return nach.isEmpty() ? List.of(dokument) : List.of();
                    }
                    @Override
                    public List<Pruefmanifest> manifeste(MandantCode m, Optional<LocalDate> nach, int anzahl) {
                        return List.of();
                    }
                    @Override
                    public java.util.Set<DokumentPrueflaufPort.Bekannt> bekannteDokumente(
                            MandantCode m, java.util.Collection<String> keys) {
                        return java.util.Set.of(new DokumentPrueflaufPort.Bekannt(key, "ziel"));
                    }
                    @Override
                    public java.util.Set<Version> bekannteManifeste(
                            MandantCode m, java.util.Collection<ch.urinet.archiv.ablage.domain.Objektversion> v) {
                        return java.util.Set.of();
                    }
                };
                Instant zielBis = Instant.now().plusSeconds(86000);
                AblagePort ablage = (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                        new Class<?>[]{AblagePort.class}, (proxy, methode, args) -> switch (methode.getName()) {
                            case "versionen" -> new Versionsseite(List.of(), Optional.empty());
                            case "pruefen" -> Optional.of(new Dateipruefung("hash", 1, Optional.of(zielBis)));
                            case "sicherungsSperre" -> Optional.of(new SicherungsSperre("GOVERNANCE", zielBis));
                            case "loeschprobe" -> false;
                            default -> throw new AssertionError(methode.getName());
                        });
                SperrpruefungKommando sperren = new SperrpruefungKommando(new Sperrpruefung(ablage, daten),
                        mandanten(), new ObjectMapper(), Stufenregel.PRAEFIX_STUFE_P, fall) {
                    @Override
                    int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                                   Optional<OriginalSperren> originalSperren) {
                        sperrArgumente.clear();
                        sperrArgumente.addAll(argumente);
                        return super.ausfuehren(argumente, aus, fehler, originalSperren);
                    }
                };
                PrueflaufProbe prueflauf = new PrueflaufProbe(null, null) {
                    @Override
                    public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                        return new PrueflaufHandler.ErgebnisProbe(UUID.randomUUID(), Zaehler.NULL, false);
                    }
                };
                var kommando = new RestoreProbeKommando(sicherung, sperren, prueflauf, mandanten(),
                        new ObjectMapper(), manifestSchluessel(schluessel), zaehlvergleich(true),
                        artefakteAnlegen(fall, schluessel), Optional.of("P"), Optional.of(stufe));
                ByteArrayOutputStream aus = new ByteArrayOutputStream();
                ByteArrayOutputStream fehler = new ByteArrayOutputStream();
                assertThat(kommando.ausfuehren(List.of(), stream(aus), stream(fehler)))
                        .isEqualTo(!fallart.equals("passend") && stufe.equals("B") ? 1 : 0);
                assertThat(aus.toString(StandardCharsets.UTF_8))
                        .contains("\"ORIGINAL_OHNE_SPERRE\":" + (fallart.equals("fehlend") ? 1 : 0))
                        .contains("\"ORIGINAL_ZU_KURZ\":"
                                + (fallart.equals("eintag") || fallart.equals("unterregel") ? 1 : 0))
                        .doesNotContain(key);
                if (stufe.equals("A")) {
                    assertThat(sperrArgumente).containsSequence("--stichprobe", "0");
                }
            }
        }
    }

    @Test
    void fehlendeOderUngueltigeQuellstufeBrichtMitBisherigerMeldungsformAb(@TempDir Path temp) {
        for (Optional<String> quellstufe : List.<Optional<String>>of(
                Optional.empty(), Optional.of("P"), Optional.of("a"))) {
            RestoreProbeKommando kommando = new RestoreProbeKommando(null, null, null, null, null,
                    null, null, temp.resolve("nicht-vorhanden"), Optional.of("P"), quellstufe);
            ByteArrayOutputStream fehler = new ByteArrayOutputStream();

            int exit = kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler));

            assertThat(exit).isEqualTo(3);
            assertThat(fehler.toString(StandardCharsets.UTF_8))
                    .isEqualTo("Restore-Probe fehlgeschlagen: Phase «Quellstufe prüfen», Exit-Code 3.\n");
        }
    }

    @Test
    void vorhandeneFehlermeldungDesTeilkommandosBleibtErhalten(@TempDir Path temp) throws Exception {
        RestoreProbeKommando kommando = diagnoseKommando(temp, null, 3, 0, "Wiederherstellung fehlgeschlagen.");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        assertThat(kommando.ausfuehren(List.of(), stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEqualTo("Wiederherstellung fehlgeschlagen.\n");
    }

    @Test
    void nichtSchreibbareAusgabeDesTeilkommandosWirdGemeldet(@TempDir Path temp) throws Exception {
        RestoreProbeKommando kommando = diagnoseKommando(temp, null, 0, 0, "");
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        PrintStream aus = new PrintStream(new java.io.OutputStream() {
            @Override
            public void write(int b) throws java.io.IOException {
                throw new java.io.IOException();
            }
        });

        assertThat(kommando.ausfuehren(List.of(), aus, stream(fehler))).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEqualTo(
                "Restore-Probe fehlgeschlagen: Phase «Bucket-Kette wiederherstellen», Ausgabe nicht schreibbar.\n");
    }

    private static RestoreProbeKommando diagnoseKommando(Path temp, PrueflaufHandler.ErgebnisProbe ergebnis,
                                                        int restoreExit, int sperrenExit, String meldung)
            throws Exception {
        return diagnoseKommando(temp, ergebnis, restoreExit, sperrenExit, meldung, Optional.of("A"));
    }

    private static RestoreProbeKommando diagnoseKommando(Path temp, PrueflaufHandler.ErgebnisProbe ergebnis,
                                                        int restoreExit, int sperrenExit, String meldung,
                                                        Optional<String> quellstufe)
            throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
            }

            @Override
            public void probeZieleLeer(List<MandantCode> mandanten) {
            }

            @Override
            int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                           Optional<OriginalSperren> originalSperren) {
                aus.println("Synthetische Ausgabe");
                if (!meldung.isEmpty()) {
                    fehler.println(meldung);
                }
                return restoreExit;
            }
        };
        SperrpruefungKommando sperren = new SperrpruefungKommando(null, null, new ObjectMapper(), "", temp) {
            @Override
            int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler,
                           Optional<OriginalSperren> originalSperren) {
                sperrArgumente.clear();
                sperrArgumente.addAll(argumente);
                if (sperrenExit == 1) {
                    aus.println("{\"zaehler\":{\"SPERRE_FEHLT\":2,\"LOESCHEN_MOEGLICH\":1,"
                            + "\"ORIGINAL_ZU_KURZ\":1}}");
                }
                return sperrenExit;
            }
        };
        PrueflaufProbe prueflauf = new PrueflaufProbe(null, null) {
            @Override
            public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
                return ergebnis;
            }
        };
        return new RestoreProbeKommando(sicherung, sperren, prueflauf, mandanten(), new ObjectMapper(),
                manifestSchluessel(schluessel), zaehlvergleich(true), artefakteAnlegen(temp, schluessel),
                Optional.of("P"), quellstufe);
    }

    @Test
    void gesperrteVersionMeldetNurAnzahlUndDatum(@TempDir Path temp) throws Exception {
        SicherungKommando sicherung = new SicherungKommando(null, null, new ObjectMapper()) {
            @Override
            void probeZieleBereinigen(List<MandantCode> mandanten) {
                throw new RestoreBucketNochGesperrt(2, Instant.parse("2026-12-05T21:00:00Z"));
            }
        };
        assertThat(bucketFehler(temp, sicherung))
                .contains("Phase «Probe-Bucket bereinigen», Fehlerklasse «RestoreBucketNochGesperrt»",
                        "Restore-Probe Bereinigung: 2 Versionen gesperrt bis 2026-12-05T21:00:00Z");
    }

    @Test
    @Tag("req-4.7")
    void alteSicherungOhneWissenszaehlerIstNichtGruen(@TempDir Path temp) throws Exception {
        KeyPair schluessel = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        RestoreProbeKommando kommando = vorbereitungsKommando(sammlungAnlegen(temp, schluessel),
                temp.resolve("bereitgestellt"), manifestSchluessel(schluessel), new Wissenszaehlvergleich(null));
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        assertThat(kommando.ausfuehren(List.of("vorbereiten"),
                stream(new ByteArrayOutputStream()), stream(fehler))).isEqualTo(3);
        assertThat(fehler.toString(StandardCharsets.UTF_8))
                .contains("Restore-Vorbereitung fehlgeschlagen: Phase «Wissenszähler lesen»");
    }

    private static RestoreProbeKommando pruefKommando(Path artefakte) {
        return new RestoreProbeKommando(null, null, null, null, null, null, null, artefakte,
                Optional.of("P"), Optional.of("A"));
    }

    private static Wissenszaehlvergleich zaehlvergleich(boolean stimmt) {
        return new Wissenszaehlvergleich(null) {
            @Override
            Map<MandantCode, Wissenszaehler.Anzahl> soll(Path realm, java.util.Set<MandantCode> mandanten) {
                return Map.of(new MandantCode("probe"), new Wissenszaehler.Anzahl(2, 3));
            }

            @Override
            boolean stimmt(MandantCode mandant, Wissenszaehler.Anzahl soll) {
                return stimmt;
            }
        };
    }

    private static ManifestSchluessel manifestSchluessel(KeyPair schluessel) {
        return new ManifestSchluessel() {
            @Override
            public java.security.PrivateKey privat() {
                throw new AssertionError("Der Restore benötigt den privaten Konfigurationsschlüssel nicht.");
            }

            @Override
            public java.security.PublicKey oeffentlich() {
                return schluessel.getPublic();
            }
        };
    }

    private static Path artefakteAnlegen(Path temp, KeyPair schluessel) throws Exception {
        return vorbereiten(temp, sammlungAnlegen(temp, schluessel), manifestSchluessel(schluessel),
                zaehlvergleich(true));
    }

    private static Path vorbereiten(Path temp, Path quelle, ManifestSchluessel manifest,
                                    Wissenszaehlvergleich zaehlvergleich) {
        Path ziel = temp.resolve("bereitgestellt");
        RestoreProbeKommando kommando = vorbereitungsKommando(quelle, ziel, manifest, zaehlvergleich);
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(List.of("vorbereiten"),
                stream(new ByteArrayOutputStream()), stream(fehler)))
                .as(fehler.toString(StandardCharsets.UTF_8)).isZero();
        return ziel.resolve("s3");
    }

    private static RestoreProbeKommando vorbereitungsKommando(Path quelle, Path ziel,
                                                               ManifestSchluessel manifest,
                                                               Wissenszaehlvergleich zaehlvergleich) {
        return new RestoreProbeKommando(null, null, null, null, new ObjectMapper(), manifest, zaehlvergleich,
                quelle, ziel, Optional.of("P"), Optional.of("A"));
    }

    private static Path sammlungAnlegen(Path temp, KeyPair schluessel) throws Exception {
        Path artefakte = Files.createDirectory(temp.resolve("restore"));
        Map<String, String> dateien = Map.of(
                "db\t-\t-", hash(1),
                "keycloak\t-\t-", hash(2),
                "realm\t-\t-", hash(3),
                "schluessel\t-\t-", hash(4),
                "inventar\tprobe\t-", hash(5),
                "bucket\tprobe\t0", hash(6));
        StringBuilder index = new StringBuilder();
        dateien.forEach((zeile, dateiname) -> {
            index.append(zeile).append('\t').append(dateiname).append('\n');
            try {
                String inhalt = zeile.startsWith("schluessel\t")
                    ? "-----BEGIN " + "PRIVATE KEY-----\n"
                        + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(schluessel.getPrivate().getEncoded())
                    + "\n-----END " + "PRIVATE KEY-----\n"
                        : "synthetisches Artefakt";
                Files.writeString(artefakte.resolve(dateiname), inhalt, StandardCharsets.US_ASCII);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        Files.writeString(artefakte.resolve(RestoreProbeKommando.INDEX_DATEI), index, StandardCharsets.UTF_8);
        return artefakte;
    }

    private static String hash(int wert) {
        return "%064x".formatted(wert);
    }

    private static MandantRegister mandanten() {
        return mandanten(new Mandant[0]);
    }

    private static MandantRegister mandanten(Mandant... zusaetzlicheMandanten) {
        return (MandantRegister) Proxy.newProxyInstance(MandantRegister.class.getClassLoader(),
                new Class<?>[]{MandantRegister.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("aktive")) {
                        List<Mandant> aktive = new ArrayList<>();
                        aktive.add(new Mandant(new MandantCode("probe"), "Probe", "probe", "probe", null, true));
                        aktive.addAll(List.of(zusaetzlicheMandanten));
                        return List.copyOf(aktive);
                    }
                    throw new AssertionError("Unerwarteter Registerzugriff");
                });
    }

    private static PrintStream stream(ByteArrayOutputStream aus) {
        return new PrintStream(aus, true, StandardCharsets.UTF_8);
    }
}
