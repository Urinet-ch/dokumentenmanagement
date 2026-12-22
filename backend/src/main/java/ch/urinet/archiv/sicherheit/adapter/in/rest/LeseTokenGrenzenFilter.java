package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.application.LeseToken;
import ch.urinet.archiv.sicherheit.application.LeseTokenGrenzen;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ResourceInfo;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.lang.reflect.Method;

/**
 * Wendet bei Endpunkten mit {@link ErlaubtLesen} die Grenzen je Lese-Token an (Spec 15, Req 7.1). Läuft nach dem
 * {@link ZugangFilter} (Token gültig, Methode {@code GET} an einem Lese-Endpunkt, Dokument sichtbar; sonst kam schon
 * 401, 403 oder 404) und vor der Resource, damit eine abgewiesene Anfrage weder Daten liest noch einen Protokolleintrag
 * schreibt. Gezählt wird je Principal {@code token:<id>}; Benutzer und andere Tokens berührt er nicht.
 */
public class LeseTokenGrenzenFilter {

    private final SecurityIdentity identitaet;
    private final LeseTokenGrenzen grenzen;

    public LeseTokenGrenzenFilter(SecurityIdentity identitaet, LeseTokenGrenzen grenzen) {
        this.identitaet = identitaet;
        this.grenzen = grenzen;
    }

    @ServerRequestFilter(priority = Priorities.USER + 50)
    public void begrenzen(ResourceInfo ressource) {
        Method methode = ressource.getResourceMethod();
        ErlaubtLesen erlaubt = methode == null ? null : methode.getAnnotation(ErlaubtLesen.class);
        if (erlaubt == null || identitaet.isAnonymous() || identitaet.getPrincipal().getName() == null
                || !LeseToken.ist(identitaet.getAttribute(TokenIdentitaet.SCOPE))) {
            return;
        }
        grenzen.pruefen(identitaet.getPrincipal().getName(), erlaubt.suche());
    }
}
