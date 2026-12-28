package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.ApiTokenPruefung;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung.Grund;
import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.container.ContainerRequestContext;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.util.Optional;

@ApplicationScoped
public class KlassifizierungsZugangsfilter {

    private final SecurityIdentity identitaet;
    private final KlassifizierungsZugangsverweigerung verweigerung;
    private final TailnetWeg tailnetWeg;
    private final QuellAdresse quellAdresse;
    private final ApiTokenPruefung apiTokenPruefung;
    private final Instance<HttpServerRequest> httpAnfrage;

    public KlassifizierungsZugangsfilter(SecurityIdentity identitaet,
                                         KlassifizierungsZugangsverweigerung verweigerung,
                                         TailnetWeg tailnetWeg, QuellAdresse quellAdresse,
                                         ApiTokenPruefung apiTokenPruefung,
                                         Instance<HttpServerRequest> httpAnfrage) {
        this.identitaet = identitaet;
        this.verweigerung = verweigerung;
        this.tailnetWeg = tailnetWeg;
        this.quellAdresse = quellAdresse;
        this.apiTokenPruefung = apiTokenPruefung;
        this.httpAnfrage = httpAnfrage;
    }

    @ServerRequestFilter(preMatching = true)
    public void pruefen(ContainerRequestContext anfrage) {
        String pfad = anfrage.getUriInfo().getPath();
        if (!ZugangRouteFilter.klassifizierungspfad(pfad.startsWith("/") ? pfad : "/" + pfad)
                && !ZugangRouteFilter.klassifizierungspfad(anfrage.getUriInfo().getRequestUri().getRawPath())) {
            return;
        }
        HttpServerRequest http = httpAnfrage.get();
        String peer = http.remoteAddress() == null ? null : http.remoteAddress().hostAddress();
        boolean tailnet = tailnetWeg.istTailnet(peer, http.headers().getAll(TailnetIdentitaet.ZUGANGSWEG));
        if (!tailnet) {
            if (!identitaet.isAnonymous()) {
                verweigerung.verweigert(principal(), Optional.ofNullable(
                                identitaet.getAttribute(TokenIdentitaet.MANDANT)),
                        ZugangRouteFilter.pfadklasse(pfad.startsWith("/") ? pfad : "/" + pfad), Grund.TAILNET,
                        quellAdresse.aufloesen(peer, http.getHeader("X-Real-Ip")));
            }
            throw new AuthenticationFailedException("Zugang abgelehnt");
        }
        if (!identitaet.isAnonymous()
                && identitaet.getAttribute(TokenIdentitaet.SCOPE) instanceof ApiTokenScope) {
            principal().filter(name -> name.startsWith("token:"))
                    .ifPresent(name -> apiTokenPruefung.letzteVerwendungNachfuehren(
                            name.substring("token:".length())));
        }
    }

    private Optional<String> principal() {
        return Optional.ofNullable(identitaet.getPrincipal()).map(principal -> principal.getName())
                .filter(name -> !name.isBlank());
    }
}
