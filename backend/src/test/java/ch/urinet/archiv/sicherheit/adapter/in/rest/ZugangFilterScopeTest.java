package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.ki.adapter.in.rest.ChatResource;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.application.ErlaubtScope;
import ch.urinet.archiv.sicherheit.application.LeseTokenSicht;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.adapter.in.rest.SteuerExportResource;
import ch.urinet.archiv.steuer.adapter.in.rest.SteuerMarkierungResource;
import ch.urinet.archiv.steuer.adapter.in.rest.SteuerUebersichtResource;
import ch.urinet.archiv.verarbeitung.adapter.in.rest.KlassifizierungResource;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import ch.urinet.archiv.wissen.adapter.in.rest.WissensquellenResource;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.AnfragelimitEreignisMelder;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.ext.web.RoutingContext;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Zweite Absicherung für API-Tokens (Req 2.5): Selbst wenn {@code @RolesAllowed} die Token-Rolle zulässt, lässt der
 * {@link ZugangFilter} ein Token nur an eine Methode mit {@link ErlaubtScope} genau seines Scopes. Ohne Mockito: Proxys.
 */
class ZugangFilterScopeTest {

    private static ProblemAbbildung problemAbbildung() {
        return new ProblemAbbildung(new AnfragelimitEreignisMelder(new SimpleMeterRegistry()));
    }

    private static ZugangFilter testFilter(SecurityIdentity identitaet, MandantAufloesung aufloesung,
                                           Berechtigung berechtigung, TokenWiderruf tokenWiderruf,
                                           Wissensfreischaltung wissen, LeseTokenSicht leseSicht) {
        return testFilter(identitaet, aufloesung, berechtigung, tokenWiderruf, wissen, leseSicht,
                new ZugangRouteFilter.Entscheidung(true, true, null));
    }

