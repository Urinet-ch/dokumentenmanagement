package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Schreibt Schlüsselereignisse nur mit Kennung, nie mit Geheimnis oder Tokenwert. */
@ApplicationScoped
public class SchluesselEreignisProtokoll {

    static final Duration DROSSEL = Duration.ofMinutes(1);
    private static final Logger LOG = Logger.getLogger(SchluesselEreignisProtokoll.class);

    private final ZugriffProtokoll protokoll;
    private final SchluesselEreignisSchreiber schreiber;
    private final Clock uhr;
    private final Map<Schluesselgrund, Instant> zuletztGemeldet = new ConcurrentHashMap<>();

    @Inject
    public SchluesselEreignisProtokoll(ZugriffProtokoll protokoll, SchluesselEreignisSchreiber schreiber) {
        this(protokoll, schreiber, Clock.systemUTC());
    }

    SchluesselEreignisProtokoll(ZugriffProtokoll protokoll, SchluesselEreignisSchreiber schreiber, Clock uhr) {
        this.protokoll = protokoll;
        this.schreiber = schreiber;
        this.uhr = uhr;
    }

    @Transactional
    public void erfassen(ApiClient client, ProtokollAktion aktion, Optional<String> benutzer) {
        if (client.halter().isPresent()) {
            ZugriffEintrag eintrag = new ZugriffEintrag(benutzer,
                    benutzer.filter(b -> !b.equals("system:kommando")).map(ignored -> "INHABER"), aktion,
                    Optional.empty(), Optional.empty(), ProtokollDetails.token(client.id(),
                    client.halter().orElseThrow(), client.gueltigBis().orElseThrow()));
            protokoll.schreiben(new MandantCode(client.mandant()), eintrag);
        } else {
            erfassen(new MandantCode(client.mandant()), client.id(), aktion, benutzer);
        }
    }

    @Transactional
    public void erfassen(MandantCode mandant, String schluesselId, ProtokollAktion aktion,
                         Optional<String> benutzer) {
        schreiben(mandant, schluesselId, aktion, benutzer);
    }

    public void pruefungFehlgeschlagen(ApiClient client, Pruefgrund grund) {
        pruefungFehlgeschlagen(client, grund, Optional.empty());
    }

    public void pruefungFehlgeschlagen(ApiClient client, Pruefgrund grund, Optional<String> quelle) {
        Instant jetzt = uhr.instant();
        Schluesselgrund schluesselgrund = new Schluesselgrund(client.id(), grund);
        AtomicBoolean faellig = new AtomicBoolean();
        zuletztGemeldet.compute(schluesselgrund, (key, letzte) -> {
            if (letzte != null && letzte.plus(DROSSEL).isAfter(jetzt)) {
                return letzte;
            }
            faellig.set(true);
            return jetzt;
        });
        zuletztGemeldet.entrySet().removeIf(e -> !e.getValue().plus(DROSSEL).isAfter(jetzt));
        if (!faellig.get()) {
            return;
        }
        try {
            schreiber.schreiben(client, grund, quelle);
        } catch (RuntimeException e) {
            LOG.warnf("Schlüsselprüfung nicht protokolliert: id=%s grund=%s ursache=%s", client.id(), grund,
                    Ursachen.kette(e));
        }
    }

    private void schreiben(MandantCode mandant, String schluesselId, ProtokollAktion aktion,
                           Optional<String> benutzer) {
        schreiben(mandant, schluesselId, aktion, benutzer, null);
    }

    private void schreiben(MandantCode mandant, String schluesselId, ProtokollAktion aktion,
                           Optional<String> benutzer, String grund) {
        ZugriffEintrag eintrag = new ZugriffEintrag(benutzer, benutzer.map(ignored -> "INHABER"), aktion,
                Optional.empty(), Optional.empty(), grund == null
                ? ProtokollDetails.token(schluesselId) : ProtokollDetails.token(schluesselId, grund));
        protokoll.schreiben(mandant, eintrag);
    }

    public enum Pruefgrund {
        GEHEIMNIS_UNGUELTIG, WIDERRUFEN, ABGELAUFEN, ABSENDER_ABGELEHNT
    }

    private record Schluesselgrund(String id, Pruefgrund grund) {
    }
}
