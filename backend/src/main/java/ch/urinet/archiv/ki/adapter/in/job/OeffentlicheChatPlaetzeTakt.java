package ch.urinet.archiv.ki.adapter.in.job;

import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.gemeinsam.application.SchemasBereit;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen;
import ch.urinet.archiv.ki.application.oeffentlich.OeffentlicheGrenzen.Lage;
import ch.urinet.archiv.sicherheit.application.WebseitenMandanten;
import io.agroal.api.AgroalDataSource;
import io.quarkus.arc.InjectableInstance;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Arrays;

/**
 * Teilt die Plätze des öffentlichen Chats auf die Mandanten mit Lese-Schlüssel auf ({@link OeffentlicheGrenzen#aufteilen},
 * SR-B1-Z7), nach {@link SchemasBereit} und danach im Takt {@code archiv.webseite.chat.plaetze-takt}. Nur als API: Worker und Kommandos
 * beantworten keine öffentlichen Fragen. Bricht nie den Start ab, denn API und Worker teilen sich den Prozess: Zu viele
 * Mandanten kürzen die Zahl je Mandant, ein Lesefehler lässt die letzte Aufteilung stehen. Eine neue Lage steht einmal im
 * Log, ohne Werte und Mandanten; die Kennzahl zeigt sie dauernd.
 */
@ApplicationScoped
public class OeffentlicheChatPlaetzeTakt {

    private static final Logger LOG = Logger.getLogger(OeffentlicheChatPlaetzeTakt.class);

    private final OeffentlicheGrenzen grenzen;
    private final Instance<WebseitenMandanten> mandanten;
    private final InjectableInstance<AgroalDataSource> datenquelle;
    private final boolean api;

    public OeffentlicheChatPlaetzeTakt(OeffentlicheGrenzen grenzen, Instance<WebseitenMandanten> mandanten,
                                       InjectableInstance<AgroalDataSource> datenquelle,
                                       @ConfigProperty(name = "archiv.rolle") String rolle) {
        this.grenzen = grenzen;
        this.mandanten = mandanten;
        this.datenquelle = datenquelle;
        this.api = Arrays.stream(rolle.split(",")).map(String::strip).anyMatch("api"::equals);
    }

    void start(@Observes SchemasBereit ereignis) {
        aufteilen();
    }

    @Scheduled(identity = "oeffentlicher-chat-plaetze", every = "${archiv.webseite.chat.plaetze-takt}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP, skipExecutionIf = VorMigrationUeberspringen.class)
    void takt() {
        aufteilen();
    }

    void aufteilen() {
        if (!api) {
            return;
        }
        try {
            if (datenquelle.listActive().isEmpty()) {
                return;
            }
            Lage vorher = grenzen.lage();
            Lage lage = grenzen.aufteilen(mandanten.get().mitLeseSchluessel(Instant.now()));
            if (lage != vorher) {
                melden(lage);
            }
        } catch (RuntimeException e) {
            LOG.errorf("Plätze des öffentlichen Chats nicht aufgeteilt, die letzte Aufteilung gilt weiter, ursache=%s",
                    Ursachen.kette(e));
        }
    }

    private static void melden(Lage lage) {
        switch (lage) {
            case VOLL -> LOG.info("Öffentlicher Chat: Alle Mandanten haben wieder die eingestellte Zahl Plätze");
            case GEKUERZT -> LOG.error("Öffentlicher Chat: Plätze je Mandant gekürzt, weil die Summe die Gesamtgrenze "
                    + "erreichte. archiv.webseite.chat.gleichzeitig-gesamt erhöhen oder "
                    + "archiv.webseite.chat.gleichzeitig-je-mandant senken");
            case ZU_VIELE_MANDANTEN -> LOG.error("Öffentlicher Chat: Mehr Mandanten mit Lese-Schlüssel, als die "
                    + "Gesamtgrenze Plätze sichert; Mandanten können einander verdrängen. "
                    + "archiv.webseite.chat.gleichzeitig-gesamt erhöhen");
        }
    }
}