    private static ZugangFilter testFilter(SecurityIdentity identitaet, MandantAufloesung aufloesung,
                                           Berechtigung berechtigung, TokenWiderruf tokenWiderruf,
                                           Wissensfreischaltung wissen, LeseTokenSicht leseSicht,
                                           ZugangRouteFilter.Entscheidung entscheidung) {
        RoutingContext kontext = (RoutingContext) Proxy.newProxyInstance(RoutingContext.class.getClassLoader(),
                new Class<?>[]{RoutingContext.class}, (proxy, methode, args) -> methode.getName().equals("get")
                        ? entscheidung : null);
        @SuppressWarnings("unchecked")
        Instance<RoutingContext> instanz = (Instance<RoutingContext>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class},
                (proxy, methode, args) -> methode.getName().equals("get") ? kontext : null);
        return new ZugangFilter(identitaet, aufloesung, berechtigung, tokenWiderruf, wissen, leseSicht, instanz);
    }

    private final List<Optional<Aktion>> verweigert = new ArrayList<>();
    private final ZugangFilter filter = testFilter(tokenIdentitaet(ApiTokenScope.GENERATOR),
            new MandantAufloesung(null, () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")),
                    code -> Optional.of("m_urinet")),
            new Berechtigung((benutzer, id) -> true,
                    (benutzerId, rolle, aktion, dokumentId, grund) -> verweigert.add(aktion)),
            new TokenWiderruf() {
                @Override
                public boolean widerrufen(String benutzer, Instant ausgestellt) {
                    return false;
                }

                @Override
                public void setzen(String benutzer, Instant ab) {
                }

                @Override
                public int aufraeumen(Instant vor) {
                    return 0;
                }
            }, ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> false);

    static class Endpunkte {
        @ErfordertAktion(Aktion.A1)
        @ErlaubtScope(ApiTokenScope.GENERATOR)
        void generator() {
        }

        @ErfordertAktion(Aktion.A1)
        @ErlaubtScope(ApiTokenScope.IMPORT)
        void nurImport() {
        }

        @ErfordertAktion(Aktion.A1)
        void ohneScope() {
        }
    }

    @Test
    void tokenErreichtDieMethodeSeinesScopes() {
        filter.pruefen(ressource("generator"), anfrage());

        assertThat(verweigert).isEmpty();
    }

    @Test
    void tokenOhnePassendenScopeErhaelt403() {
        for (String methode : List.of("ohneScope", "nurImport")) {
            assertThatThrownBy(() -> filter.pruefen(ressource(methode), anfrage())).as(methode)
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
        }
        assertThat(verweigert).containsExactly(Optional.of(Aktion.A1), Optional.of(Aktion.A1));
    }

    @Test
    void klassifizierungsEndpunktErlaubtNurDenEigenenScope() throws NoSuchMethodException {
        Method abholen = KlassifizierungResource.class.getDeclaredMethod("abholen", String.class);
        leseFilter(ApiTokenScope.KLASSIFIZIEREN).pruefen(ressource(abholen), anfrage("POST", null));

        for (ApiTokenScope scope : List.of(ApiTokenScope.GENERATOR, ApiTokenScope.IMPORT, ApiTokenScope.LESEN,
                ApiTokenScope.WEBSEITE_LESEN, ApiTokenScope.WEBSEITE_ERFASSUNG)) {
            assertThatThrownBy(() -> leseFilter(scope).pruefen(ressource(abholen), anfrage("POST", null)))
                    .as(scope.toString())
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
        }
    }

    static class LeseEndpunkte {
        @ErfordertAktion(Aktion.A2)
        @ErlaubtLesen
        void lesen() {
        }

        @AlleArchivRollen
        @ErlaubtLesen
        void artenLesen() {
        }

        @ErfordertAktion(Aktion.A2)
        @ErlaubtScope(ApiTokenScope.LESEN)
        void scopeLesen() {
        }

        @ErfordertAktion(Aktion.A2)
        @ErlaubtLesen
        @ErlaubtScope(ApiTokenScope.LESEN)
        void beides() {
        }
    }

    private record Meldung(Optional<String> benutzer, Optional<ch.urinet.archiv.sicherheit.domain.Rolle> rolle,
                           Optional<Aktion> aktion, Optional<UUID> dokument, Verweigerung.Grund grund) {
    }

    private final List<Meldung> meldungen = new ArrayList<>();
    private final List<Benutzer> gepruefteSicht = new ArrayList<>();
    private final UUID sichtbar = UUID.randomUUID();

    private ZugangFilter leseFilter(ApiTokenScope scope) {
        return leseFilter(scope, new ZugangRouteFilter.Entscheidung(true, true, null));
    }

    private ZugangFilter leseFilter(ApiTokenScope scope, ZugangRouteFilter.Entscheidung entscheidung) {
        return testFilter(tokenIdentitaet(scope),
                new MandantAufloesung(null, () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")),
                        code -> Optional.of("m_urinet")),
                new Berechtigung((benutzer, id) -> true, (benutzerId, rolle, aktion, dokumentId, grund) ->
                        meldungen.add(new Meldung(benutzerId, rolle, aktion, dokumentId, grund))),
                keinWiderruf(), ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> {
                    gepruefteSicht.add(benutzer);
                    return sichtbar.equals(id);
                }, entscheidung);
    }

    @Test
    void klassifizierungVerlangtHinterlegtenTailnetEntscheid() throws NoSuchMethodException {
        Method abholen = KlassifizierungResource.class.getDeclaredMethod("abholen", String.class);
        for (ZugangRouteFilter.Entscheidung entscheidung : java.util.Arrays.asList(
                null, new ZugangRouteFilter.Entscheidung(true, false, null))) {
            assertThatThrownBy(() -> leseFilter(ApiTokenScope.KLASSIFIZIEREN, entscheidung)
                    .pruefen(ressource(abholen), anfrage("POST", null)))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        }
    }

    @Test
    void leseScopeErreichtNurErlaubtLesenUndNieErlaubtScope() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        for (String methode : List.of("generator", "nurImport", "ohneScope")) {
            assertThatThrownBy(() -> lesen.pruefen(ressource(methode), anfrage("GET", null)))
                    .as(methode)
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
        }
        for (String methode : List.of("scopeLesen", "beides")) {
            assertThatThrownBy(() -> lesen.pruefen(leseRessource(methode), anfrage("GET", null)))
                    .as(methode)
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
        }
        assertThat(meldungen).allSatisfy(m -> assertThat(m.rolle()).isEmpty());
    }

    @Test
    void leseScopeNurMitGet() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        lesen.pruefen(leseRessource("lesen"), anfrage("GET", null));
        lesen.pruefen(leseRessource("artenLesen"), anfrage("GET", null));
        assertThat(meldungen).isEmpty();
        for (String verb : List.of("HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "get", "TRACE")) {
            for (String methode : List.of("lesen", "artenLesen")) {
                assertThatThrownBy(() -> lesen.pruefen(leseRessource(methode), anfrage(verb, sichtbar)))
                        .as(verb + " " + methode)
                        .isInstanceOfSatisfying(Verweigerung.class,
                                v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
            }
        }
        assertThat(gepruefteSicht).isEmpty();
    }

    @Test
    void leseTokenOhneZugangswegErhaelt401UndWirdVerweigertProtokolliert() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);

        assertThatThrownBy(() -> lesen.pruefen(leseRessource("artenLesen"),
                anfrageOhneZugangsweg("GET", null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        assertThat(meldungen).containsExactly(new Meldung(Optional.of("api-token:abcdefghijkl"), Optional.empty(),
                Optional.empty(), Optional.empty(), Verweigerung.Grund.ZUGANGSWEG));
    }

    @Test
    void leseTokenMitUngueltigemZugangswegErhaelt401() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        for (String wert : List.of("anderer-weg", "Tailnet", "", "tailnet,tailnet")) {
            assertThatThrownBy(() -> lesen.pruefen(leseRessource("artenLesen"), anfrage("GET", null, wert)))
                    .as(wert).isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        }
        assertThatThrownBy(() -> lesen.pruefen(leseRessource("artenLesen"),
                anfrageMitHeadern("GET", null, List.of("tailnet", "tailnet"))))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
    }

    @Test
    void zugangswegHatVorrangVorMandantWissenUndEndpunkt() throws NoSuchMethodException {
        var aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                throw new MandantVerweigert("test");
            }
        };
        var lesen = testFilter(tokenIdentitaet(ApiTokenScope.LESEN), aufloesung,
                new Berechtigung((benutzer, id) -> true,
                        (benutzerId, rolle, aktion, dokumentId, grund) -> meldungen.add(
                                new Meldung(benutzerId, rolle, aktion, dokumentId, grund))),
                keinWiderruf(), ch.urinet.archiv.wissen.FesteWissensfreischaltung.aus(), (benutzer, id) -> false);
        for (ResourceInfo ziel : List.of(leseRessource("artenLesen"), ressource("ohneScope"),
                ressource(WissensquellenResource.class.getDeclaredMethod("quellen")))) {
            assertThatThrownBy(() -> lesen.pruefen(ziel, anfrageOhneZugangsweg("GET", null)))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        }
        assertThat(meldungen).hasSize(3).allSatisfy(m -> assertThat(m.grund()).isEqualTo(Verweigerung.Grund.ZUGANGSWEG));
    }

    @Test
    void zugangswegHatVorrangVorWissenssperre() throws NoSuchMethodException {
        var lesen = testFilter(tokenIdentitaet(ApiTokenScope.LESEN),
                new MandantAufloesung(null, () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")),
                        code -> Optional.of("m_urinet")),
                new Berechtigung((benutzer, id) -> true, (benutzerId, rolle, aktion, dokumentId, grund) -> {}),
                keinWiderruf(), ch.urinet.archiv.wissen.FesteWissensfreischaltung.aus(), (benutzer, id) -> false);
        ResourceInfo ziel = ressource(WissensquellenResource.class.getDeclaredMethod("quellen"));
        assertThatThrownBy(() -> lesen.pruefen(ziel, anfrageOhneZugangsweg("GET", null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        assertThatThrownBy(() -> lesen.pruefen(ziel, anfrage("GET", null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.WISSEN_NICHT_FREIGESCHALTET));
    }

    @Test
    void leseTokenMitZugangswegErreichtWederChatNochWissen() throws NoSuchMethodException {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        for (Method methode : List.of(ChatResource.class.getDeclaredMethod("gespraeche"),
                WissensquellenResource.class.getDeclaredMethod("quellen"))) {
            assertThatThrownBy(() -> lesen.pruefen(ressource(methode), anfrage("GET", null)))
                    .as(methode.getName())
                    .isInstanceOfSatisfying(Verweigerung.class,
                            fehler -> assertThat(fehler.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
        }
    }

    @Test
    void benutzerUndAndereTokenScopesBrauchenDenLeseZugangswegNicht() {
        filter.pruefen(ressource("generator"), anfrage());
        filter.pruefen(ressource("generator"), anfrage("GET", null));
        benutzerFilter().pruefen(leseRessource("artenLesen"), anfrageOhneZugangsweg("GET", null));
        benutzerFilter().pruefen(leseRessource("artenLesen"), anfrage("GET", null));

        assertThat(verweigert).isEmpty();
    }

    @Test
    void andererScopeNutztDieLeseFreischaltungNicht() {
        for (ApiTokenScope scope : List.of(ApiTokenScope.GENERATOR, ApiTokenScope.IMPORT,
                ApiTokenScope.WEBSEITE_LESEN, ApiTokenScope.WEBSEITE_ERFASSUNG)) {
            ZugangFilter fremd = leseFilter(scope);
            for (String methode : List.of("lesen", "artenLesen")) {
                assertThatThrownBy(() -> fremd.pruefen(leseRessource(methode), anfrage("GET", sichtbar)))
                        .as(scope + " " + methode)
                        .isInstanceOfSatisfying(Verweigerung.class,
                                v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
            }
        }
        assertThat(gepruefteSicht).isEmpty();
    }

    @Test
    void leseScopePrueftDieInhaberSichtVorDemLaden() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        lesen.pruefen(leseRessource("lesen"), anfrage("GET", sichtbar));
        assertThat(gepruefteSicht).containsExactly(new Benutzer("api-token:abcdefghijkl",
                ch.urinet.archiv.sicherheit.domain.Rolle.INHABER));
        assertThat(meldungen).isEmpty();

        UUID fremd = UUID.randomUUID();
        assertThatThrownBy(() -> lesen.pruefen(leseRessource("lesen"), anfrage("GET", fremd)))
                .isInstanceOfSatisfying(Verweigerung.class,
                        v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_GEFUNDEN));
        assertThat(meldungen).containsExactly(new Meldung(Optional.of("api-token:abcdefghijkl"), Optional.empty(),
                Optional.of(Aktion.A2), Optional.of(fremd), Verweigerung.Grund.NICHT_GEFUNDEN));
    }

    @Test
    void leseScopeMitUngueltigerIdErhaelt404() {
        ZugangFilter lesen = leseFilter(ApiTokenScope.LESEN);
        assertThatThrownBy(() -> lesen.pruefen(leseRessource("lesen"), anfrage("GET", "keine-uuid")))
                .isInstanceOfSatisfying(Verweigerung.class,
                        v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_GEFUNDEN));
        assertThat(gepruefteSicht).isEmpty();
    }

    private static TokenWiderruf keinWiderruf() {
        return new TokenWiderruf() {
            @Override
            public boolean widerrufen(String benutzer, Instant ausgestellt) {
                return false;
            }

            @Override
            public void setzen(String benutzer, Instant ab) {
            }

            @Override
            public int aufraeumen(Instant vor) {
                return 0;
            }
        };
    }

    private static ResourceInfo leseRessource(String name) {
        try {
            return ressource(LeseEndpunkte.class.getDeclaredMethod(name));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ContainerRequestContext anfrage(String verb, Object dokumentId) {
        return anfrage(verb, dokumentId, "tailnet");
    }

    private static ContainerRequestContext anfrageOhneZugangsweg(String verb, Object dokumentId) {
        return anfrage(verb, dokumentId, null);
    }

    private static ContainerRequestContext anfrage(String verb, Object dokumentId, String zugangsweg) {
        return anfrageMitHeadern(verb, dokumentId, zugangsweg == null ? List.of() : List.of(zugangsweg));
    }

    private static ContainerRequestContext anfrageMitHeadern(String verb, Object dokumentId, List<String> werte) {
        MultivaluedHashMap<String, String> parameter = new MultivaluedHashMap<>();
        MultivaluedHashMap<String, String> headers = new MultivaluedHashMap<>();
        if (!werte.isEmpty()) {
            headers.put("X-Archiv-Zugangsweg", werte);
        }
        if (dokumentId != null) {
            parameter.add("id", dokumentId.toString());
        }
        return proxy(ContainerRequestContext.class, (m, args) -> switch (m) {
            case "getUriInfo" -> proxy(UriInfo.class, (uriMethode, uriArgs) -> uriMethode.equals("getPathParameters")
                    ? parameter : null);
            case "getMethod" -> verb;
            case "getHeaders" -> headers;
            default -> null;
        });
    }

    @Test
    void widerrufenesBenutzertokenErhaelt401VorDerAktion() {
        TokenWiderruf widerruf = new TokenWiderruf() {
            @Override
            public boolean widerrufen(String benutzer, Instant ausgestellt) {
                return benutzer.equals("benutzer-1") && ausgestellt.equals(Instant.ofEpochSecond(1));
            }

            @Override
            public void setzen(String benutzer, Instant ab) {
            }

            @Override
            public int aufraeumen(Instant vor) {
                return 0;
            }
        };
        var filter = testFilter(benutzerIdentitaet(), new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of("m_urinet")),
                new Berechtigung((benutzer, id) -> true,
                        (benutzerId, rolle, aktion, dokumentId, grund) -> verweigert.add(aktion)), widerruf,
                ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> false);

        assertThatThrownBy(() -> filter.pruefen(ressource("ohneScope"), anfrage()))
                .isInstanceOfSatisfying(FachFehler.class, fehler ->
                        assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ANGEMELDET));
        assertThat(verweigert).isEmpty();
    }

    @Test
    void nachDemWiderrufAusgestelltesTokenBleibtGueltig() {
        Instant ab = Instant.ofEpochSecond(2);
        TokenWiderruf widerruf = new TokenWiderruf() {
            @Override
            public boolean widerrufen(String benutzer, Instant ausgestellt) {
                return ausgestellt.isBefore(ab);
            }

            @Override
            public void setzen(String benutzer, Instant zeit) {
            }

            @Override
            public int aufraeumen(Instant vor) {
                return 0;
            }
        };
        var filter = testFilter(benutzerIdentitaet(3), new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of("m_urinet")),
                new Berechtigung((benutzer, id) -> true,
                        (benutzerId, rolle, aktion, dokumentId, grund) -> verweigert.add(aktion)), widerruf,
                ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> false);

        filter.pruefen(ressource("ohneScope"), anfrage());

        assertThat(verweigert).isEmpty();
    }

    @Test
    void steuermarkierungenVerlangenSteuerUndDokumentrecht() {
        UUID dokumentId = UUID.randomUUID();
        for (String name : List.of("anlegen", "aendern", "gemeinsamAendern", "bestaetigen", "ablehnen")) {
            Method methode = java.util.Arrays.stream(SteuerMarkierungResource.class.getDeclaredMethods())
                    .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
            Aktion steuerrecht = name.equals("bestaetigen") || name.equals("ablehnen") ? Aktion.A31 : Aktion.A30;
            Aktion dokumentrecht = steuerrecht == Aktion.A31 ? Aktion.A7 : Aktion.A6;
            for (Aktion fehlend : List.of(steuerrecht, dokumentrecht)) {
                List<Aktion> geprueft = new ArrayList<>();
                ZugangFilter filter = steuerFilter(fehlend, geprueft, dokumentId);
                assertThatThrownBy(() -> filter.pruefen(ressource(methode), anfrage(dokumentId)))
                        .as("%s ohne %s", name, fehlend)
                        .isInstanceOfSatisfying(Verweigerung.class, v -> {
                            assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT);
                            assertThat(problemAbbildung().fachFehler(v).getStatus()).isEqualTo(403);
                        });
                assertThat(geprueft).contains(fehlend);
            }

            List<Aktion> geprueft = new ArrayList<>();
            steuerFilter(null, geprueft, dokumentId).pruefen(ressource(methode), anfrage(dokumentId));
            assertThat(geprueft).as(name).containsExactly(steuerrecht, dokumentrecht);
            assertThatThrownBy(() -> steuerFilter(null, new ArrayList<>(), dokumentId, false)
                    .pruefen(ressource(methode), anfrage(dokumentId)))
                    .as("%s: unsichtbares Dokument", name)
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        }
    }

    @Test
    void steueruebersichtVerlangtAlleSteuerUndDokumentrechte() {
        for (String name : List.of("verfuegbar", "gemeinsamAendern")) {
            Method methode = java.util.Arrays.stream(SteuerUebersichtResource.class.getDeclaredMethods())
                    .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
            List<Aktion> rechte = name.equals("gemeinsamAendern")
                    ? List.of(Aktion.A30, Aktion.A6, Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4)
                    : List.of(Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4);
            for (Aktion fehlend : rechte) {
                List<Aktion> geprueft = new ArrayList<>();
                assertThatThrownBy(() -> steuerFilter(fehlend, geprueft, UUID.randomUUID())
                        .pruefen(ressource(methode), anfrage()))
                        .as("%s ohne %s", name, fehlend)
                        .isInstanceOfSatisfying(Verweigerung.class,
                                v -> assertThat(v.grund()).isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT));
                assertThat(geprueft).contains(fehlend);
            }
            List<Aktion> geprueft = new ArrayList<>();
            steuerFilter(null, geprueft, UUID.randomUUID()).pruefen(ressource(methode), anfrage());
            assertThat(geprueft).containsExactlyElementsOf(rechte);
        }
    }

    @Test
    void steuerLesenVerlangtA32UndA2SowieDokumentsichtbarkeit() {
        UUID dokumentId = UUID.randomUUID();
        for (String name : List.of("fuerDokument", "aktuell", "historie")) {
            Method methode = java.util.Arrays.stream(SteuerMarkierungResource.class.getDeclaredMethods())
                    .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
            for (Aktion fehlend : List.of(Aktion.A32, Aktion.A2)) {
                assertThatThrownBy(() -> steuerFilter(fehlend, new ArrayList<>(), dokumentId)
                        .pruefen(ressource(methode), anfrage(dokumentId)))
                        .as("%s ohne %s", name, fehlend)
                        .isInstanceOfSatisfying(Verweigerung.class, v ->
                                assertThat(problemAbbildung().fachFehler(v).getStatus()).isEqualTo(403));
            }
            List<Aktion> geprueft = new ArrayList<>();
            steuerFilter(null, geprueft, dokumentId).pruefen(ressource(methode), anfrage(dokumentId));
            assertThat(geprueft).containsExactly(Aktion.A32, Aktion.A2);
            assertThatThrownBy(() -> steuerFilter(null, new ArrayList<>(), dokumentId, false)
                    .pruefen(ressource(methode), anfrage(dokumentId)))
                    .isInstanceOfSatisfying(Verweigerung.class,
                            v -> assertThat(v.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        }
    }

    @Test
    void steueruebersichtVerfuegbarkeitVerlangtAlleRechte() {
        Method methode = java.util.Arrays.stream(SteuerUebersichtResource.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("verfuegbar")).findFirst().orElseThrow();
        for (Aktion fehlend : List.of(Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4)) {
            assertThatThrownBy(() -> steuerFilter(fehlend, new ArrayList<>(), UUID.randomUUID())
                    .pruefen(ressource(methode), anfrage()))
                    .as("verfuegbar ohne %s", fehlend)
                    .isInstanceOfSatisfying(Verweigerung.class, v ->
                            assertThat(problemAbbildung().fachFehler(v).getStatus()).isEqualTo(403));
        }
        List<Aktion> geprueft = new ArrayList<>();
        steuerFilter(null, geprueft, UUID.randomUUID()).pruefen(ressource(methode), anfrage());
        assertThat(geprueft).containsExactly(Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4);
    }

    @Test
    void steueruebersichtLaedtMitJahresfreigabePruefung() {
        Method methode = java.util.Arrays.stream(SteuerUebersichtResource.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("laden")).findFirst().orElseThrow();
        assertThat(methode.isAnnotationPresent(AlleArchivRollen.class)).isTrue();
        assertThat(Set.of(methode.getAnnotation(RolesAllowed.class).value()))
                .containsExactlyInAnyOrder("inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle");
        List<Aktion> geprueft = new ArrayList<>();
        steuerFilter(null, geprueft, UUID.randomUUID()).pruefen(ressource(methode), anfrage());
        assertThat(geprueft).isEmpty();
    }

    @Test
    void steueruebersichtMehrfachaenderungVerlangtA30A6A32UndA2BisA4() {
        Method methode = java.util.Arrays.stream(SteuerUebersichtResource.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("gemeinsamAendern")).findFirst().orElseThrow();
        for (Aktion fehlend : List.of(Aktion.A30, Aktion.A6, Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4)) {
            assertThatThrownBy(() -> steuerFilter(fehlend, new ArrayList<>(), UUID.randomUUID())
                    .pruefen(ressource(methode), anfrage()))
                    .as("gemeinsamAendern ohne %s", fehlend)
                    .isInstanceOfSatisfying(Verweigerung.class, v ->
                            assertThat(problemAbbildung().fachFehler(v).getStatus()).isEqualTo(403));
        }
        List<Aktion> geprueft = new ArrayList<>();
        steuerFilter(null, geprueft, UUID.randomUUID()).pruefen(ressource(methode), anfrage());
        assertThat(geprueft).containsExactly(Aktion.A30, Aktion.A6, Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4);
    }

    @Test
    void steuerexportLaesstJahresfreigabeDemSichtfilterUeber() {
        UUID dokumentId = UUID.randomUUID();
        for (String name : List.of("csv", "xlsx")) {
            Method methode = java.util.Arrays.stream(SteuerExportResource.class.getDeclaredMethods())
                    .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
            assertThat(methode.isAnnotationPresent(AlleArchivRollen.class)).isTrue();
            assertThat(Set.of(methode.getAnnotation(RolesAllowed.class).value()))
                    .containsExactlyInAnyOrder("inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle");
            List<Aktion> geprueft = new ArrayList<>();
            steuerFilter(null, geprueft, dokumentId).pruefen(ressource(methode), anfrage());
            assertThat(geprueft).isEmpty();
        }
    }

    private ZugangFilter steuerFilter(Aktion fehlend, List<Aktion> geprueft, UUID dokumentId) {
        return steuerFilter(fehlend, geprueft, dokumentId, true);
    }

    private ZugangFilter steuerFilter(Aktion fehlend, List<Aktion> geprueft, UUID dokumentId, boolean sichtbar) {
        Berechtigung rechte = new Berechtigung((benutzer, id) -> sichtbar,
                (benutzerId, rolle, aktion, id, grund) -> verweigert.add(aktion)) {
            @Override
            public void aktion(Benutzer benutzer, Aktion aktion) {
                geprueft.add(aktion);
                if (aktion == fehlend) {
                    ohneZugang(Optional.of(benutzer.id()), Optional.of(benutzer.rolle()), Optional.of(aktion));
                }
                super.aktion(benutzer, aktion);
            }

            @Override
            public void dokumentAktion(Benutzer benutzer, Aktion aktion, UUID id) {
                assertThat(id).isEqualTo(dokumentId);
                geprueft.add(aktion);
                if (aktion == fehlend) {
                    ohneZugang(Optional.of(benutzer.id()), Optional.of(benutzer.rolle()), Optional.of(aktion));
                }
                super.dokumentAktion(benutzer, aktion, id);
            }
        };
        TokenWiderruf keinWiderruf = new TokenWiderruf() {
            @Override
            public boolean widerrufen(String benutzer, Instant ausgestellt) {
                return false;
            }

            @Override
            public void setzen(String benutzer, Instant ab) {
            }

            @Override
            public int aufraeumen(Instant vor) {
                return 0;
            }
        };
        return testFilter(benutzerIdentitaet(), new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of("m_urinet")),
                rechte, keinWiderruf, ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> false);
    }

    private static ResourceInfo ressource(String name) {
        Method methode;
        try {
            methode = Endpunkte.class.getDeclaredMethod(name);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
        return ressource(methode);
    }

    private static ResourceInfo ressource(Method methode) {
        return proxy(ResourceInfo.class, (m, args) -> m.equals("getResourceMethod") ? methode : null);
    }

    private static ContainerRequestContext anfrage() {
        return anfrage(null);
    }

    private static ContainerRequestContext anfrage(UUID dokumentId) {
        MultivaluedHashMap<String, String> parameter = new MultivaluedHashMap<>();
        if (dokumentId != null) {
            parameter.add("id", dokumentId.toString());
        }
        return proxy(ContainerRequestContext.class, (m, args) -> m.equals("getUriInfo")
                ? proxy(UriInfo.class, (uriMethode, uriArgs) -> uriMethode.equals("getPathParameters")
                        ? parameter : null)
                : null);
    }

    private static SecurityIdentity tokenIdentitaet(ApiTokenScope scope) {
        Principal principal = () -> "api-token:abcdefghijkl";
        return proxy(SecurityIdentity.class, (m, args) -> switch (m) {
            case "isAnonymous" -> false;
            case "getPrincipal" -> principal;
            case "getAttribute" -> TokenIdentitaet.SCOPE.equals(args[0]) ? scope : null;
            case "getRoles" -> java.util.Set.of(scope.rolle());
            default -> null;
        });
    }

    private static SecurityIdentity benutzerIdentitaet() {
        return benutzerIdentitaet(1);
    }

    private static SecurityIdentity benutzerIdentitaet(long ausgestellt) {
        JsonWebToken jwt = proxy(JsonWebToken.class, (m, args) -> switch (m) {
            case "getName" -> "benutzer-1";
            case "getIssuedAtTime" -> ausgestellt;
            default -> null;
        });
        return proxy(SecurityIdentity.class, (m, args) -> switch (m) {
            case "isAnonymous" -> false;
            case "getPrincipal" -> jwt;
            case "getAttribute" -> null;
            case "getRoles" -> java.util.Set.of("inhaber");
            default -> null;
        });
    }

    private ZugangFilter benutzerFilter() {
        return testFilter(benutzerIdentitaet(), new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of("m_urinet")),
                new Berechtigung((benutzer, id) -> true,
                        (benutzerId, rolle, aktion, dokumentId, grund) -> verweigert.add(aktion)),
                keinWiderruf(), ch.urinet.archiv.wissen.FesteWissensfreischaltung.ein(), (benutzer, id) -> false);
    }

    interface Antwort {
        Object auf(String methode, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> typ, Antwort antwort) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ},
                (p, methode, args) -> antwort.auf(methode.getName(), args));
    }
}
