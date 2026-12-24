package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.quarkus.runtime.configuration.MemorySize;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.security.AuthenticationCompletionException;
import io.quarkus.security.AuthenticationFailedException;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.RoutingContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Grenze der Anfrage je Content-Type (Aufgabe 2.4): nur Uploads dürfen bis zur Gesamtgrenze gehen. */
class ProblemFehlerRouteTest {

    private static final long MB = 1024L * 1024;

    private final ProblemFehlerRoute route = new ProblemFehlerRoute(Optional.of(MemorySize.of(500 * MB)),
            MemorySize.of(10 * MB), new AnfragelimitEreignisMelder(new SimpleMeterRegistry()));

    @Test
    void anmeldungWirdWieFachfehlerAbgebildet() {
        AtomicInteger status = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        Map<String, String> headers = new LinkedHashMap<>();
        HttpServerResponse[] antwort = new HttpServerResponse[1];
        antwort[0] = proxy(HttpServerResponse.class, (methode, argumente) -> switch (methode) {
            case "putHeader" -> {
                headers.put(argumente[0].toString(), argumente[1].toString());
                yield antwort[0];
            }
            case "setStatusCode" -> {
                status.set((Integer) argumente[0]);
                yield antwort[0];
            }
            case "end" -> {
                body.set(argumente[0].toString());
                yield null;
            }
            case "headWritten" -> false;
            default -> null;
        });
        RoutingContext kontext = proxy(RoutingContext.class, (methode, argumente) -> switch (methode) {
            case "failure" -> new AuthenticationFailedException();
            case "response" -> antwort[0];
            default -> null;
        });
        route.behandeln(kontext);
        try (var vergleich = new ProblemAbbildung(new AnfragelimitEreignisMelder(new SimpleMeterRegistry()))
                .fachFehler(new FachFehler(Fehlercode.NICHT_ANGEMELDET))) {
            assertThat(status).hasValue(vergleich.getStatus());
            assertThat(body.get()).isEqualTo(vergleich.getEntity());
            assertThat(headers).containsExactly(
                    Map.entry("content-length", Integer.toString(body.get().getBytes(StandardCharsets.UTF_8).length)),
                    Map.entry("Content-Type", vergleich.getHeaderString("Content-Type")),
                    Map.entry("WWW-Authenticate", vergleich.getHeaderString("WWW-Authenticate")));
        }
    }

    @Test
    void uploadPfadeGeltenBisZurGesamtgrenze() {
        assertThat(route.grenze("POST", "/api/v1/dokumente", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente", " Multipart/Form-Data;boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente/generator", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/api/v1/importe/crm", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/api/v1/wissensentwuerfe/import", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/public/v1/erfassung/dokumente", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
        assertThat(route.grenze("POST", "/api/v1/public/v1/erfassung/dokumente", "multipart/form-data; boundary=x"))
                .isEqualTo(500 * MB);
    }

    @Test
    void alleAnderenPfadeNurBisZurKleinenGrenze() {
        assertThat(route.grenze("POST", "/api/v1/kontakte", "multipart/form-data; boundary=x"))
                .isEqualTo(10 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente/123/datei", "multipart/form-data; boundary=x"))
                .isEqualTo(10 * MB);
        assertThat(route.grenze("GET", "/api/v1/dokumente", "multipart/form-data; boundary=x"))
                .isEqualTo(10 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente", "application/json")).isEqualTo(10 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente", "application/octet-stream")).isEqualTo(10 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente", "multipart/mixed; boundary=x")).isEqualTo(10 * MB);
        assertThat(route.grenze("POST", "/api/v1/dokumente", null)).isEqualTo(10 * MB);
    }

    @Test
    void dieKleinereGrenzeGewinnt() {
        ProblemFehlerRoute knapp = new ProblemFehlerRoute(Optional.of(MemorySize.of(MB)),
                MemorySize.of(10 * MB), new AnfragelimitEreignisMelder(new SimpleMeterRegistry()));
        assertThat(knapp.grenze("POST", "/api/v1/dokumente", "multipart/form-data; boundary=x")).isEqualTo(MB);
        assertThat(knapp.grenze("POST", "/api/v1/kontakte", "application/json")).isEqualTo(MB);
    }

    @Test
    void vorDerResourceAbgelehnteSchluesselpruefungLiefert429MitRetryAfterUndGrund() {
        pruefen429(new ZuVieleAnfragen(ZuVieleAnfragen.Grund.SCHLUESSELPRUEFUNG, 2), "SCHLUESSELPRUEFUNG", "2");
    }

    @Test
    void vonDerAnmeldungVerpackteSchluesselpruefungLiefert429MitRetryAfterUndGrund() {
        pruefen429(new AuthenticationCompletionException(
                new ZuVieleAnfragen(ZuVieleAnfragen.Grund.SCHLUESSELPRUEFUNG, 2)), "SCHLUESSELPRUEFUNG", "2");
    }

    @Test
    void uploadKontingentLiefert429MitRetryAfterUndProblemgrund() {
        pruefen429(new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS, 3600), "UPLOADS", "3600");
    }

    @Test
    void platzmangelLiefert503MitVerstaendlicherMeldung() {
        AtomicInteger status = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        Map<String, String> headers = new HashMap<>();
        HttpServerResponse[] antwort = new HttpServerResponse[1];
        antwort[0] = proxy(HttpServerResponse.class, (methode, argumente) -> switch (methode) {
            case "putHeader" -> {
                headers.put(argumente[0].toString(), argumente[1].toString());
                yield antwort[0];
            }
            case "setStatusCode" -> {
                status.set((Integer) argumente[0]);
                yield antwort[0];
            }
            case "end" -> {
                body.set(argumente[0].toString());
                yield null;
            }
            case "headWritten" -> false;
            default -> null;
        });
        var registry = new SimpleMeterRegistry();
        var melder = new AnfragelimitEreignisMelder(registry);
        var route = new ProblemFehlerRoute(Optional.of(MemorySize.of(MB)), MemorySize.of(MB), melder);
        Map<String, Object> daten = new HashMap<>();
        RoutingContext kontext = proxy(RoutingContext.class, (methode, argumente) -> switch (methode) {
            case "failure" -> new FachFehler(Fehlercode.SPEICHERPLATZ_FEHLT);
            case "response" -> antwort[0];
            case "get" -> daten.get(argumente[0]);
            case "put" -> {
                daten.put((String) argumente[0], argumente[1]);
                yield null;
            }
            default -> null;
        });
        route.ueberlastet(kontext);
        try (var ignoriert = new ProblemAbbildung(melder).fachFehler(
                new FachFehler(Fehlercode.SPEICHERPLATZ_FEHLT), kontext)) {
            assertThat(ignoriert.getStatus()).isEqualTo(503);
            assertThat(ignoriert.getHeaderString("Retry-After")).isEqualTo("30");
        }
        assertThat(status).hasValue(503);
        assertThat(headers).containsEntry("Retry-After", "30");
        assertThat(body.get()).contains("\"fehlercode\":\"SPEICHERPLATZ_FEHLT\"", "Speicherplatz");
        assertThat(registry.get(AnfragelimitEreignisMelder.METRIK).tag("grund", "PLATZMANGEL").counter().count())
                .isEqualTo(1);
    }

    @Test
    void beideAntwortwegeZaehlenEineAnfrageEinmal() {
        pruefenEinmal(new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS, 1), "UPLOADS", true);
        pruefenEinmal(new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS, 1), "UPLOADS", false);
        pruefenEinmal(new FachFehler(Fehlercode.UEBERLASTET), "UEBERLASTET", true);
        pruefenEinmal(new FachFehler(Fehlercode.UEBERLASTET), "UEBERLASTET", false);
    }

