package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.util.Optional;

@ApplicationScoped
public class ZugangZustandStart {

    private final ZugangZustandCache zustand;
    private final ZugriffProtokoll protokoll;
    private final InhaberBenachrichtigung benachrichtigung;
    private final MandantCode betreiberMandant;

    public ZugangZustandStart(ZugangZustandCache zustand, ZugriffProtokoll protokoll,
                              InhaberBenachrichtigung benachrichtigung,
                              @ConfigProperty(name = "archiv.zugang.betreiber-mandant", defaultValue = "urinet")
                              String betreiberMandant) {
        this.zustand = zustand;
        this.protokoll = protokoll;
        this.benachrichtigung = benachrichtigung;
        this.betreiberMandant = new MandantCode(betreiberMandant);
    }

    @Transactional
    void beimStart(@Observes StartupEvent ignoriert) {
        zustand.abgleichen();
        if (zustand.notausAktiv()) {
            Instant zeitpunkt = Instant.now();
            protokoll.schreiben(betreiberMandant, new ZugriffEintrag(
                    Optional.of(Benutzerangaben.SYSTEM_KOMMANDO), Optional.empty(), ProtokollAktion.ZUGANG_NOTFALL,
                    Optional.empty(), Optional.empty(), ProtokollDetails.zugangNotfall()));
            benachrichtigung.alarm(betreiberMandant, new Befund(Befund.Quelle.ZUGANG, "global",
                    Befund.ZUGANG_NOTFALL, zeitpunkt));
        }
    }
}
