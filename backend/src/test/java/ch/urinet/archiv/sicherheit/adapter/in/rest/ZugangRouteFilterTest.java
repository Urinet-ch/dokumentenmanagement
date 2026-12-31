package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.EndpunktWaechterTest;
import ch.urinet.archiv.sicherheit.EndpunktWaechterTest.InventarEndpunkt;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-16")
class ZugangRouteFilterTest {

    private record TokenProbe(String art, String wert) {
    }

    private record AnfrageProbe(String art, String methode, String pfad, String medientyp) {
    }

    private final HttpClient client = HttpClient.newHttpClient();
    private Vertx vertx;
    private ZugangZustandCache cache;
    private int kennzahl;
    private int weitergereicht;
    private String weitergereichterZugangsweg;

    @AfterEach
    void schliessen() throws Exception {
        if (vertx != null) {
            vertx.close().toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    @Tag("req-6.3")
    void fehlenderZustandSperrtMitNeutralerAntwort() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.empty());

        for (String pfad : List.of("/", "/index.html", "/app.js", "/api/v1/dokumentarten", "/public/v1/chat")) {
            assertNeutral(abrufen(port, pfad, List.of(), null));
        }
    }

    @Test
    @Tag("req-5.3")
    void nurDasEinzelneMerkmalVomVertrauenswuerdigenPeerErlaubtDenTailnetWeg() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), "203.0.113.17").statusCode()).isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet", "tailnet"), null).statusCode())
                .isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of("tailnet"), null).statusCode()).isEqualTo(200);
    }

    @Test
    @Tag("req-6.4")
    void ausnahmeWebseitenUndLivenessSindBegrenzt() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));

        assertThat(abrufen(port, "/public/v1/chat", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/live", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/ready", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/metrics", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/openapi", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/swagger-ui/", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/q/health/startup", List.of(), null).statusCode()).isEqualTo(403);

        int ohneAusnahme = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));
        assertThat(abrufen(ohneAusnahme, "/public/v1/chat", List.of(), null).statusCode()).isEqualTo(403);
        assertThat(abrufen(ohneAusnahme, "/", List.of(), null).statusCode()).isEqualTo(403);
        assertThat(abrufen(ohneAusnahme, "/index.html", List.of(), null).statusCode()).isEqualTo(403);
    }

    @Test
    @Tag("req-6.4")
    void kodierteTrennzeichenUnterWebseitenAusnahmenWerdenAbgelehnt() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));

        for (String pfad : List.of(
                "/public/v1%2Fchat",
                "/public/v1/%2e%2e/chat",
                "/public/v1/%252e%252e/chat",
                "/api/v1/public/v1%2fchat",
                "/api/v1/public/v1/%2e%2e/chat")) {
            assertNeutral(abrufen(port, pfad, List.of(), null));
        }
    }

    @Test
    @Tag("req-6.8")
    void segmentparameterErlaubenKeineAusnahme() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));

        for (String pfad : List.of("/q/health/live;parameter", "/q/health/live%3Bparameter",
                "/public/v1/chat;parameter", "/public/v1/chat%3Bparameter")) {
            assertNeutral(abrufen(port, pfad, List.of(), null));
        }
    }

    @Test
    void klassifizierungWirdOhneSchalterNurZurAuthentisierungWeitergereicht() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)));

        assertThat(abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(abrufen(port, "/api/v1/klassifizierung/abholen", List.of("tailnet"), null).statusCode())
                .isEqualTo(200);
        assertThat(kennzahl).isZero();
        assertThat(weitergereicht).isEqualTo(2);
    }

    @Test
    void entscheidungWirdNachInternerWeiterleitungErneutErmittelt() throws Exception {
        int port = startenMitWeiterleitung(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)),
                "/q/health/live", "/api/v1/klassifizierung/abholen", true);

        assertThat(abrufen(port, "/q/health/live", List.of(), null).statusCode()).isEqualTo(401);
        assertThat(kennzahl).isEqualTo(1);
    }

    @Test
    @Tag("req-9.1")
    void abweisungWirdNachWeiterleitungZwischenKlassifizierungspfadenEinmalGezaehltUndVereinheitlicht()
            throws Exception {
        int port = startenMitWeiterleitung(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)),
                "/api/v1/klassifizierung/abholen",
                "/api/v1/klassifizierung/00000000-0000-0000-0000-000000000000/vorschlag", true);

        HttpResponse<String> weitergeleitet = abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null);
        assertThat(weitergeleitet.statusCode()).isEqualTo(401);
        assertThat(kennzahl).isEqualTo(1);

        HttpResponse<String> direkt = abrufen(port,
                "/api/v1/klassifizierung/00000000-0000-0000-0000-000000000000/vorschlag", List.of(), null);
        assertThat(direkt.statusCode()).isEqualTo(401);
        assertThat(kennzahl).isEqualTo(2);
        for (String kopf : List.of("Content-Length", "Content-Type", "WWW-Authenticate", "Connection")) {
            assertThat(weitergeleitet.headers().firstValue(kopf))
                    .as("Kopfzeile %s nach der Weiterleitung", kopf)
                    .isEqualTo(direkt.headers().firstValue(kopf));
        }
    }

    @Test
    void weitergeleiteteAnfrageZaehltNichtAlsAbweisung() throws Exception {
        int port = startenMitWeiterleitung(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)),
                "/api/v1/klassifizierung/abholen", "/api/v1/dokumentarten", false);

        assertThat(abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null).statusCode()).isEqualTo(200);
        assertThat(kennzahl).isZero();
    }

    @Test
    @Tag("req-9.1")
    void klassifizierungsAntwortenMit400Oder413ZaehlenNichtAlsZugangssperre() throws Exception {
        for (int status : List.of(400, 413)) {
            int port = startenMitKlassifizierungsAntwort(List.of("127.0.0.1/32"),
                    Optional.of(einstellung(false, false)), status);

            assertThat(abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null).statusCode())
                    .isEqualTo(status);
            assertThat(kennzahl).isZero();
        }
    }

    @Test
    @Tag("req-6.3")
    void klassifizierungWirdImNurTailnetModusVorDerAuthentisierungAbgewiesen() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        assertNeutral(abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null));
        assertThat(kennzahl).isEqualTo(1);
        assertThat(weitergereicht).isZero();
    }

    @Test
    @Tag("req-6.3")
    void unbekannterSchalterzustandBleibtGeschlossenAuchAufKlassifizierungspfaden() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.empty());

        assertNeutral(abrufen(port, "/api/v1/klassifizierung/abholen", List.of(), null));
        assertThat(kennzahl).isEqualTo(1);
        assertThat(weitergereicht).isZero();
    }

    @Test
    @Tag("req-6.3")
    void schalterWeistKlassifizierungAbOderReichtSieWeiter() throws Exception {
        ApiToken bekannt = ApiToken.neu(new SecureRandom());
        ApiToken fremd = ApiToken.neu(new SecureRandom());
        List<TokenProbe> tokens = List.of(
                new TokenProbe("keines", null),
                new TokenProbe("unbekannt", fremd.text()),
                new TokenProbe("falsches-geheimnis", ApiToken.lesen(
                        "ua_" + bekannt.id() + "_" + fremd.geheimnis()).orElseThrow().text()),
                new TokenProbe("passender-scope", bekannt.text()),
                new TokenProbe("anderer-scope", bekannt.text()));
        List<AnfrageProbe> anfragen = List.of(
                new AnfrageProbe("passend", "POST", "/api/v1/klassifizierung/abholen",
                        "application/json"),
                new AnfrageProbe("falsche-methode", "GET", "/api/v1/klassifizierung/abholen",
                        "application/json"),
                new AnfrageProbe("falscher-medientyp", "POST", "/api/v1/klassifizierung/abholen",
                        "text/plain"),
                new AnfrageProbe("unbekannter-unterpfad", "POST", "/api/v1/klassifizierung/unbekannt/weiter",
                        "application/json"));

        for (boolean nurTailnet : List.of(false, true)) {
            kennzahl = 0;
            weitergereicht = 0;
            int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(nurTailnet, false)));
            for (TokenProbe token : tokens) {
                for (AnfrageProbe anfrage : anfragen) {
                    HttpResponse<String> antwort = abrufen(port, anfrage, token);
                    assertThat(antwort.statusCode()).as("%s / %s / nurTailnet=%s",
                            token.art(), anfrage.art(), nurTailnet).isEqualTo(nurTailnet ? 403 : 200);
                    if (nurTailnet) {
                        assertNeutral(antwort);
                    }
                }
            }
            assertThat(kennzahl).as("Verweigerungskennzahl, nurTailnet=%s", nurTailnet)
                    .isEqualTo(nurTailnet ? 20 : 0);
            assertThat(weitergereicht).as("Weiterleitungen, nurTailnet=%s", nurTailnet)
                    .isEqualTo(nurTailnet ? 0 : 20);
        }
    }

    @Test
    void nichtVertrauenswuerdigerPeerKannTailnetNichtVortaeuschen() throws Exception {
        int port = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(false, false)));
        String token = ApiToken.neu(new SecureRandom()).text();

        assertThat(abrufenMitToken(port, "/api/v1/klassifizierung/abholen", List.of("tailnet"), token).statusCode())
                .isEqualTo(200);
        assertThat(weitergereichterZugangsweg).isNull();
        assertThat(kennzahl).isZero();
    }

    @Test
    void seitenrouteErlaubtNurNummernUndDieLetzteSeite() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)));
        String seiten = "/api/v1/klassifizierung/" + UUID.randomUUID() + "/seiten/";

        for (String seite : List.of("1", "20", "letzte")) {
            assertThat(abrufen(port, seiten + seite, List.of("tailnet"), null).statusCode()).as(seite).isEqualTo(200);
        }
        for (String seite : List.of("", "Letzte", "letzte/", "letzte/1", "letzte1", "1letzte", "erste", "letzt%65")) {
            assertThat(abrufen(port, seiten + seite, List.of("tailnet"), null).statusCode()).as(seite).isEqualTo(404);
        }
        assertThat(ZugangRouteFilter.pfadklasse(seiten + "letzte")).isEqualTo(Pfadklasse.SEITE);
        assertThat(ZugangRouteFilter.pfadklasse(seiten + "letzte1")).isEqualTo(Pfadklasse.ANDERER_PFAD);
    }

    @Test
    void jedeKlassifizierungsrouteAusDemCodeWirdVomEchtenFilterErkannt() throws Exception {
        List<InventarEndpunkt> routen = EndpunktWaechterTest.inventarEndpunkte().stream()
                .filter(e -> e.pfad().startsWith("/api/v1/klassifizierung/"))
                .toList();
        assertThat(routen).as("Klassifizierungsrouten aus dem Ressourcen-Code").isNotEmpty();
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        for (InventarEndpunkt route : routen) {
            String pfad = route.pfad()
                    .replace("{sperre}", "00000000-0000-0000-0000-000000000000")
                    .replace("{nr}", "letzte");
            HttpResponse<String> antwort = abrufen(port, route.methode(), pfad, List.of("tailnet"));
            assertThat(antwort.statusCode()).as("%s %s", route.methode(), route.pfad()).isEqualTo(200);
        }

        assertThat(abrufen(port, "GET", "/api/v1/klassifizierung/00000000-0000-0000-0000-000000000000/"
                + "nicht-im-filter", List.of("tailnet")).statusCode()).isEqualTo(404);
    }

    @Test
    void alleOeffentlichenWebseitenroutenAusDemCodeErreichenDieFilterausnahme() throws Exception {
        List<InventarEndpunkt> routen = EndpunktWaechterTest.inventarEndpunkte().stream()
                .filter(e -> e.pfad().startsWith("/public/v"))
                .toList();
        assertThat(routen).as("öffentliche Webseitenrouten aus dem Ressourcen-Code").isNotEmpty();
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));

        for (InventarEndpunkt route : routen) {
            String pfad = route.pfad().replaceAll("\\{[^{}]+}", "probe");
            HttpResponse<String> extern = abrufen(port, route.methode(), pfad, List.of());
            assertThat(extern.statusCode()).as("%s %s (extern)", route.methode(), route.pfad()).isEqualTo(200);

            String intern = "/api/v1" + pfad;
            HttpResponse<String> reroute = abrufen(port, route.methode(), intern, List.of());
            assertThat(reroute.statusCode()).as("%s %s (intern)", route.methode(), route.pfad()).isEqualTo(200);
        }
    }

    @Test
    void nichtKanonischeKlassifizierungspfadeWerdenImTailnetAbgewiesen() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)));
        List<String> pfade = List.of(
                "/api/v1/klassifizierung%2Fabholen",
                "/api/v1/klassifizierung/%2e%2e/klassifizierung/abholen",
                "/api/v1/klassifizierung;segment/abholen",
                "/api/v1/klassifizierung/00000000-0000-0000-0000-000000000000/vorschlag/extra");

        for (String pfad : pfade) {
            assertThat(abrufen(port, pfad, List.of(), null).statusCode()).isEqualTo(200);
        }
        for (String pfad : pfade) {
            assertThat(abrufen(port, pfad, List.of("tailnet"), null).statusCode()).as(pfad).isEqualTo(404);
        }
    }

    @Test
    void abweisungenWerdenNurAlsKennzahlErfasstBisDieAuthentisierungEinTokenZuordnenKann() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));

        assertThat(abrufen(port, "/api/v1/klassifizierung/abholen?token=synthetisch-geheim",
                List.of("synthetischer-header"), "203.0.113.17").statusCode()).isEqualTo(403);
        assertThat(abrufen(port, "/api/v1/dokumentarten?token=synthetisch-geheim",
                List.of(), "203.0.113.17").statusCode()).isEqualTo(403);

        assertThat(kennzahl).isEqualTo(2);
    }

    @Test
    @Tag("req-4.1")
    @Tag("req-4.3")
    @Tag("req-5.3")
    @Tag("req-8.1")
    @Tag("req-8.2")
    void nichtVertrauenswuerdigerPeerKannTailnetUndWebseitenAusnahmeNichtVortaeuschen() throws Exception {
        int vertrauenswuerdigerPort = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, true)));
        int andererPeerPort = starten(List.of("192.0.2.1/32"), Optional.of(einstellung(true, true)));

        HttpResponse<String> ohneMerkmal = abrufen(vertrauenswuerdigerPort,
                "/api/v1/dokumentarten", List.of(), null);
        HttpResponse<String> gefaelschteTailnetQuelle = abrufen(andererPeerPort,
                "/api/v1/dokumentarten", List.of("tailnet"), "192.0.2.1", "192.0.2.1");
        HttpResponse<String> gefaelschterWebseitenaufruf = abrufen(andererPeerPort,
                "/public/v1/chat", List.of("tailnet"), "192.0.2.1", "192.0.2.1");

        assertNeutral(ohneMerkmal);
        assertNeutral(gefaelschteTailnetQuelle);
        assertNeutral(gefaelschterWebseitenaufruf);
        assertThat(gefaelschteTailnetQuelle.statusCode()).isEqualTo(ohneMerkmal.statusCode());
        assertThat(gefaelschteTailnetQuelle.headers().firstValue("Content-Type"))
                .isEqualTo(ohneMerkmal.headers().firstValue("Content-Type"));
        assertThat(gefaelschteTailnetQuelle.body()).isEqualTo(ohneMerkmal.body());
    }

    @Test
    @Tag("req-6.3")
    @Tag("req-8.1")
    void gesperrterModusErfasstPwaApiDateienUndWebseitenpfade() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)));
        List<String> pfade = List.of("/", "/index.html", "/assets/app.js", "/api/v1/dokumentarten",
                "/api/v1/dokumente/" + UUID.randomUUID() + "/datei", "/public/v1/chat",
                "/api/v1/public/chat");

        for (String pfad : pfade) {
            assertNeutral(abrufen(port, pfad, List.of(), null));
        }
    }

    @Test
    @Tag("req-6.3")
    void geaenderterSchalterWirktAufDenNaechstenAufruf() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(false, false)));

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), null).statusCode()).isEqualTo(200);
        cache.veroeffentlichen(einstellung(true, false));

        assertNeutral(abrufen(port, "/api/v1/dokumentarten", List.of(), null));
    }

    @Test
    @Tag("req-10.2")
    void notausUebersteuertDenGespeichertenSchalterAuchBeiExternerAnfrage() throws Exception {
        int port = starten(List.of("127.0.0.1/32"), Optional.of(einstellung(true, false)), true);

        assertThat(abrufen(port, "/api/v1/dokumentarten", List.of(), null).statusCode()).isEqualTo(200);
    }

    private int starten(List<String> proxyNetze, Optional<ZugangEinstellung> stand) throws Exception {
        return starten(proxyNetze, stand, false);
    }

    private int starten(List<String> proxyNetze, Optional<ZugangEinstellung> stand, boolean notaus) throws Exception {
        return starten(proxyNetze, stand, notaus, null, null, 200);
    }

    private int startenMitWeiterleitung(List<String> proxyNetze, Optional<ZugangEinstellung> stand,
                                        String von, String nach, boolean authentisierungAbweisen)
            throws Exception {
        return starten(proxyNetze, stand, false, von, nach, authentisierungAbweisen ? 401 : 200);
    }

    private int startenMitKlassifizierungsAntwort(List<String> proxyNetze, Optional<ZugangEinstellung> stand,
                                                   int status) throws Exception {
        return starten(proxyNetze, stand, false, null, null, status);
    }

    private int starten(List<String> proxyNetze, Optional<ZugangEinstellung> stand, boolean notaus,
                        String weiterleitungVon, String weiterleitungNach, int klassifizierungsStatus)
            throws Exception {
        if (vertx == null) {
            vertx = Vertx.vertx();
        }
        ZugangEinstellungPort port = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return stand.orElseThrow();
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet,
                                     boolean ausnahmeWebseiten, String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        cache = new ZugangZustandCache(port, notaus);
        stand.ifPresent(cache::veroeffentlichen);
        Router router = Router.router(vertx);
        new ZugangRouteFilter(cache, new TailnetWeg(new QuellAdresse(proxyNetze)), () -> kennzahl++).einrichten(router);
        if (weiterleitungVon != null) {
            router.route(weiterleitungVon).handler(kontext -> kontext.reroute(weiterleitungNach));
        }
        router.route().handler(kontext -> {
            weitergereichterZugangsweg = kontext.request().headers().get(TailnetIdentitaet.ZUGANGSWEG);
            weitergereicht++;
            ZugangRouteFilter.Entscheidung entscheidung = kontext.get(ZugangRouteFilter.ENTSCHEIDUNG);
            if (entscheidung.klassifizierung() && !entscheidung.tailnet() && klassifizierungsStatus != 200) {
                kontext.response().setStatusCode(klassifizierungsStatus).end();
                return;
            }
            kontext.response().setStatusCode(200).end("ok");
        });
        return vertx.createHttpServer().requestHandler(router).listen(0, "127.0.0.1")
                .toCompletionStage().toCompletableFuture().get(10, TimeUnit.SECONDS).actualPort();
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp)
            throws Exception {
        return abrufen(port, pfad, merkmale, realIp, null);
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp,
                                          String forwardedFor) throws Exception {
        return abrufen(port, pfad, merkmale, realIp, forwardedFor, null);
    }

    private HttpResponse<String> abrufenMitToken(int port, String pfad, List<String> merkmale, String token)
            throws Exception {
        return abrufen(port, pfad, merkmale, null, null, token);
    }

    private HttpResponse<String> abrufen(int port, String methode, String pfad, List<String> merkmale)
            throws Exception {
        HttpRequest.Builder anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pfad));
        merkmale.forEach(merkmal -> anfrage.header("X-Archiv-Zugangsweg", merkmal));
        return client.send(anfrage.method(methode, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> abrufen(int port, String pfad, List<String> merkmale, String realIp,
                                          String forwardedFor, String token) throws Exception {
        HttpRequest.Builder anfrage = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + pfad));
        merkmale.forEach(merkmal -> anfrage.header("X-Archiv-Zugangsweg", merkmal));
        if (realIp != null) {
            anfrage.header("X-Real-Ip", realIp);
        }
        if (forwardedFor != null) {
            anfrage.header("X-Forwarded-For", forwardedFor);
        }
        if (token != null) {
            anfrage.header("Authorization", "Bearer " + token);
        }
        return client.send(anfrage.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> abrufen(int port, AnfrageProbe anfrage, TokenProbe token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                URI.create("http://127.0.0.1:" + port + anfrage.pfad()));
        if (token.wert() != null) {
            builder.header("Authorization", "Bearer " + token.wert());
        }
        if (anfrage.medientyp() != null) {
            builder.header("Content-Type", anfrage.medientyp());
        }
        HttpRequest request = builder.method(anfrage.methode(), HttpRequest.BodyPublishers.noBody()).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static void assertNeutral(HttpResponse<String> antwort) {
        assertThat(antwort.statusCode()).isEqualTo(403);
        assertThat(antwort.body()).isEqualTo("Forbidden");
        assertThat(antwort.headers().firstValue("Content-Type")).contains("text/plain");
        assertThat(antwort.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(antwort.headers().firstValue("Set-Cookie")).isEmpty();
    }

    private static ZugangEinstellung einstellung(boolean nurTailnet, boolean ausnahmeWebseiten) {
        return new ZugangEinstellung(1, nurTailnet, ausnahmeWebseiten, Optional.empty(), Instant.EPOCH);
    }
}