    private void pruefenEinmal(FachFehler fehler, String grund, boolean abbildungZuerst) {
        var registry = new SimpleMeterRegistry();
        var melder = new AnfragelimitEreignisMelder(registry);
        var abbildung = new ProblemAbbildung(melder);
        var route = new ProblemFehlerRoute(Optional.of(MemorySize.of(MB)), MemorySize.of(MB), melder);
        Map<String, Object> daten = new HashMap<>();
        Map<String, String> headers = new HashMap<>();
        HttpServerResponse[] antwort = new HttpServerResponse[1];
        antwort[0] = proxy(HttpServerResponse.class, (methode, argumente) -> switch (methode) {
            case "putHeader" -> {
                headers.put(argumente[0].toString(), argumente[1].toString());
                yield antwort[0];
            }
            case "setStatusCode" -> antwort[0];
            case "headWritten" -> false;
            default -> null;
        });
        RoutingContext kontext = proxy(RoutingContext.class, (methode, argumente) -> switch (methode) {
            case "failure" -> fehler;
            case "response" -> antwort[0];
            case "get" -> daten.get(argumente[0]);
            case "put" -> {
                daten.put((String) argumente[0], argumente[1]);
                yield null;
            }
            default -> null;
        });
        if (abbildungZuerst) {
            try (var ignoriert = abbildung.fachFehler(fehler, kontext)) {
                route.ueberlastet(kontext);
            }
        } else {
            route.ueberlastet(kontext);
            try (var ignoriert = abbildung.fachFehler(fehler, kontext)) {
                assertThat(ignoriert.getStatus()).isIn(429, 503);
            }
        }
        assertThat(registry.get(AnfragelimitEreignisMelder.METRIK).tag("grund", grund).counter().count())
                .isEqualTo(1);
        if (fehler.code() == Fehlercode.SPEICHERPLATZ_FEHLT) {
            assertThat(headers).containsEntry("Retry-After", "30");
        }
    }

    private void pruefen429(Throwable fehler, String grund, String retryAfter) {
        AtomicInteger status = new AtomicInteger();
        AtomicReference<String> body = new AtomicReference<>();
        Map<String, String> headers = new HashMap<>();
        HttpServerResponse[] antwort = new HttpServerResponse[1];
        antwort[0] = proxy(HttpServerResponse.class, (methode, argumente) -> switch (methode) {
            case "putHeader" -> {
                headers.put(argumente[0].toString(), argumente[1].toString());
                yield antwort[0];
            }
            case "setStatusCode" -> {
                status.set((Integer) argumente[0]);
                yield antwort[0];
            }
            case "end" -> {
                body.set(argumente[0].toString());
                yield null;
            }
            case "headWritten" -> false;
            default -> null;
        });
        RoutingContext kontext = proxy(RoutingContext.class, (methode, argumente) -> switch (methode) {
            case "failure" -> fehler;
            case "response" -> antwort[0];
            default -> null;
        });

        route.ueberlastet(kontext);

        assertThat(status).hasValue(429);
        assertThat(headers).containsEntry("Retry-After", retryAfter);
        assertThat(body.get()).contains("\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"",
                "\"grund\":\"" + grund + "\"");
    }

    interface Antwort {
        Object auf(String methode, Object[] argumente);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, Antwort antwort) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (proxy, methode, argumente) -> antwort.auf(methode.getName(), argumente));
    }
}
