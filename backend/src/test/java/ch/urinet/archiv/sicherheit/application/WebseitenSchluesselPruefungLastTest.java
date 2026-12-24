package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.sicherheit.adapter.out.krypto.HmacGeheimnisHasher;
import ch.urinet.archiv.sicherheit.application.GeheimnisHasher;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("spec-03")
@Tag("req-12.8")
@Tag("req-15.1")
class WebseitenSchluesselPruefungLastTest {

    private static final String HASH_SCHLUESSEL = "synthetic-web-test-key-not-a-secret";
    private static final Instant START = Instant.parse("2026-11-10T08:00:00Z");
    private final SecureRandom zufall = new SecureRandom();

    @Test
    void webseitenschluesselWirdNachCacheablaufWeitergeprueft() throws Exception {
        HmacGeheimnisHasher hasher = new HmacGeheimnisHasher(HASH_SCHLUESSEL);
        StellbareUhr uhr = new StellbareUhr();
        Register register = new Register();
        ApiToken token = ApiToken.neu(zufall);
        register.anlegen(token, hasher);
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(5, 1, 1), uhr);
        int quellen = 20;
        CountDownLatch fremdePruefungen = new CountDownLatch(quellen);
        CountDownLatch fortsetzen = new CountDownLatch(1);
        GeheimnisHasher unterBeobachtung = new GeheimnisHasher() {
            @Override
            public String hashen(String geheimnis) {
                return hasher.hashen(geheimnis);
            }

            @Override
            public boolean pruefen(String geheimnis, String hash) {
                boolean passt = hasher.pruefen(geheimnis, hash);
                if (!passt) {
                    fremdePruefungen.countDown();
                    warten(fortsetzen);
                }
                return passt;
            }

            @Override
            public boolean benoetigtSperre(String hash) {
                return hasher.benoetigtSperre(hash);
            }
        };
        ApiTokenPruefung pruefung = new ApiTokenPruefung(register, unterBeobachtung, uhr,
                new HashSperre(2, Duration.ofMillis(200)), grenzen, Duration.ofMinutes(5),
                geheimnis -> geheimnis.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                        new InMemoryZugriffProtokoll(eintrag -> { })), quelle -> { });

        assertThat(pruefung.pruefen(token, Optional.of("synthetic-authorized-source"))).isPresent();
        uhr.weiter(Duration.ofMinutes(6));
        grenzen.pruefen(Optional.of("synthetic-limited-source"));

        ExecutorService ausfuehrer = Executors.newFixedThreadPool(quellen);
        try {
            List<CompletableFuture<Void>> anfragen = new ArrayList<>();
            for (int i = 0; i < quellen; i++) {
                String quelle = "synthetic-source-" + i;
                anfragen.add(CompletableFuture.runAsync(() -> assertThatThrownBy(() ->
                        pruefung.pruefen(ApiToken.neu(zufall), Optional.of(quelle)))
                        .isInstanceOf(ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen.class), ausfuehrer));
            }
            assertThat(fremdePruefungen.await(5, TimeUnit.SECONDS)).isTrue();

            assertThat(pruefung.pruefen(token, Optional.of("synthetic-authorized-source")))
                    .map(ApiClient::id).contains(token.id());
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

    private static void warten(CountDownLatch start) {
        try {
            start.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Unterbrochener Testlauf", e);
        }
    }

    private static final class Register implements ApiClientRegister {
        private Zugang zugang;

        void anlegen(ApiToken token, HmacGeheimnisHasher hasher) {
            ApiClient client = new ApiClient(token.id(), "synthetic-tenant", "synthetic-client",
                    ApiTokenScope.WEBSEITE_LESEN, true, START, Optional.empty(), Optional.of("synthetic-site"),
                    Optional.of("oeffentlich"), Optional.empty(), false);
            zugang = new Zugang(client, hasher.hashen(token.geheimnis()));
        }

        @Override
        public Optional<Zugang> finden(String id) {
            return zugang != null && zugang.client().id().equals(id) ? Optional.of(zugang) : Optional.empty();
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
            return false;
        }

        @Override
        public List<ApiClient> liste(String mandant) {
            return List.of();
        }

        @Override
        public boolean widerrufen(String mandant, String id) {
            return false;
        }

        @Override
        public boolean gueltigBisSetzen(String mandant, String id, Instant zeit) {
            return false;
        }

        @Override
        public boolean apiTokenGueltigkeitSetzen(String mandant, String id, Optional<Instant> zeit, Instant jetzt) {
            return false;
        }

        @Override
        public boolean apiTokenAbgelaufen(String mandant, String id, Instant jetzt) {
            return false;
        }

        @Override
        public void zuletztSetzen(String id, Instant zeit) {
        }
    }

    private static final class StellbareUhr extends Clock {
        private Instant jetzt = START;

        void weiter(Duration dauer) {
            jetzt = jetzt.plus(dauer);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
