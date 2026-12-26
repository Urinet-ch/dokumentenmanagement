package ch.urinet.archiv.gemeinsam.adapter.in.health;

import ch.urinet.archiv.gemeinsam.domain.Bereitschaftsfrist;
import ch.urinet.archiv.gemeinsam.domain.Bereitschaftsfrist.Lage;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import io.quarkus.runtime.Startup;
import io.quarkus.scheduler.Scheduled;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

/**
 * Selbstheilung der Readiness (entschieden von Fabian am 11.11.2026, PR #42 P42-1; design.md «Betrieb auf der VPS»):
 * Der Wächter prüft den OIDC-Readiness-Check des aktiven Profils. Ist der Provider
 * {@code archiv.oidc.waechter.frist} lang nicht bereit, beendet sich die API mit {@value #EXIT_CODE};
 * {@code restart: unless-stopped} startet sie neu. Jeder Neustart beginnt die Frist neu
 * (mindestens {@link Bereitschaftsfrist#MINDESTFRIST}), das verhindert eine schnelle Schleife.
 * <p>
 * Gilt auch im Betrieb (Review PR #42, Runde 2, K2): Fällt Keycloak aus, meldet die Readiness DOWN und Traefik leitet
 * nicht mehr an die API, das Archiv ist nicht erreichbar (auch nicht für API-Tokens). Dauert der Ausfall länger als die
 * Frist, startet die API je Frist einmal neu; abgebrochene Aufträge wiederholt die Auftragsschlange.
 * <p>
 * Jede Prüfung hat ein Zeitlimit ({@code archiv.oidc.waechter.zeitlimit}, Review PR #42, Runde 2, K1): Antwortet
 * Keycloak nicht, zählt die Prüfung als «nicht bereit», statt den Wächter anzuhalten.
 * <p>
 * Das Log nennt eine Fehler-ID und den festen Code {@value #FEHLERCODE} (für den Deploy-Workflow), nie Adressen oder
 * Meldungen. Ohne konfigurierten OIDC-Readiness-Check (z. B. im Kommando-Modus, Tenant aus) prüft der Wächter nichts.
 */
@Startup
@ApplicationScoped
public class OidcBereitschaftWaechter {

    /** EX_TEMPFAIL (sysexits.h): vorübergehender Fehler, ein Neustart kann helfen. */
    public static final int EXIT_CODE = 75;
    public static final String FEHLERCODE = "OIDC_NICHT_BEREIT";
    static final String QUARKUS_OIDC_CHECK = "io.quarkus.oidc.runtime.health.OidcTenantHealthCheck";
    static final String JWKS_OIDC_CHECK = OidcJwksBereitschaft.class.getName();

    private static final Logger LOG = Logger.getLogger(OidcBereitschaftWaechter.class);

    private final Instance<HealthCheck> checks;
    private final ProzessEnde ende;
    private final Bereitschaftsfrist frist;
    private final boolean aktiv;
    private final String oidcCheckClass;
    private final BegrenzterAufruf<Boolean> aufruf;
    private final Duration zeitlimit;
    private volatile Optional<HealthCheck> oidc;
    private volatile boolean beendet;

    public OidcBereitschaftWaechter(@Any Instance<HealthCheck> checks, ProzessEnde ende,
                                    @ConfigProperty(name = "archiv.oidc.waechter.frist") Duration frist,
                                    @ConfigProperty(name = "archiv.oidc.waechter.zeitlimit") Duration zeitlimit,
                                    @ConfigProperty(name = "quarkus.oidc.health.enabled") boolean health,
                                    @ConfigProperty(name = "quarkus.oidc.tenant-enabled", defaultValue = "true")
                                    boolean tenant,
                                    @ConfigProperty(name = "archiv.oidc.jwks-bereitschaft.enabled",
                                            defaultValue = "false") boolean jwksBereitschaft) {
        this.checks = checks;
        this.ende = ende;
        // bricht den Start bei einer zu kurzen Frist ab (Schleifenschutz)
        this.frist = new Bereitschaftsfrist(frist);
        this.aktiv = tenant && (health || jwksBereitschaft);
        this.oidcCheckClass = jwksBereitschaft ? JWKS_OIDC_CHECK : QUARKUS_OIDC_CHECK;
        this.aufruf = new BegrenzterAufruf<>("oidc-waechter-pruefung", zeitlimit);
        this.zeitlimit = zeitlimit;
    }

    @PreDestroy
    void beenden() {
        aufruf.close();
    }

    @Scheduled(identity = "oidc-waechter", every = "${archiv.oidc.waechter.intervall}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void takt() {
        pruefen(System.nanoTime());
    }

    /** Eine Prüfung zum Zeitpunkt {@code jetztNanos} (monoton); leer, wenn der Wächter nichts prüft. */
    public Optional<Lage> pruefen(long jetztNanos) {
        if (!aktiv || beendet) {
            return Optional.empty();
        }
        Optional<HealthCheck> check = oidcCheck();
        if (check.isEmpty()) {
            return Optional.empty();
        }
        boolean bereit = bereit(check.get());
        Lage lage = frist.melden(bereit, jetztNanos);
        if (lage == Lage.WARTEN && frist.zaehler() == 1) {
            LOG.warnf("fehlercode=%s: OIDC-Tenant nicht bereit; bleibt es %d s so, startet die API neu",
                    FEHLERCODE, frist.frist().toSeconds());
        } else if (lage == Lage.BEENDEN) {
            beendet = true;
            LOG.errorf("Fehler %s: fehlercode=%s, OIDC-Tenant seit %d s nicht bereit (%d Prüfungen), API beendet sich"
                            + " mit Exit-Code %d für einen Neustart", UUID.randomUUID(), FEHLERCODE,
                    frist.dauer(jetztNanos).toSeconds(), frist.zaehler(), EXIT_CODE);
            ende.beenden(EXIT_CODE);
        }
        return Optional.of(lage);
    }

    private boolean bereit(HealthCheck check) {
        try {
            Optional<Boolean> ergebnis = aufruf.ausfuehren(
                    () -> check.call().getStatus() == HealthCheckResponse.Status.UP);
            if (ergebnis.isEmpty()) {
                LOG.warnf("OIDC-Bereitschaft nicht prüfbar: keine Antwort innerhalb von %d s", zeitlimit.toSeconds());
            }
            return ergebnis.orElse(false);
        } catch (ExecutionException e) {
            LOG.warnf("OIDC-Bereitschaft nicht prüfbar, ursache=%s", Ursachen.kette(e.getCause()));
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private Optional<HealthCheck> oidcCheck() {
        Optional<HealthCheck> gefunden = oidc;
        if (gefunden == null) {
            gefunden = checks.handlesStream()
                    .filter(h -> h.getBean().getBeanClass().getName().equals(oidcCheckClass))
                    .findFirst()
                    .map(Instance.Handle::get);
            if (gefunden.isEmpty()) {
                LOG.errorf("fehlercode=%s: OIDC-Health-Check nicht gefunden, der Wächter prüft nichts", FEHLERCODE);
            }
            oidc = gefunden;
        }
        return gefunden;
    }
}
