package ch.urinet.archiv.importe.adapter.out.protokoll;

import ch.urinet.archiv.importe.application.quelle.QuellenAenderungsProtokoll;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class ZugriffQuellenAenderungsProtokoll implements QuellenAenderungsProtokoll {
    private final ZugriffProtokoll protokoll;
    private final SecurityIdentity identitaet;

    public ZugriffQuellenAenderungsProtokoll(ZugriffProtokoll protokoll, SecurityIdentity identitaet) {
        this.protokoll = protokoll;
        this.identitaet = identitaet;
    }

    @Override
    public void schreiben(Quelle quelle, List<ProtokollDetails.Aenderung> aenderungen) {
        var details = ProtokollDetails.konfiguration(null,
                new ProtokollDetails.Konfiguration(quelle.version(), "QUELLENREGISTER", aenderungen));
        Optional<String> benutzer = identitaet.isAnonymous() ? Optional.empty()
                : Optional.ofNullable(identitaet.getPrincipal().getName());
        Optional<String> rolle = Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name);
        protokoll.schreiben(new ZugriffEintrag(benutzer, rolle, ProtokollAktion.KONFIGURATION_AENDERN,
                Optional.empty(), Optional.empty(), details));
    }
}
