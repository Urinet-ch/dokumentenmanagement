package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import io.vertx.core.http.HttpClosedException;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.channels.ClosedChannelException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import static org.assertj.core.api.Assertions.assertThat;

class VerbindungsendeRouteTest {

    private final VerbindungsendeRoute route = new VerbindungsendeRoute();

    @Test
    void geschlosseneHttpVerbindungWirdKurzProtokolliert() {
        pruefen(new HttpClosedException("synthetische Meldung"), false, "io.vertx.core.http.HttpClosedException");
    }

    @Test
    void geschlossenerKanalWirdKurzProtokolliert() {
        pruefen(new ClosedChannelException(), false, "java.nio.channels.ClosedChannelException");
    }

    @Test
    void geschlosseneAntwortWirdKurzProtokolliert() {
        pruefen(new IllegalStateException("synthetische Meldung"), true, "java.lang.IllegalStateException");
    }

    @Test
    void geschlosseneAntwortOhneAusnahmeWirdKurzProtokolliert() {
        pruefen(null, true, "keine Ausnahme");
    }

    @Test
    void andererFehlerWirdWeitergereicht() {
        AtomicBoolean weiter = new AtomicBoolean();
        route.behandeln(kontext(new IllegalStateException(), false, weiter));
        assertThat(weiter).isTrue();
    }

    private void pruefen(Throwable fehler, boolean geschlossen, String ausnahme) {
        AtomicBoolean weiter = new AtomicBoolean();
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            route.behandeln(kontext(fehler, geschlossen, weiter));
            assertThat(weiter).isFalse();
            assertThat(log.eintraege()).singleElement().satisfies(eintrag -> {
                assertThat(eintrag.getLevel()).isEqualTo(Level.INFO);
                assertThat(log.nachricht(eintrag))
                        .isEqualTo("POST /api/v1/kontakte: Verbindung vorzeitig geschlossen (" + ausnahme + ")");
                assertThat(eintrag.getThrown()).isNull();
            });
        }
    }

    private static RoutingContext kontext(Throwable fehler, boolean geschlossen, AtomicBoolean weiter) {
        HttpServerRequest anfrage = proxy(HttpServerRequest.class, methode -> switch (methode) {
            case "method" -> HttpMethod.POST;
            case "path" -> "/api/v1/kontakte";
            default -> throw new AssertionError(methode);
        });
        HttpServerResponse antwort = proxy(HttpServerResponse.class, methode -> switch (methode) {
            case "closed" -> geschlossen;
            default -> throw new AssertionError(methode);
        });
        return proxy(RoutingContext.class, methode -> switch (methode) {
            case "failure" -> fehler;
            case "response" -> antwort;
            case "request" -> anfrage;
            case "next" -> {
                weiter.set(true);
                yield null;
            }
            default -> throw new AssertionError(methode);
        });
    }

    @FunctionalInterface
    private interface Antwort {
        Object auf(String methode);
    }

    private static <T> T proxy(Class<T> typ, Antwort antwort) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (proxy, methode, argumente) -> antwort.auf(methode.getName())));
    }
}
