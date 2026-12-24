package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Optional;

@ApplicationScoped
public class PruefsummenProtokoll {

    private final ZugriffProtokoll protokoll;

    public PruefsummenProtokoll(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void schreiben(String token, Optional<IpAdresse> ip, int angefragt, int treffer) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of(token), Optional.empty(),
                ProtokollAktion.PRUEFSUMMEN_ABFRAGEN, Optional.empty(), ip,
                ProtokollDetails.pruefsummenAbfrage(angefragt, treffer)));
    }
}
