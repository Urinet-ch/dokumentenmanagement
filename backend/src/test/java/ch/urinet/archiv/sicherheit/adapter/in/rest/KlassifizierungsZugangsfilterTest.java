package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Grund;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.SocketAddress;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.URI;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class KlassifizierungsZugangsfilterTest {

    private enum Tokenart {
        KEIN_TOKEN, UNBEKANNTER_TOKEN, FALSCHES_GEHEIMNIS, GUELTIG_PASSEND, GUELTIG_OHNE_SCOPE
    }

    private record Anfrageart(String methode, String pfad, String medientyp) {
    }

    private record HttpAntwort(int status, String rumpf, String medientyp, String challenge, String cacheControl) {
    }

    private record Verweigerung(Optional<String> principal, Optional<String> mandant, Pfadklasse pfadklasse,
                                Grund grund, Optional<String> quellAdresse) {
    }

    @Test
    void nichtTailnetAnfragenWerdenVorDerRessourcenauswahlGleichAbgewiesen() {
        List<Verweigerung> protokollierte = new ArrayList<>();
        var abbildung = new ProblemAbbildung(null);
        HttpAntwort referenz = null;
        List<Anfrageart> anfragearten = List.of(
                new Anfrageart("POST", "/api/v1/klassifizierung/abholen", "application/json"),
                new Anfrageart("GET", "/api/v1/klassifizierung/abholen", "application/json"),
                new Anfrageart("POST", "/api/v1/klassifizierung/abholen", "text/plain"),
                new Anfrageart("POST", "/api/v1/klassifizierung/unbekannt/weiter", "application/json"));

        for (Tokenart tokenart : Tokenart.values()) {
            for (Anfrageart anfrageart : anfragearten) {
                var filter = filter(identitaet(tokenart), protokollierte);

                AuthenticationFailedException fehler = assertThrows(AuthenticationFailedException.class,
                        () -> filter.pruefen(anfrage(anfrageart), kontext(anfrageart)),
                        "%s bei %s".formatted(tokenart, anfrageart));
                Response response = abbildung.nichtAngemeldet(fehler);
                HttpAntwort antwort = new HttpAntwort(response.getStatus(), (String) response.getEntity(),
                        response.getHeaderString("Content-Type"), response.getHeaderString("WWW-Authenticate"),
                        response.getHeaderString("Cache-Control"));
                assertThat(antwort.status()).as("%s bei %s", tokenart, anfrageart).isEqualTo(401);
                assertThat(antwort.rumpf()).contains("\"fehlercode\":\"NICHT_ANGEMELDET\"");
                assertThat(antwort.medientyp()).isEqualTo("application/problem+json");
                assertThat(antwort.challenge()).isEqualTo("Bearer");
                assertThat(antwort.cacheControl()).isNull();
                if (referenz == null) {
                    referenz = antwort;
                }
                assertThat(antwort).as("%s bei %s", tokenart, anfrageart).isEqualTo(referenz);
            }
        }

        assertThat(protokollierte).hasSize(8);
        assertThat(protokollierte).allSatisfy(eintrag -> {
            assertThat(eintrag.mandant()).contains("vhf-gsk");
            assertThat(eintrag.grund()).isEqualTo(Grund.TAILNET);
            assertThat(eintrag.quellAdresse()).contains("192.0.2.10");
        });
        assertThat(protokollierte).extracting(Verweigerung::pfadklasse)
                .containsOnly(Pfadklasse.ABHOLEN, Pfadklasse.ANDERER_PFAD);
    }

    @Test
    void fehlenderEntscheidWirdAbgewiesen() {
        var filter = filter(identitaet(Tokenart.GUELTIG_PASSEND), new ArrayList<>());
        RoutingContext kontext = proxy(RoutingContext.class, (methode, args) -> null);
        assertThrows(AuthenticationFailedException.class,
                () -> filter.pruefen(anfrage(new Anfrageart("POST", "/api/v1/klassifizierung/abholen",
                        "application/json")), kontext));
    }

    private static KlassifizierungsZugangsfilter filter(SecurityIdentity identitaet,
                                                         List<Verweigerung> protokollierte) {
        var quelle = new QuellAdresse(List.of("127.0.0.1/32"));
        HttpServerRequest http = request();
        @SuppressWarnings("unchecked")
        Instance<HttpServerRequest> instance = (Instance<HttpServerRequest>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("isResolvable")) {
                        return true;
                    }
                    return methode.getName().equals("get") ? http : null;
                });
        return new KlassifizierungsZugangsfilter(identitaet,
                (principal, mandant, pfad, grund, adresse) ->
                        protokollierte.add(new Verweigerung(principal, mandant, pfad, grund, adresse)),
                quelle, null, instance);
    }

    private static RoutingContext kontext(Anfrageart anfrageart) {
        var entscheidung = new ZugangRouteFilter.Entscheidung(true, false,
                ZugangRouteFilter.pfadklasse(anfrageart.pfad()));
        return proxy(RoutingContext.class, (methode, args) -> methode.getName().equals("get") ? entscheidung : null);
    }

    private static SecurityIdentity identitaet(Tokenart tokenart) {
        boolean anonym = tokenart == Tokenart.KEIN_TOKEN || tokenart == Tokenart.UNBEKANNTER_TOKEN
                || tokenart == Tokenart.FALSCHES_GEHEIMNIS;
        Object scope = tokenart == Tokenart.GUELTIG_PASSEND ? ApiTokenScope.KLASSIFIZIEREN
                : tokenart == Tokenart.GUELTIG_OHNE_SCOPE ? ApiTokenScope.IMPORT : null;
        Map<String, Object> attribute = Map.of(TokenIdentitaet.MANDANT, "vhf-gsk",
                TokenIdentitaet.SCOPE, scope == null ? "" : scope);
        return proxy(SecurityIdentity.class, (methode, args) -> switch (methode.getName()) {
            case "isAnonymous" -> anonym;
            case "getPrincipal" -> (Principal) () -> "token:abcdefghijkl";
            case "getAttribute" -> attribute.get((String) args[0]);
            case "getRoles" -> Set.of();
            default -> null;
        });
    }

    private static ContainerRequestContext anfrage(Anfrageart anfrageart) {
        URI uri = URI.create("http://archiv.example" + anfrageart.pfad());
        UriInfo uriInfo = proxy(UriInfo.class, (methode, args) -> switch (methode.getName()) {
            case "getPath" -> anfrageart.pfad().substring(1);
            case "getRequestUri" -> uri;
            default -> null;
        });
        return proxy(ContainerRequestContext.class, (methode, args) -> switch (methode.getName()) {
            case "getUriInfo" -> uriInfo;
            case "getMethod" -> anfrageart.methode();
            case "getMediaType" -> anfrageart.medientyp();
            default -> null;
        });
    }

    private static HttpServerRequest request() {
        MultiMap headers = MultiMap.caseInsensitiveMultiMap();
        SocketAddress peer = SocketAddress.inetSocketAddress(8080, "192.0.2.10");
        return proxy(HttpServerRequest.class, (methode, args) -> switch (methode.getName()) {
            case "remoteAddress" -> peer;
            case "headers" -> headers;
            case "getHeader" -> headers.get((String) args[0]);
            default -> null;
        });
    }

    @FunctionalInterface
    private interface Antwort {
        Object auf(java.lang.reflect.Method methode, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, Antwort antwort) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (proxy, methode, args) -> antwort.auf(methode, args));
    }
}
