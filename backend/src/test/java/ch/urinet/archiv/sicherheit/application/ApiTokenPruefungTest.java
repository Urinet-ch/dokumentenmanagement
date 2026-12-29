package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.adapter.out.kennzahlen.MicrometerUnbekannteSchluesselIdMeldung;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.HmacGeheimnisHasher;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Prüfung eines API-Tokens mit einem In-Memory-Register (Req 2.5). */
@Tag("spec-01")
@Tag("req-2.5")
class ApiTokenPruefungTest {

    private static final Instant START = Instant.parse("2026-11-10T08:00:00Z");
    private static final PruefCacheSignierer SIGNIERER =
            geheimnis -> geheimnis.getBytes(StandardCharsets.UTF_8);

    private final SecureRandom zufall = new SecureRandom();
    private final ZaehlenderHasher hasher = new ZaehlenderHasher();
    private final FakeRegister register = new FakeRegister();
    private final StellbareUhr uhr = new StellbareUhr();
    private final List<ZugriffEintrag> pruefungsEintraege = new ArrayList<>();
    private final InMemoryZugriffProtokoll protokollAdapter =
            new InMemoryZugriffProtokoll(pruefungsEintraege::add);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final UnbekannteSchluesselIdMeldung unbekannteIdMeldung =
            new MicrometerUnbekannteSchluesselIdMeldung(registry);
    private final SchluesselEreignisProtokoll ereignisProtokoll =
            new SchluesselEreignisProtokoll(protokollAdapter,
                    new SchluesselEreignisSchreiber(protokollAdapter),
                    SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), uhr);
    private final ApiTokenPruefung pruefung = new ApiTokenPruefung(register, hasher, uhr,
            new HashSperre(2, Duration.ofMillis(200)), new ApiTokenPruefGrenzen(
            new ApiTokenPruefGrenzen.Einstellung(100, 100, 100), uhr), Duration.ofMinutes(5), SIGNIERER,
            ereignisProtokoll, unbekannteIdMeldung);

    private SchluesselEreignisProtokoll keineEreignisse() {
        return SchluesselEreignisProtokollTesthelfer.mitProtokoll(new InMemoryZugriffProtokoll(eintrag -> { }));
    }

    @Test
    void fehlgeschlagenePruefungBleibtBeiProtokollfehlerAbgelehnt() {
        ApiToken gueltig = register.anlegen(ApiToken.neu(zufall), true);
        ApiToken anderes = ApiToken.neu(zufall);
        ApiToken falsch = ApiToken.lesen(anderes.text().replace(anderes.id(), gueltig.id())).orElseThrow();
        InMemoryZugriffProtokoll nichtVerfuegbar = new InMemoryZugriffProtokoll(eintrag -> {
            throw new IllegalStateException("Protokoll nicht verfügbar");
        });
        SchluesselEreignisProtokoll ereignisse = new SchluesselEreignisProtokoll(nichtVerfuegbar,
                new SchluesselEreignisSchreiber(nichtVerfuegbar),
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), uhr);
        ApiTokenPruefung pruefungMitFehler = new ApiTokenPruefung(register, hasher, uhr,
                new HashSperre(2, Duration.ofMillis(200)), new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(100, 100, 100), uhr), Duration.ofMinutes(5), SIGNIERER,
                ereignisse, unbekannteIdMeldung);

        assertThat(pruefungMitFehler.pruefen(falsch)).isEmpty();
    }

    @Test
    @Tag("req-10.7")
    void unbekannteIdVergleichtTrotzdemEinmalGegenDieAttrappe() {
        ApiToken unbekannt = ApiToken.neu(zufall);

        assertThat(pruefung.pruefen(unbekannt)).isEmpty();
        assertThat(pruefung.pruefen(ApiToken.neu(zufall))).isEmpty();

        // Unbekannte IDs folgen demselben Prüfpfad wie bekannte.
        assertThat(hasher.vergleiche).isEqualTo(2);
        assertThat(hasher.gepruefteHashes).allMatch(h -> h.startsWith("hash:"));
        assertThat(registry.get("archiv.schluessel.pruefung.unbekannt").counter().count()).isEqualTo(2);
        assertThat(registry.get("archiv.schluessel.pruefung.unbekannt").counter().getId().getTags()).isEmpty();
    }

    @Test
    @Tag("req-10.7")
    void falschesGeheimnisWirdMitKontrolliertemGrundProtokolliert() {
        ApiToken gueltig = register.anlegen(ApiToken.neu(zufall), true);
        ApiToken anderes = ApiToken.neu(zufall);
        ApiToken falsch = ApiToken.lesen(anderes.text().replace(anderes.id(), gueltig.id())).orElseThrow();

        String quelle = java.net.InetAddress.getLoopbackAddress().getHostAddress();
        assertThat(pruefung.pruefen(falsch, Optional.of(quelle))).isEmpty();
        assertThat(pruefungsEintraege).extracting(e -> e.details().grund())
                .containsExactly("GEHEIMNIS_UNGUELTIG");
        assertThat(pruefungsEintraege).extracting(e -> e.details().tokenId()).containsExactly(gueltig.id());
        assertThat(pruefungsEintraege).extracting(ZugriffEintrag::ip)
                .containsExactly(Optional.of(IpAdresse.aus(quelle).orElseThrow().gekuerzt()));
    }

    @Test
    void attrappeEntstehtEinmalUndVorDerErstenAnfrage() {
        String attrappe = pruefung.attrappeBerechnen();

        pruefung.pruefen(ApiToken.neu(zufall));
        pruefung.pruefen(ApiToken.neu(zufall));

        assertThat(hasher.hashes).isEqualTo(1);
        assertThat(hasher.gepruefteHashes).containsOnly(attrappe);
    }

    @Test
    void ueberlastetePruefungWirdAbgewiesen() throws Exception {
        CountDownLatch drin = new CountDownLatch(1);
        CountDownLatch los = new CountDownLatch(1);
        hasher.bremse = () -> {
            drin.countDown();
            warten(los);
        };
        ApiTokenPruefung eng = new ApiTokenPruefung(register, hasher, uhr,
                new HashSperre(1, Duration.ofMillis(50)), SIGNIERER, keineEreignisse(), unbekannteIdMeldung);
        ApiToken bekannt = register.anlegen(ApiToken.neu(zufall), true);
        CompletableFuture<Optional<ApiClient>> erste = CompletableFuture.supplyAsync(() -> eng.pruefen(bekannt));
        assertThat(drin.await(5, TimeUnit.SECONDS)).isTrue();

        // Die Attrappe nimmt denselben Prüfpfad.
        assertThatThrownBy(() -> eng.pruefen(ApiToken.neu(zufall))).isInstanceOfSatisfying(FachFehler.class,
                f -> assertThat(f.code()).isEqualTo(Fehlercode.UEBERLASTET));
        assertThat(hasher.vergleiche).isEqualTo(1);

        los.countDown();
        assertThat(erste.get(5, TimeUnit.SECONDS)).isPresent();
        hasher.bremse = () -> { };
        assertThat(eng.pruefen(bekannt)).as("Platz wieder frei").isPresent();
    }

    @Test
    void anlegenTeiltDiePlaetzeMitDerPruefung() throws Exception {
        CountDownLatch drin = new CountDownLatch(1);
        CountDownLatch los = new CountDownLatch(1);
        hasher.bremse = () -> {
            drin.countDown();
            warten(los);
        };
        HashSperre sperre = new HashSperre(1, Duration.ofMillis(50));
        ApiTokenPruefung eng = new ApiTokenPruefung(register, hasher, uhr, sperre, SIGNIERER, keineEreignisse(),
                unbekannteIdMeldung);
        ApiTokenVerwaltung verwaltung = new ApiTokenVerwaltung(register, hasher,
                code -> Optional.of("m_" + code.wert()), sperre, new BenutzerVerzeichnisPflege(null), Clock.systemUTC(),
                keineEreignisse(), (client, benutzer, zeit) -> { });
        ApiToken bekannt = register.anlegen(ApiToken.neu(zufall), true);
        CompletableFuture<Optional<ApiClient>> erste = CompletableFuture.supplyAsync(() -> eng.pruefen(bekannt));
        assertThat(drin.await(5, TimeUnit.SECONDS)).isTrue();

        // Das Anlegen teilt die begrenzten Plätze mit der Prüfung.
        assertThatThrownBy(() -> verwaltung.erstellen("urinet", "Probe", "import"))
                .isInstanceOfSatisfying(FachFehler.class, f -> assertThat(f.code()).isEqualTo(Fehlercode.UEBERLASTET));
        assertThat(hasher.hashes).isZero();

        los.countDown();
        assertThat(erste.get(5, TimeUnit.SECONDS)).isPresent();
    }

    @Test
    void ungueltigeEinstellungenBrechenDenStartAb() {
        assertThatThrownBy(() -> new HashSperre(0, Duration.ofMillis(200)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("parallele-pruefungen");
        assertThatThrownBy(() -> new HashSperre(2, Duration.ofMillis(-1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("wartezeit");
        // Die Obergrenze bleibt auch bei fehlerhafter Konfiguration wirksam.
        assertThatThrownBy(() -> new HashSperre(HashSperre.MAX_PLAETZE + 1, Duration.ofMillis(200)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("parallele-pruefungen");
        assertThatCode(() -> new HashSperre(HashSperre.MAX_PLAETZE, Duration.ofMillis(200))).doesNotThrowAnyException();
    }

    @Test
    void wartezeitNullHeisstNichtWarten() throws Exception {
        HashSperre sperre = new HashSperre(1, Duration.ZERO);
        CountDownLatch drin = new CountDownLatch(1);
        CountDownLatch los = new CountDownLatch(1);
        CompletableFuture<Boolean> erste = CompletableFuture.supplyAsync(() -> sperre.ausfuehren(() -> {
            drin.countDown();
            warten(los);
            return true;
        }));
        assertThat(drin.await(5, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> sperre.ausfuehren(() -> true)).isInstanceOfSatisfying(FachFehler.class,
                f -> assertThat(f.code()).isEqualTo(Fehlercode.UEBERLASTET));

        los.countDown();
        assertThat(erste.get(5, TimeUnit.SECONDS)).isTrue();
        assertThat(sperre.ausfuehren(() -> true)).as("Platz wieder frei").isTrue();
    }

    @Test
    void passendesTokenErgibtDenEintrag() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), true);

        assertThat(pruefung.pruefen(token)).map(ApiClient::id).contains(token.id());
        assertThat(hasher.vergleiche).isEqualTo(1);
    }

    @Test
    @Tag("req-12.8")
    void berechtigtePruefungBleibtBeiVollerQuellentabelleUndParallelenFehlversuchenErreichbar() throws Exception {
        HmacGeheimnisHasher schnellerHasher = new HmacGeheimnisHasher("synthetic-load-test-key-not-a-secret");
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(5, 10, 5), uhr);
        for (int i = 0; i < 5; i++) {
            grenzen.pruefen(Optional.of("synthetic-limited-source-" + i));
        }
        CountDownLatch fremdePruefungen = new CountDownLatch(15);
        CountDownLatch fortsetzen = new CountDownLatch(1);
        GeheimnisHasher unterBeobachtung = new GeheimnisHasher() {
            @Override
            public String hashen(String geheimnis) {
                return schnellerHasher.hashen(geheimnis);
            }

            @Override
            public boolean pruefen(String geheimnis, String hash) {
                boolean passt = schnellerHasher.pruefen(geheimnis, hash);
                if (!passt) {
                    fremdePruefungen.countDown();
                    warten(fortsetzen);
                }
                return passt;
            }

            @Override
            public boolean erneuerungNoetig(String hash) {
                return schnellerHasher.erneuerungNoetig(hash);
            }
        };
        ApiTokenPruefung mitBeobachtung = new ApiTokenPruefung(register, unterBeobachtung, uhr,
                new HashSperre(16, Duration.ofMillis(200)), grenzen, SIGNIERER, keineEreignisse(),
                unbekannteIdMeldung);
        ApiToken berechtigt = register.anlegen(ApiToken.neu(zufall), schnellerHasher);
        int quellen = 15;
        ExecutorService ausfuehrer = Executors.newFixedThreadPool(quellen);
        try {
            List<CompletableFuture<Void>> anfragen = new ArrayList<>();
            for (int i = 0; i < quellen; i++) {
                String quelle = "synthetic-overflow-source-" + i;
                anfragen.add(CompletableFuture.runAsync(() -> {
                    assertThatThrownBy(() -> mitBeobachtung.pruefen(ApiToken.neu(zufall), Optional.of(quelle)))
                            .isInstanceOf(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class);
                }, ausfuehrer));
            }
            assertThat(fremdePruefungen.await(5, TimeUnit.SECONDS)).isTrue();

            assertThat(mitBeobachtung.pruefen(berechtigt, Optional.of("synthetic-authorized-source")))
                    .map(ApiClient::id).contains(berechtigt.id());
            anfragen.forEach(anfrage -> {
                try {
                    anfrage.get(10, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AssertionError("Parallele Token-Prüfung fehlgeschlagen", e);
                }
            });
        } finally {
            fortsetzen.countDown();
            ausfuehrer.shutdownNow();
        }
    }

    @Test
    void historischerPruefwertWirdNachErfolgreicherPruefungErneuert() {
        HmacGeheimnisHasher hmac = new HmacGeheimnisHasher("synthetic-migration-test-key-not-a-secret");
        ApiToken token = ApiToken.neu(zufall);
        String altHash = historischerPruefwert(token.geheimnis());
        register.anlegenMitHash(token, altHash);
        ApiTokenPruefung mitHmac = new ApiTokenPruefung(register, hmac, uhr,
                new HashSperre(2, Duration.ofMillis(200)), SIGNIERER, keineEreignisse(), unbekannteIdMeldung);
        ApiToken falscherWert = ApiToken.lesen("ua_" + token.id() + "_" + ApiToken.neu(zufall).geheimnis())
                .orElseThrow();

        assertThat(mitHmac.pruefen(falscherWert)).isEmpty();
        assertThat(register.eintraege.get(token.id()).hash()).isEqualTo(altHash);
        assertThat(mitHmac.pruefen(token)).isPresent();
        String neuerHash = register.eintraege.get(token.id()).hash();
        assertThat(neuerHash).startsWith("hmac-sha256$v1$");
        assertThat(hmac.pruefen(token.geheimnis(), neuerHash)).isTrue();
    }

    private static String historischerPruefwert(String geheimnis) {
        byte[] salt = "synthetic-salt01".getBytes(StandardCharsets.UTF_8);
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
                .withMemoryAsKB(19 * 1024).withIterations(2).withParallelism(1).build());
        byte[] hash = new byte[32];
        generator.generateBytes(geheimnis.getBytes(StandardCharsets.UTF_8), hash);
        Base64.Encoder encoder = Base64.getEncoder().withoutPadding();
        return "$argon2id$v=19$m=19456,t=2,p=1$" + encoder.encodeToString(salt) + "$"
                + encoder.encodeToString(hash);
    }

    @Test
    void importTokenIstBisZumAblaufzeitpunktGueltigAberNichtDanach() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), ApiTokenScope.IMPORT,
                Optional.of(START.plusSeconds(30)));

        assertThat(pruefung.pruefen(token)).isPresent();
        uhr.weiter(Duration.ofSeconds(30));
        assertThat(pruefung.pruefen(token)).isEmpty();
    }

    @Test
    void generatorTokenIstAmAblaufzeitpunktUngueltig() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), ApiTokenScope.GENERATOR, Optional.of(START));

        assertThat(pruefung.pruefen(token)).isEmpty();
    }

    @Test
    void leseTokenWirdOhnePruefCacheBeiJederAnfrageGeprueft() {
        ApiToken token = ApiToken.neu(zufall);
        ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.LESEN, true, START,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(START.plusSeconds(30)), false,
                Optional.of("person-synthetisch"));
        register.eintraege.put(token.id(), new ApiClientRegister.Zugang(client, "hash:" + token.geheimnis()));
        assertThat(pruefung.pruefen(token)).isPresent();
        assertThat(pruefung.pruefen(token)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(2);
        register.aktivSetzen(token.id(), false);
        assertThat(pruefung.pruefen(token)).isEmpty();
    }

    @Test
    void erfolgreicherWebseitenSchluesselNutztDenPruefCacheAberFalschesGeheimnisNicht() {
        ApiToken token = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());

        assertThat(pruefung.pruefen(token)).isPresent();
        assertThat(pruefung.pruefen(token)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(1);

        ApiToken falsch = ApiToken.lesen("ua_" + token.id() + "_" + ApiToken.neu(zufall).geheimnis()).orElseThrow();
        assertThat(pruefung.pruefen(falsch)).isEmpty();
        assertThat(pruefung.pruefen(token)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(2);
    }

    @Test
    void falscheSchluesselEinerQuelleBelegenNichtDauerhaftDieHashSperreOderAndereQuellen() {
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(1, 2, 10), uhr);
        ApiTokenPruefung pruefungMitGrenzen = new ApiTokenPruefung(register, hasher, uhr,
                new HashSperre(1, Duration.ZERO), grenzen, SIGNIERER, keineEreignisse(), unbekannteIdMeldung);
        Optional<String> quelleA = Optional.of("192.0.2.1");
        Optional<String> quelleB = Optional.of("192.0.2.2");

        assertThat(pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelleA)).isEmpty();
        assertThat(pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelleA)).isEmpty();
        assertThatThrownBy(() -> pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelleA))
                .isInstanceOfSatisfying(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class, e -> {
                    assertThat(e.code()).isEqualTo(Fehlercode.ZU_VIELE_ANFRAGEN);
                    assertThat(e.grund()).isEqualTo(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.Grund.SCHLUESSELPRUEFUNG);
                    assertThat(e.wartezeitSekunden()).isEqualTo(1);
                });
        assertThat(hasher.vergleiche).isEqualTo(3);

        ApiToken website = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
        ApiToken erfassung = register.anlegenErfassung(ApiToken.neu(zufall));
        assertThat(pruefungMitGrenzen.pruefen(website, quelleB)).isPresent();
        assertThat(pruefungMitGrenzen.pruefen(erfassung, quelleB)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(5);

        uhr.weiter(Duration.ofSeconds(2));
        ApiToken kalterSchluessel = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
        assertThat(pruefungMitGrenzen.pruefen(kalterSchluessel, quelleA)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(6);
    }

    @Test
    void warmerWebseitenSchluesselBleibtBeiErschoepfterQuellgrenzeErreichbar() {
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(1, 2, 10), uhr);
        ApiTokenPruefung pruefungMitGrenzen = new ApiTokenPruefung(register, hasher, uhr,
                new HashSperre(1, Duration.ZERO), grenzen, SIGNIERER, keineEreignisse(), unbekannteIdMeldung);
        Optional<String> quelle = Optional.of("192.0.2.3");
        ApiToken website = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());

        assertThat(pruefungMitGrenzen.pruefen(website, quelle)).isPresent();
        assertThat(pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelle)).isEmpty();
        assertThat(pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelle)).isEmpty();
        assertThatThrownBy(() -> pruefungMitGrenzen.pruefen(ApiToken.neu(zufall), quelle))
                .isInstanceOf(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class);
        int vergleiche = hasher.vergleiche;

        assertThat(pruefungMitGrenzen.pruefen(website, quelle)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(vergleiche);
    }

    @Test
    void quellenTabelleBleibtBegrenztUndEntferntNurErholteBuckets() {
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(1, 2, 1), uhr);
        Optional<String> quelleA = Optional.of("192.0.2.10");
        Optional<String> quelleB = Optional.of("192.0.2.11");

        grenzen.pruefen(quelleA);
        grenzen.pruefen(quelleA);
        uhr.weiter(Duration.ofSeconds(5));
        grenzen.pruefen(quelleB);
        grenzen.pruefen(quelleB);

        assertThat(grenzen.quellen()).isEqualTo(1);
        assertThatThrownBy(() -> grenzen.pruefen(quelleB))
                .isInstanceOf(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class);
        assertThatThrownBy(() -> grenzen.pruefen(quelleA))
                .as("teilweise erholter Quell-Bucket wird nicht verdrängt")
                .isInstanceOf(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class);

        uhr.weiter(Duration.ofSeconds(5));
        grenzen.pruefen(Optional.of("192.0.2.12"));
        assertThat(grenzen.quellen()).isEqualTo(1);
    }

    @Test
    void widerrufUndAblaufWirkenTrotzPruefCacheSofort() {
        ApiToken widerruf = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
        ApiToken ablauf = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.of(START.plusSeconds(30)));
        assertThat(pruefung.pruefen(widerruf)).isPresent();
        assertThat(pruefung.pruefen(ablauf)).isPresent();

        register.aktivSetzen(widerruf.id(), false);
        uhr.weiter(Duration.ofSeconds(30));

        assertThat(pruefung.pruefen(widerruf)).isEmpty();
        assertThat(pruefung.pruefen(ablauf)).isEmpty();
        assertThat(hasher.vergleiche).isEqualTo(2);
        assertThat(pruefungsEintraege).extracting(e -> e.details().grund())
                .containsExactly("WIDERRUFEN", "ABGELAUFEN");
    }

    @Test
    void abgelaufenerPruefCacheFuehrtNeuePruefungAus() {
        ApiToken token = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
        ApiTokenPruefung kurzerCache = new ApiTokenPruefung(register, hasher, uhr,
                new HashSperre(2, Duration.ofMillis(200)), Duration.ofSeconds(10), SIGNIERER, keineEreignisse(),
                unbekannteIdMeldung);

        assertThat(kurzerCache.pruefen(token)).isPresent();
        uhr.weiter(Duration.ofSeconds(11));
        assertThat(kurzerCache.pruefen(token)).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(2);
    }

    @Test
    void pruefCacheLaeuftAbsolutAbAuchBeiStetigemVerkehr() {
        ApiToken token = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());

        assertThat(pruefung.pruefen(token)).isPresent();
        uhr.weiter(Duration.ofMinutes(4));
        assertThat(pruefung.pruefen(token)).isPresent();
        uhr.weiter(Duration.ofMinutes(4));
        assertThat(pruefung.pruefen(token)).isPresent();

        // Standard 5 Minuten: der Treffer nach 4 Minuten verlängert den Eintrag nicht, der Re-Verify folgt nach 8
        assertThat(hasher.vergleiche).isEqualTo(2);
    }

    @Test
    void pruefCacheHatEineObergrenzeUndCachtDarueberHinausNicht() {
        List<ApiToken> tokens = new ArrayList<>();
        for (int i = 0; i <= ApiTokenPruefung.CACHE_MAX; i++) {
            ApiToken token = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
            tokens.add(token);
            assertThat(pruefung.pruefen(token)).isPresent();
        }
        int vergleiche = hasher.vergleiche;

        assertThat(pruefung.pruefen(tokens.getFirst())).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(vergleiche);
        assertThat(pruefung.pruefen(tokens.getLast())).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(vergleiche + 1);

        uhr.weiter(Duration.ofMinutes(6));
        assertThat(pruefung.pruefen(tokens.getLast())).isPresent();
        assertThat(pruefung.pruefen(tokens.getLast())).isPresent();
        assertThat(hasher.vergleiche).isEqualTo(vergleiche + 2);
    }

    @Test
    void gueltigerWebseitenSchluesselWartetBeiAusgelasteterHashSperreNicht() throws Exception {
        CountDownLatch imHash = new CountDownLatch(2);
        CountDownLatch loslassen = new CountDownLatch(1);
        HashSperre sperre = new HashSperre(2, Duration.ofMillis(100));
        ApiTokenPruefung unterLast = new ApiTokenPruefung(register, hasher, uhr, sperre, SIGNIERER, keineEreignisse(),
                unbekannteIdMeldung);
        ApiToken website = register.anlegenWebseite(ApiToken.neu(zufall), true, Optional.empty());
        assertThat(unterLast.pruefen(website)).isPresent();
        hasher.bremse = () -> {
            imHash.countDown();
            warten(loslassen);
        };
        List<CompletableFuture<Optional<ApiClient>>> angriffe = List.of(
                CompletableFuture.supplyAsync(() -> unterLast.pruefen(ApiToken.neu(zufall))),
                CompletableFuture.supplyAsync(() -> unterLast.pruefen(ApiToken.neu(zufall))));
        assertThat(imHash.await(5, TimeUnit.SECONDS)).isTrue();

        long wartezeitMillis;
        List<Long> cacheDauern = new ArrayList<>();
        try {
            long startWartezeit = System.nanoTime();
            assertThatThrownBy(() -> unterLast.pruefen(ApiToken.neu(zufall)))
                    .isInstanceOfSatisfying(FachFehler.class,
                            f -> assertThat(f.code()).isEqualTo(Fehlercode.UEBERLASTET));
            wartezeitMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startWartezeit);
            assertThat(wartezeitMillis).as("Wartezeit bei belegten Hash-Plätzen").isLessThan(1_000);

            for (int i = 0; i < 100; i++) {
                long start = System.nanoTime();
                assertThat(unterLast.pruefen(website)).isPresent();
                cacheDauern.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
            }
        } finally {
            loslassen.countDown();
        }
        cacheDauern.sort(Long::compareTo);
        assertThat(hasher.vergleiche).as("Trefferquote des warmen Schlüssels: 100/100").isEqualTo(3);
        System.out.printf("Prüf-Cache unter Last: Treffer=100/100, p95=%d ms, max=%d ms; "
                        + "HashSperre: 2 Plätze belegt, Wartezeit bis UEBERLASTET=%d ms%n",
                cacheDauern.get(94), cacheDauern.getLast(), wartezeitMillis);

        assertThat(angriffe).allSatisfy(angriff -> {
            try {
                assertThat(angriff.get(5, TimeUnit.SECONDS)).isEmpty();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    @Test
    void falschesGeheimnisOderWiderrufenErgibtLeer() {
        ApiToken echt = register.anlegen(ApiToken.neu(zufall), true);
        ApiToken falsch = ApiToken.lesen("ua_" + echt.id() + "_" + ApiToken.neu(zufall).geheimnis()).orElseThrow();
        ApiToken widerrufen = register.anlegen(ApiToken.neu(zufall), false);

        assertThat(pruefung.pruefen(falsch)).isEmpty();
        assertThat(pruefung.pruefen(widerrufen)).isEmpty();
        assertThat(hasher.vergleiche).isEqualTo(2);
        assertThat(register.zuletzt).isEmpty();
    }

    @Test
    void zuletztHoechstensEinmalProMinute() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), true);

        pruefung.pruefen(token);
        uhr.weiter(Duration.ofSeconds(59));
        pruefung.pruefen(token);
        uhr.weiter(Duration.ofSeconds(1));
        pruefung.pruefen(token);

        assertThat(register.zuletzt).containsExactly(START, START.plusSeconds(60));
    }

    @Test
    void letzteVerwendungKannBisZurZugangsentscheidungZurueckgestelltWerden() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), true);

        assertThat(pruefung.pruefen(token, Optional.empty(), false)).isPresent();
        assertThat(register.zuletzt).isEmpty();

        pruefung.letzteVerwendungNachfuehren(token.id());

        assertThat(register.zuletzt).containsExactly(START);
    }

    @Test
    void fehlerBeimNachfuehrenBrichtDieAnmeldungNichtAbUndLoggtNurDieKette() {
        ApiToken token = register.anlegen(ApiToken.neu(zufall), true);
        register.zuletztFehler = true;

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThat(pruefung.pruefen(token)).isPresent();

            assertThat(log.volltext()).contains(token.id(), "java.lang.IllegalStateException <- "
                    + "java.sql.SQLException[sqlstate=08006]").doesNotContain("GEHEIM-4711");
        }
    }

    private static void warten(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Hash = "hash:" + Geheimnis; zählt Hashes und Vergleiche, die Bremse hält einen Vergleich an. */
    private static final class ZaehlenderHasher implements GeheimnisHasher {
        volatile int hashes;
        volatile int vergleiche;
        volatile Runnable bremse = () -> { };
        final List<String> gepruefteHashes = java.util.Collections.synchronizedList(new ArrayList<>());

        @Override
        public String hashen(String geheimnis) {
            synchronized (this) {
                hashes++;
            }
            return "hash:" + geheimnis;
        }

        @Override
        public boolean pruefen(String geheimnis, String hash) {
            synchronized (this) {
                vergleiche++; // nicht atomar auf volatile: parallele Prüfungen verlieren sonst Zähler
            }
            gepruefteHashes.add(hash);
            bremse.run();
            return hash.equals("hash:" + geheimnis);
        }
    }

    private static final class FakeRegister implements ApiClientRegister {
        final Map<String, Zugang> eintraege = new HashMap<>();
        final List<Instant> zuletzt = new ArrayList<>();
        boolean zuletztFehler;

        ApiToken anlegen(ApiToken token, boolean aktiv) {
            return anlegen(token, ApiTokenScope.IMPORT, aktiv, Optional.empty());
        }

        ApiToken anlegen(ApiToken token, HmacGeheimnisHasher hasher) {
            ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.IMPORT, true, START,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            eintraege.put(token.id(), new Zugang(client, hasher.hashen(token.geheimnis())));
            return token;
        }

        void anlegenMitHash(ApiToken token, String hash) {
            ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.IMPORT, true, START,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
            eintraege.put(token.id(), new Zugang(client, hash));
        }

        ApiToken anlegen(ApiToken token, ApiTokenScope scope, Optional<Instant> gueltigBis) {
            return anlegen(token, scope, true, gueltigBis);
        }

        private ApiToken anlegen(ApiToken token, ApiTokenScope scope, boolean aktiv, Optional<Instant> gueltigBis) {
            ApiClient client = new ApiClient(token.id(), "urinet", "Probe", scope, aktiv, START, Optional.empty(),
                    Optional.empty(), Optional.empty(), gueltigBis, false);
            eintraege.put(token.id(), new Zugang(client, "hash:" + token.geheimnis()));
            return token;
        }

        ApiToken anlegenWebseite(ApiToken token, boolean aktiv, Optional<Instant> gueltigBis) {
            ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.WEBSEITE_LESEN, aktiv,
                    START, Optional.empty(), Optional.of("probe"), Optional.of("oeffentlich"), gueltigBis, false);
            eintraege.put(token.id(), new Zugang(client, "hash:" + token.geheimnis()));
            return token;
        }

        ApiToken anlegenErfassung(ApiToken token) {
            ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.WEBSEITE_ERFASSUNG, true,
                    START, Optional.empty(), Optional.of("probe"), Optional.of("vorstand"), Optional.empty(), false);
            eintraege.put(token.id(), new Zugang(client, "hash:" + token.geheimnis()));
            return token;
        }

        void aktivSetzen(String id, boolean aktiv) {
            Zugang zugang = eintraege.get(id);
            ApiClient client = zugang.client();
            eintraege.put(id, new Zugang(new ApiClient(client.id(), client.mandant(), client.name(), client.scope(),
                    aktiv, client.erstellt(), client.zuletzt(), client.webseite(), client.hoechsteStufe(),
                    client.gueltigBis(), client.absenderPruefen(), client.halter()), zugang.hash()));
        }

        @Override
        public Optional<Zugang> finden(String id) {
            return Optional.ofNullable(eintraege.get(id));
        }

        @Override
        public Optional<Zugang> fuerAenderung(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void anlegen(ApiClient client, String hash) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean hashErsetzen(String id, String erwarteterHash, String neuerHash) {
            Zugang zugang = eintraege.get(id);
            if (zugang == null || !zugang.hash().equals(erwarteterHash)) {
                return false;
            }
            eintraege.put(id, new Zugang(zugang.client(), neuerHash));
            return true;
        }

        @Override
        public List<ApiClient> liste(String mandant) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean widerrufen(String mandant, String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean gueltigBisSetzen(String mandant, String id, Instant zeit) {
            Zugang zugang = eintraege.get(id);
            if (zugang == null || !zugang.client().mandant().equals(mandant)) {
                return false;
            }
            ApiClient client = zugang.client();
            eintraege.put(id, new Zugang(new ApiClient(client.id(), client.mandant(), client.name(), client.scope(),
                    client.aktiv(), client.erstellt(), client.zuletzt(), client.webseite(), client.hoechsteStufe(),
                    Optional.of(zeit), client.absenderPruefen()), zugang.hash()));
            return true;
        }

        @Override
        public boolean apiTokenGueltigkeitSetzen(String mandant, String id, Optional<Instant> zeit, Instant jetzt) {
            Zugang zugang = eintraege.get(id);
            if (zugang == null || !zugang.client().mandant().equals(mandant)
                    || zugang.client().scope().webseitenSchluessel()
                    || zugang.client().gueltigBis().filter(ablauf -> !ablauf.isAfter(jetzt)).isPresent()) {
                return false;
            }
            ApiClient client = zugang.client();
            eintraege.put(id, new Zugang(new ApiClient(client.id(), client.mandant(), client.name(), client.scope(),
                    client.aktiv(), client.erstellt(), client.zuletzt(), client.webseite(), client.hoechsteStufe(),
                    zeit, client.absenderPruefen()), zugang.hash()));
            return true;
        }

        @Override
        public boolean apiTokenAbgelaufen(String mandant, String id, Instant jetzt) {
            Zugang zugang = eintraege.get(id);
            return zugang != null && zugang.client().mandant().equals(mandant) && zugang.client().aktiv()
                    && !zugang.client().scope().webseitenSchluessel()
                    && zugang.client().gueltigBis().filter(ablauf -> !ablauf.isAfter(jetzt)).isPresent();
        }

        @Override
        public void zuletztSetzen(String id, Instant zeit) {
            if (zuletztFehler) {
                throw new IllegalStateException("Datenbank weg: GEHEIM-4711",
                        new java.sql.SQLException("Verbindung zu GEHEIM-4711 verloren", "08006"));
            }
            zuletzt.add(zeit);
        }
    }

    private static final class StellbareUhr extends Clock {
        private Instant jetzt = START;

        void weiter(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
