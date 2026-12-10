package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class SteuerExportProtokoll {
    private final ZugriffProtokoll protokoll;

    public SteuerExportProtokoll(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void schreiben(UUID id, int jahr, String benutzer, Optional<String> rolle, Optional<IpAdresse> ip,
                          String ergebnis) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer), rolle,
                ProtokollAktion.EXPORTIEREN, Optional.of(id), ip,
                new ProtokollDetails("steuerjahr=" + jahr + ";ergebnis=" + ergebnis, null, null)));
    }
}
