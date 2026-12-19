package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;

import java.util.Optional;

@ApplicationScoped
public class SchluesselEreignisSchreiber {

    private final ZugriffProtokoll protokoll;

    @Inject
    public SchluesselEreignisSchreiber(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    @Transactional(TxType.REQUIRES_NEW)
    public void schreiben(ApiClient client, SchluesselEreignisProtokoll.Pruefgrund grund,
                          Optional<String> quelle) {
        ZugriffEintrag eintrag = new ZugriffEintrag(Optional.empty(), Optional.empty(),
                ProtokollAktion.SCHLUESSEL_PRUEFUNG_FEHLGESCHLAGEN, Optional.empty(),
                quelle.flatMap(IpAdresse::aus).map(IpAdresse::gekuerzt),
                ProtokollDetails.token(client.id(), grund.name()));
        protokoll.schreiben(new MandantCode(client.mandant()), eintrag);
    }
}
