package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.application.UploadKontingent;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.WebseitenPfade;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.RouteConstants;
import io.quarkus.vertx.http.runtime.security.QuarkusHttpUser;
import io.vertx.core.http.HttpHeaders;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.json.JsonString;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.util.Locale;
import java.util.Optional;

/**
 * Reserviert Kontingent am frühen Vert.x-Routenpunkt, bevor Quarkus multipart-Dateien auf Platte ablegt. Die Kennung
 * kommt ausschliesslich aus der geprüften Identität, der Mandant aus dem verifizierten Token.
 */
@ApplicationScoped
public class UploadKontingentRoute {

    private final UploadKontingent kontingent;
    private final UploadPlatz platz;
    private final long maxAnfrageBytes;
    private final String webseitenPfadIntern;
    private final String pfad;

    @Inject
    public UploadKontingentRoute(UploadKontingent kontingent, UploadPlatz platz,
                                 @ConfigProperty(name = "archiv.upload.max-anfrage") MemorySize maxAnfrage,
                                 @ConfigProperty(name = "quarkus.rest.path") String restPfad) {
        this.kontingent = kontingent;
        this.platz = platz;
        this.maxAnfrageBytes = maxAnfrage.asLongValue();
        this.webseitenPfadIntern = WebseitenPfade.intern(restPfad, WebseitenPfade.ERFASSUNG_DOKUMENTE);
        this.pfad = "^(?:/api/v1/(?:dokumente(?:/generator)?|importe/crm|wissensentwuerfe/import)"
                + "|" + WebseitenPfade.ERFASSUNG_DOKUMENTE + "|" + webseitenPfadIntern + ")/?$";
    }

    void einrichten(@Observes Router router) {
        router.postWithRegex(pfad).order(RouteConstants.ROUTE_ORDER_UPLOAD_LIMIT - 1).handler(this::pruefen);
    }

    void pruefen(RoutingContext kontext) {
        String inhaltstyp = kontext.request().getHeader(HttpHeaders.CONTENT_TYPE);
        if (inhaltstyp == null || !inhaltstyp.strip().toLowerCase(Locale.ROOT).startsWith("multipart/form-data")) {
            kontext.next();
            return;
        }
        if (!(kontext.user() instanceof QuarkusHttpUser angemeldeteAnfrage)) {
            kontext.next();
            return;
        }
        SecurityIdentity angemeldet = angemeldeteAnfrage.getSecurityIdentity();
        if (angemeldet.isAnonymous()) {
            kontext.next();
            return;
        }
        String benutzer = angemeldet.getPrincipal() == null ? null : angemeldet.getPrincipal().getName();
        if (benutzer == null || benutzer.isBlank()) {
            kontext.fail(new FachFehler(Fehlercode.NICHT_ANGEMELDET));
            return;
        }
        Optional<String> mandant = mandant(angemeldet);
        if (mandant.isEmpty()) {
            kontext.fail(new FachFehler(Fehlercode.MANDANT_FEHLT));
            return;
        }
        long platzbedarf = bodyGroesse(kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH), maxAnfrageBytes);
        kontext.vertx().executeBlocking(() -> {
            return platz.reservieren(platzbedarf);
        }).onComplete(ergebnis -> {
            if (ergebnis.failed()) {
                kontext.request().pause();
                kontext.addEndHandler(ende -> kontext.request().connection().close());
                kontext.response().putHeader(HttpHeaders.CONNECTION, "close");
                kontext.fail(ergebnis.cause());
            } else {
                UploadPlatz.Reservierung reservierung = ergebnis.result();
                kontext.addEndHandler(ende -> reservierung.close());
                if (kontext.response().closed()) {
                    reservierung.close();
                    return;
                }
                kontingentPruefen(kontext, angemeldet, benutzer, mandant.get());
            }
        });
    }

    private void kontingentPruefen(RoutingContext kontext, SecurityIdentity angemeldet, String benutzer,
                                  String mandant) {
        try {
            long bytes = bodyGroesse(kontext.request().getHeader(HttpHeaders.CONTENT_LENGTH),
                    maxReservierung(kontingent.bytesJeFenster(), maxAnfrageBytes));
            if (kontext.normalizedPath().replaceAll("/+$", "").equals(webseitenPfadIntern)
                    || kontext.normalizedPath().replaceAll("/+$", "").equals(WebseitenPfade.ERFASSUNG_DOKUMENTE)) {
                kontingent.pruefenBytes(mandant, benutzer, bytes);
            } else if (angemeldet.getAttribute(TokenIdentitaet.SCOPE) == ApiTokenScope.IMPORT) {
                kontingent.pruefenImport(mandant, benutzer, bytes);
            } else {
                kontingent.pruefen(mandant, benutzer, bytes);
            }
        } catch (ZuVieleAnfragen fehler) {
            kontext.request().pause();
            kontext.addEndHandler(ende -> kontext.request().connection().close());
            kontext.response().putHeader(HttpHeaders.CONNECTION, "close");
            kontext.fail(fehler);
            return;
        }
        kontext.next();
    }

    private static Optional<String> mandant(SecurityIdentity identitaet) {
        Object attribut = identitaet.getAttribute(TokenIdentitaet.MANDANT);
        Object claim = identitaet.getPrincipal() instanceof JsonWebToken jwt
                ? jwt.getClaim(TokenIdentitaet.MANDANT) : null;
        Object wert = attribut != null ? attribut : claim;
        String code = switch (wert) {
            case String text -> text;
            case JsonString text -> text.getString();
            case null, default -> null;
        };
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(code);
    }

    static long bodyGroesse(String contentLength, long ersatz) {
        if (contentLength == null) {
            return ersatz;
        }
        try {
            long laenge = Long.parseLong(contentLength.trim());
            return laenge < 0 ? ersatz : laenge;
        } catch (NumberFormatException e) {
            return ersatz;
        }
    }

    static long maxReservierung(long bytesJeFenster, long maxAnfrageBytes) {
        return Math.min(bytesJeFenster, maxAnfrageBytes);
    }
}
