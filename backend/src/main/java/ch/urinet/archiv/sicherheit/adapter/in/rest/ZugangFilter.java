package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Grund;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Pfadklasse;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.application.ErlaubtScope;
import ch.urinet.archiv.sicherheit.application.LeseToken;
import ch.urinet.archiv.sicherheit.application.LeseTokenSicht;
import ch.urinet.archiv.sicherheit.application.NichtDokumentbezogen;
import ch.urinet.archiv.sicherheit.application.Oeffentlich;
import ch.urinet.archiv.sicherheit.application.TokenWiderruf;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.application.WebseitenErfassungAktion;
import ch.urinet.archiv.sicherheit.application.WebseitenZugang;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import ch.urinet.archiv.wissen.application.Wissenspfade;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ResourceInfo;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Prüft jede Anfrage an einen Endpunkt, bevor Daten gelesen werden (Req 1.3, 2.2, 2.6): gültiger, aktiver Mandant aus
 * dem Token, eine Archiv-Rolle (die stärkste gilt) und – bei {@link ErfordertAktion} – das Recht der Aktion nach der
 * Rechtematrix. Bei dokumentbezogenen Aktionen (A2–A10, A16), ausser bei {@link NichtDokumentbezogen}, mit Pfad-Parameter
 * {@code id} gilt 404 vor 403
 * ({@link Berechtigung#dokumentAktion}); {@code @RolesAllowed} lässt dort alle Archiv-Rollen zu. Ein Endpunkt ohne
 * Erklärung ({@link ErfordertAktion}, {@link AlleArchivRollen}, {@link Oeffentlich}) antwortet 403 (fail closed);
 * {@code EndpunktWaechterTest} verlangt die Erklärung schon im Build. Ohne gültigen Mandanten antwortet er 403
 * {@code MANDANT_FEHLT}; jede Verweigerung meldet {@link Berechtigung} (Zugriffsprotokoll, Req 10.7).
 * <p>
 * Ein API-Token (Attribut {@link TokenIdentitaet#SCOPE}, Req 2.5) hat keine Archiv-Rolle. Klassifizierungstokens
 * verlangen vorgängig den Tailnet-Zugangsweg; danach zählt nur, ob die Methode mit {@link ErlaubtScope} genau ihren
 * Scope erlaubt. Webseiten-Schlüssel verwenden {@link WebseitenZugang}; sonst 403 {@code NICHT_ERLAUBT}.
 * <p>
 * Lese-Token (Scope {@code lesen}, Spec 15, Req 1.2–1.5, 4.1–4.4): nur an Methoden mit {@link ErlaubtLesen} und nur mit
 * {@code GET} (auch {@code HEAD} → 403); {@link ErlaubtScope} gilt für diesen Scope nie. Bei einer dokumentbezogenen
 * Aktion mit Pfad-Parameter {@code id} prüft der Filter vor dem Laden die Inhaber-Sicht im Mandanten des Tokens
 * ({@link LeseTokenSicht}); fremde, unbekannte, unsichtbare und verworfene Dokumente ergeben gleich 404.
 * <p>
 * Wissensbasis (Spec 04, Req 22.6): Gehört die Pfadvorlage zur Wissensbasis ({@link Wissenspfade}) und ist Wissen für
 * den Mandanten nicht freigeschaltet ({@link Wissensfreischaltung}), antwortet der Filter nach der Anmeldung (401, auch
 * widerrufene Sitzung) und vor Rechtematrix, Dokumentprüfung (404) und Laden von Daten mit 403
 * {@code WISSEN_NICHT_FREIGESCHALTET}, für Rollen und API-Tokens gleich.
 */
public class ZugangFilter {

    static final String DOKUMENT_ID = "id";
    static final String ZUGANGSWEG_HEADER = "X-Archiv-Zugangsweg";

    private final SecurityIdentity identitaet;
    private final MandantAufloesung aufloesung;
    private final Berechtigung berechtigung;
    private final TokenWiderruf tokenWiderruf;
    private final Wissensfreischaltung wissen;
    private final LeseTokenSicht leseSicht;
    private final KlassifizierungsZugangsverweigerung klassifizierungsProtokoll;
    private static final Map<Method, Boolean> WISSENSPFAD = new ConcurrentHashMap<>();

    @Inject
    public ZugangFilter(SecurityIdentity identitaet, MandantAufloesung aufloesung, Berechtigung berechtigung,
                        TokenWiderruf tokenWiderruf, Wissensfreischaltung wissen, LeseTokenSicht leseSicht,
                        KlassifizierungsZugangsverweigerung klassifizierungsProtokoll) {
        this.identitaet = identitaet;
        this.aufloesung = aufloesung;
        this.berechtigung = berechtigung;
        this.tokenWiderruf = tokenWiderruf;
        this.wissen = wissen;
        this.leseSicht = leseSicht;
        this.klassifizierungsProtokoll = klassifizierungsProtokoll;
    }

    @ServerRequestFilter
    public void pruefen(ResourceInfo ressource, ContainerRequestContext anfrage) {
        Method methode = ressource.getResourceMethod();
        if (methode == null || methode.isAnnotationPresent(Oeffentlich.class)) {
            return;
        }
        // Benutzer-ID = Claim sub (quarkus.oidc.token.principal-claim); fehlt er, kein Zugang
        Optional<String> benutzerId = identitaet.isAnonymous() ? Optional.empty()
                : Optional.ofNullable(identitaet.getPrincipal().getName()).filter(id -> !id.isBlank());
        ErfordertAktion erklaerung = methode.getAnnotation(ErfordertAktion.class);
        Optional<Aktion> aktion = Optional.ofNullable(erklaerung).map(ErfordertAktion::value);
        Object scope = identitaet.getAttribute(TokenIdentitaet.SCOPE);
        if (LeseToken.ist(scope)) {
            zugangswegPruefen(anfrage.getHeaders().get(ZUGANGSWEG_HEADER), benutzerId, aktion, berechtigung);
        } else if (scope == ApiTokenScope.KLASSIFIZIEREN
                && !hatZugangsweg(anfrage.getHeaders().get(ZUGANGSWEG_HEADER))) {
            klassifizierungsProtokoll.verweigert(benutzerId, pfadklasse(anfrage), Grund.TAILNET);
            throw new FachFehler(Fehlercode.NICHT_ANGEMELDET);
        }
        MandantCode mandant = null;
        try {
            mandant = aufloesung.pruefen();
        } catch (MandantVerweigert e) {
            berechtigung.ohneMandant(benutzerId);
        }
        WebseitenZugang webseitenZugang = methode.getAnnotation(WebseitenZugang.class);
        if (webseitenZugang != null) {
            if (benutzerId.isEmpty() || !(scope instanceof ch.urinet.archiv.sicherheit.domain.ApiTokenScope tokenScope)
                    || !webseitenScopePasst(webseitenZugang, tokenScope)) {
                berechtigung.ohneZugang(benutzerId, Optional.empty(), aktion);
                return;
            }
            if (webseitenZugang.value() == WebseitenZugang.Art.ERFASSUNG) {
                WebseitenErfassungAktion webseitenAktion = methode.getAnnotation(WebseitenErfassungAktion.class);
                if (webseitenAktion == null) {
                    berechtigung.ohneZugang(benutzerId, Optional.of(Rolle.GESCHAEFTSSTELLE), Optional.empty());
                    return;
                }
                berechtigung.webseitenErfassung(new Benutzer(benutzerId.get(), Rolle.GESCHAEFTSSTELLE),
                        webseitenAktion.value(), methode.isAnnotationPresent(NichtDokumentbezogen.class) ? null
                                : anfrage.getUriInfo().getPathParameters().getFirst(DOKUMENT_ID));
            }
            return;
        }
        if (scope != null) {
            if (benutzerId.isPresent()) {
                wissenPruefen(ressource, mandant);
            }
            if (LeseToken.ist(scope)) {
                lesenPruefen(methode, anfrage, benutzerId, aktion);
                return;
            }
            scopePruefen(methode, scope, benutzerId, aktion);
            return;
        }
        Optional<Rolle> rolle = Rolle.ausRealmRollen(identitaet.getRoles());
        if (rolle.isEmpty() || benutzerId.isEmpty()) {
            berechtigung.ohneZugang(benutzerId, rolle, aktion);
            return;
        }
        sitzungPruefen(identitaet, tokenWiderruf, benutzerId.get());
        wissenPruefen(ressource, mandant);
        if (aktion.isPresent()) {
            Benutzer benutzer = new Benutzer(benutzerId.get(), rolle.get());
            String dokumentId = methode.isAnnotationPresent(NichtDokumentbezogen.class) ? null
                    : anfrage.getUriInfo().getPathParameters().getFirst(DOKUMENT_ID);
            aktion(benutzer, aktion.get(), dokumentId);
            for (Aktion zusaetzlich : erklaerung.zusaetzlich()) {
                aktion(benutzer, zusaetzlich, dokumentId);
            }
        } else if (!methode.isAnnotationPresent(AlleArchivRollen.class)) {
            berechtigung.ohneZugang(benutzerId, rolle, aktion);
        }
    }

    static void zugangswegPruefen(List<String> werte, Optional<String> benutzerId, Optional<Aktion> aktion,
                                 Berechtigung berechtigung) {
        if (!hatZugangsweg(werte)) {
            berechtigung.apiTokenZugangswegVerweigert(benutzerId, aktion);
        }
    }

    private static boolean hatZugangsweg(List<String> werte) {
        return werte != null && werte.size() == 1 && "tailnet".equals(werte.getFirst());
    }

    private static Pfadklasse pfadklasse(ContainerRequestContext anfrage) {
        String pfad = anfrage.getUriInfo().getPath();
        return ZugangRouteFilter.pfadklasse(pfad.startsWith("/") ? pfad : "/" + pfad);
    }

    /**
     * Widerrufene Sitzung (Abmelden überall, Austritt): 401 {@code NICHT_ANGEMELDET}, vor Wissenssperre, Rechtematrix
     * und 404. Auch {@link RollenVerweigerungAbbildung} prüft so, weil {@code @RolesAllowed} vor diesem Filter läuft.
     */
    static void sitzungPruefen(SecurityIdentity identitaet, TokenWiderruf widerruf, String benutzerId) {
        Instant ausgestellt = identitaet.getPrincipal() instanceof JsonWebToken jwt
                ? Instant.ofEpochSecond(jwt.getIssuedAtTime()) : Instant.EPOCH;
        if (widerruf.widerrufen(benutzerId, ausgestellt)) {
            throw new FachFehler(Fehlercode.NICHT_ANGEMELDET);
        }
    }

    private void wissenPruefen(ResourceInfo ressource, MandantCode mandant) {
        if (mandant != null && wissenspfad(ressource.getResourceClass(), ressource.getResourceMethod())
                && !wissen.freigeschaltet(mandant)) {
            throw new FachFehler(Fehlercode.WISSEN_NICHT_FREIGESCHALTET);
        }
    }

    /** Gehört die Vorlage aus {@code @Path} von Klasse und Methode zur Wissensbasis ({@link Wissenspfade})? */
    static boolean wissenspfad(Class<?> klasse, Method methode) {
        return WISSENSPFAD.computeIfAbsent(methode, m -> Wissenspfade.gesperrt(
                vorlage(klasse != null ? klasse : m.getDeclaringClass(), m)));
    }

    static String vorlage(Class<?> klasse, Method methode) {
        Path aussen = klasse.getAnnotation(Path.class);
        Path innen = methode.getAnnotation(Path.class);
        String pfad = (aussen == null ? "" : "/" + aussen.value()) + (innen == null ? "" : "/" + innen.value());
        return pfad.replaceAll("/+", "/");
    }

    private static boolean webseitenScopePasst(WebseitenZugang zugang,
                                                ch.urinet.archiv.sicherheit.domain.ApiTokenScope scope) {
        return zugang.value() == WebseitenZugang.Art.LESEN
                ? scope == ch.urinet.archiv.sicherheit.domain.ApiTokenScope.WEBSEITE_LESEN
                : scope == ch.urinet.archiv.sicherheit.domain.ApiTokenScope.WEBSEITE_ERFASSUNG;
    }

    /**
     * Lese-Token (Spec 15): nur {@link ErlaubtLesen} mit {@code GET}; dokumentbezogen zuerst die Inhaber-Sicht ohne
     * verworfene Dokumente (404), danach liest die Methode mit {@link LeseToken#sicht}.
     */
    private void lesenPruefen(Method methode, ContainerRequestContext anfrage, Optional<String> benutzerId,
                              Optional<Aktion> aktion) {
        if (benutzerId.isEmpty() || !methode.isAnnotationPresent(ErlaubtLesen.class)
                || methode.isAnnotationPresent(ErlaubtScope.class) || !HttpMethod.GET.equals(anfrage.getMethod())) {
            berechtigung.ohneZugang(benutzerId, Optional.empty(), aktion);
            return;
        }
        if (aktion.isEmpty() || !aktion.get().dokumentbezogen()
                || methode.isAnnotationPresent(NichtDokumentbezogen.class)) {
            return;
        }
        String dokumentId = anfrage.getUriInfo().getPathParameters().getFirst(DOKUMENT_ID);
        if (dokumentId == null) {
            return;
        }
        UUID id;
        try {
            id = UUID.fromString(dokumentId);
        } catch (IllegalArgumentException e) {
            berechtigung.leseTokenNichtGefunden(benutzerId.get(), aktion.get(), Optional.empty());
            return;
        }
        if (!leseSicht.sichtbar(LeseToken.sicht(benutzerId.get()), id)) {
            berechtigung.leseTokenNichtGefunden(benutzerId.get(), aktion.get(), Optional.of(id));
        }
    }

    /**
     * API-Token (Req 2.5): nur der Endpunkt, der seinen Scope erlaubt; keine Archiv-Rolle, keine Rechtematrix. Der Scope
     * {@code lesen} gilt hier nie (nur {@link ErlaubtLesen}).
     */
    private void scopePruefen(Method methode, Object scope, Optional<String> benutzerId, Optional<Aktion> aktion) {
        ErlaubtScope erlaubt = methode.getAnnotation(ErlaubtScope.class);
        if (benutzerId.isEmpty() || erlaubt == null || erlaubt.value() != scope
                || erlaubt.value() == ApiTokenScope.LESEN) {
            berechtigung.ohneZugang(benutzerId, Optional.empty(), aktion);
        }
    }

    private void aktion(Benutzer benutzer, Aktion aktion, String dokumentId) {
        if (!aktion.dokumentbezogen() || dokumentId == null) {
            berechtigung.aktion(benutzer, aktion);
            return;
        }
        UUID id;
        try {
            id = UUID.fromString(dokumentId);
        } catch (IllegalArgumentException e) {
            berechtigung.unbekanntesDokument(benutzer, aktion);
            return;
        }
        berechtigung.dokumentAktion(benutzer, aktion, id);
    }
}
