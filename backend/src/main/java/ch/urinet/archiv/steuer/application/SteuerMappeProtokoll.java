package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class SteuerMappeProtokoll {
    private final ZugriffProtokoll protokoll;

    public SteuerMappeProtokoll(ZugriffProtokoll protokoll) {
        this.protokoll = protokoll;
    }

    public void schreiben(Benutzer benutzer, int jahr, UUID mappe, ProtokollAktion aktion, String vorgang,
                          List<SteuerMappeRepository.Quelle> quellen, Optional<IpAdresse> ip) {
        String grund = "steuerjahr=" + jahr + ";mappe=" + mappe + ";vorgang=" + vorgang;
        if (quellen.isEmpty()) {
            protokoll.schreiben(eintrag(benutzer, aktion, ip, grund, null));
        } else {
            protokoll.schreiben(quellen.stream().map(q -> eintrag(benutzer, aktion, ip, grund, q)).toList());
        }
    }

    private ZugriffEintrag eintrag(Benutzer benutzer, ProtokollAktion aktion, Optional<IpAdresse> ip, String grund,
                                  SteuerMappeRepository.Quelle quelle) {
        ProtokollDetails details = new ProtokollDetails(grund, null, null, null, null, null, null, null, null,
                null, null, null, quelle == null ? null : quelle.markierungId());
        return new ZugriffEintrag(Optional.of(benutzer.id()), Optional.of(benutzer.rolle().name()), aktion,
                Optional.ofNullable(quelle).map(SteuerMappeRepository.Quelle::dokumentId), ip, details);
    }
}
