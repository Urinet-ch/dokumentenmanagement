package ch.urinet.archiv.sicherheit.adapter.out.protokoll;

import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.application.VerweigerungMelder;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.LeseToken;
import ch.urinet.archiv.sicherheit.application.LeseTokenVerweigerungsgrenze;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.IllegalProductException;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.UUID;

/**
 * Schreibt jede Verweigerung als {@code VERWEIGERT} mit Fehlercode ins Zugriffsprotokoll, in einer eigenen Transaktion
 * (REQUIRES_NEW), damit der Eintrag den Abbruch der Anfrage übersteht (Req 10.7). {@code details.grund} ist die Zeile
 * der Rechtematrix, falls bekannt. Ohne gültigen Mandanten ({@code MANDANT_FEHLT}) gibt es kein Mandanten-Schema: dann
 * nur ein Log-Eintrag mit IDs. Scheitert das Schreiben, bleibt die Antwort 403 bzw. 404; die Diagnose enthält
 * Fehler-ID und pseudonyme Kennungen. Für Lese-Tokens kann nach der Protokollierung stattdessen 429 folgen.
 */
@ApplicationScoped
public class ProtokollVerweigerungMelder implements VerweigerungMelder {

    private static final Logger LOG = Logger.getLogger(ProtokollVerweigerungMelder.class);
    private static final String REAL_IP = "X-Real-Ip";

    private final ZugriffProtokoll protokoll;
    private final Instance<HttpServerRequest> anfrage;
    private final ProtokollFehlerMelder protokollFehler;
    private final SecurityIdentity identitaet;
    private final LeseTokenVerweigerungsgrenze grenze;

    public ProtokollVerweigerungMelder(ZugriffProtokoll protokoll, Instance<HttpServerRequest> anfrage,
                                      ProtokollFehlerMelder protokollFehler, SecurityIdentity identitaet,
                                      LeseTokenVerweigerungsgrenze grenze) {
        this.protokoll = protokoll;
        this.anfrage = anfrage;
        this.protokollFehler = protokollFehler;
        this.identitaet = identitaet;
        this.grenze = grenze;
    }

    @Override
    public void verweigert(Optional<String> benutzerId, Optional<Rolle> rolle, Optional<Aktion> aktion,
                           Optional<UUID> dokumentId, Verweigerung.Grund grund) {
        String fehlercode = grund.protokollCode();
        if (grund == Verweigerung.Grund.MANDANT_FEHLT) {
            LOG.infof("Zugriff verweigert ohne Mandanten: fehlercode=%s benutzer=%s", fehlercode,
                    benutzerId.orElse("-"));
            return;
        }
        ProtokollDetails details = new ProtokollDetails(aktion.map(Aktion::name).orElse(null), null, fehlercode);
        Optional<HttpServerRequest> aktuelleAnfrage = anfrage();
        if (aktuelleAnfrage.isPresent()) {
            details = TailnetIdentitaet.loginAusAnfrage(() -> aktuelleAnfrage.get().headers()::getAll)
                    .map(details::mitTailnetLogin).orElse(details);
        }
        ZugriffEintrag eintrag = new ZugriffEintrag(benutzerId, rolle.map(Rolle::name), ProtokollAktion.VERWEIGERT,
                dokumentId, ip(aktuelleAnfrage), details);
        UUID fehlerId = UUID.randomUUID();
        try {
            QuarkusTransaction.requiringNew().run(() -> protokoll.schreiben(eintrag));
        } catch (RuntimeException e) {
            protokollFehler.nichtProtokolliert(fehlerId, benutzerId, dokumentId, aktion.map(Aktion::name), e);
        }
        if (grund != Verweigerung.Grund.ZUGANGSWEG
                && LeseToken.ist(identitaet.getAttribute(TokenIdentitaet.SCOPE))) {
            benutzerId.ifPresent(grenze::pruefen);
        }
    }

    private Optional<HttpServerRequest> anfrage() {
        // Ohne laufenden Arc-Container (Unit-Tests) gibt es keinen Request-Kontext.
        var container = Arc.container();
        return anfrage(container != null && container.requestContext().isActive(), anfrage);
    }

    static Optional<HttpServerRequest> anfrage(boolean kontextAktiv, Instance<HttpServerRequest> anfrage) {
        try {
            return kontextAktiv && anfrage.isResolvable() ? Optional.of(anfrage.get()) : Optional.empty();
        } catch (ContextNotActiveException | IllegalProductException e) {
            return Optional.empty();
        }
    }

    private static Optional<IpAdresse> ip(Optional<HttpServerRequest> anfrage) {
        try {
            return anfrage.flatMap(aktuelle -> IpAdresse.aus(aktuelle.getHeader(REAL_IP)));
        } catch (ContextNotActiveException | IllegalProductException e) {
            return Optional.empty();
        }
    }
}
