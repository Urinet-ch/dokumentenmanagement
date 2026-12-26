package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.SmallRyeConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.hibernate.exception.JDBCConnectionException;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;

@ApplicationScoped
public class ZugangZustandStart {

    private static final Logger LOG = Logger.getLogger(ZugangZustandStart.class);

    private final ZugangZustandCache zustand;
    private final ZugriffProtokoll protokoll;
    private final InhaberBenachrichtigung benachrichtigung;
    private final AlarmSpeicher alarme;
    private final MandantRegister register;
    private final TransactionSynchronizationRegistry transaktionen;
    private final MandantCode betreiberMandant;
    private final boolean api;
    private final boolean hibernateOrmAktiv;
    private final boolean landsperreAus;

    public ZugangZustandStart(ZugangZustandCache zustand, ZugriffProtokoll protokoll,
                              InhaberBenachrichtigung benachrichtigung, AlarmSpeicher alarme,
                              MandantRegister register, TransactionSynchronizationRegistry transaktionen,
                              @ConfigProperty(name = "archiv.zugang.betreiber-mandant", defaultValue = "urinet")
                              String betreiberMandant,
                              @ConfigProperty(name = "archiv.zugang.landsperre", defaultValue = "ein")
                              String landsperre,
                              @ConfigProperty(name = "archiv.rolle") String rollen,
                              @ConfigProperty(name = "quarkus.hibernate-orm.active", defaultValue = "true")
                              boolean hibernateOrmAktiv) {
        this.zustand = zustand;
        this.protokoll = protokoll;
        this.benachrichtigung = benachrichtigung;
        this.alarme = alarme;
        this.register = register;
        this.transaktionen = transaktionen;
        this.betreiberMandant = new MandantCode(betreiberMandant);
        this.api = Arrays.stream(rollen.split(",")).map(String::trim).anyMatch("api"::equals);
        this.hibernateOrmAktiv = hibernateOrmAktiv;
        var config = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class);
        this.landsperreAus = landsperreAus(landsperre, config.getConfigValue("ARCHIV_LANDSPERRE"));
        notausAktiv(config.getValue("archiv.zugang.nur-tailnet-notaus", String.class),
                config.getConfigValue("ARCHIV_NUR_TAILNET_NOTAUS"));
    }

    static boolean landsperreAus(String landsperre, ConfigValue roh) {
        if (roh != null && roh.getSourceName() != null
                && (roh.getRawValue() == null || roh.getRawValue().isBlank())) {
            throw new IllegalStateException("ARCHIV_LANDSPERRE muss «ein» oder «aus» sein");
        }
        return switch (landsperre) {
            case "ein" -> false;
            case "aus" -> true;
            default -> throw new IllegalStateException("ARCHIV_LANDSPERRE muss «ein» oder «aus» sein");
        };
    }

    static boolean notausAktiv(String notaus, ConfigValue roh) {
        if (roh != null && roh.getSourceName() != null
                && (roh.getRawValue() == null || roh.getRawValue().isBlank())) {
            throw new IllegalStateException("ARCHIV_NUR_TAILNET_NOTAUS muss «ein» oder «aus» sein");
        }
        return ZugangZustandCache.notausAktiv(notaus);
    }

    @Transactional
    void beimStart(@Observes StartupEvent ignoriert) {
        if (!api || !hibernateOrmAktiv) {
            return;
        }
        zustand.abgleichen();
        boolean betreiberAktiv;
        try {
            betreiberAktiv = register.aktive().stream().anyMatch(m -> m.code().equals(betreiberMandant));
        } catch (JDBCConnectionException e) {
            LOG.warn("Zugangsalarm-Abgleich ist wegen fehlender Datenbankverbindung nicht verfügbar.");
            return;
        }
        if (!betreiberAktiv) {
            LOG.warnf("Betreiber-Mandant %s ist nicht aktiv; Zugangsalarm-Abgleich ist nicht verfügbar",
                    betreiberMandant.wert());
            return;
        }
        var befunde = new ArrayList<Befund>();
        if (zustand.notausAktiv()) {
            befunde.add(notfall(ProtokollDetails.zugangNotfall(), "tailnet"));
        }
        if (landsperreAus) {
            befunde.add(notfall(ProtokollDetails.landsperreNotfall(), "landsperre"));
        }
        if (!befunde.isEmpty() || zustand.stand().isPresent()) {
            alarme.abgleichen(betreiberMandant, Befund.Quelle.ZUGANG, befunde);
            var zustellungen = new ArrayList<Zustellung>();
            for (Befund befund : befunde) {
                alarme.beanspruchen(betreiberMandant, befund)
                        .ifPresent(anspruch -> zustellungen.add(new Zustellung(befund, anspruch)));
            }
            versendenNachCommit(zustellungen);
        }
    }

    private void versendenNachCommit(ArrayList<Zustellung> zustellungen) {
        if (zustellungen.isEmpty()) {
            return;
        }
        transaktionen.registerInterposedSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {
            }

            @Override
            public void afterCompletion(int status) {
                if (status != Status.STATUS_COMMITTED) {
                    return;
                }
                for (Zustellung zustellung : zustellungen) {
                    try {
                        if (benachrichtigung.alarm(betreiberMandant, zustellung.befund())) {
                            alarme.bestaetigen(betreiberMandant, zustellung.befund(), zustellung.anspruch());
                        } else {
                            alarme.freigeben(betreiberMandant, zustellung.befund(), zustellung.anspruch());
                        }
                    } catch (RuntimeException e) {
                        LOG.warnf("Zugangsalarm-Zustellung konnte nach Commit nicht abgeschlossen werden; "
                                + "weitere Zustellungen werden fortgesetzt, ursache=%s", Ursachen.kette(e));
                    }
                }
            }
        });
    }

    private Befund notfall(ProtokollDetails details, String gegenstand) {
        protokoll.schreiben(betreiberMandant, new ZugriffEintrag(
                Optional.of(Benutzerangaben.SYSTEM_KOMMANDO), Optional.empty(), ProtokollAktion.ZUGANG_NOTFALL,
                Optional.empty(), Optional.empty(), details));
        return new Befund(Befund.Quelle.ZUGANG, gegenstand, Befund.ZUGANG_NOTFALL, Instant.now());
    }

    private record Zustellung(Befund befund, Instant anspruch) {
    }
}
