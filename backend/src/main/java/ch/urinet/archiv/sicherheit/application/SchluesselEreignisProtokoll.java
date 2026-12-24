package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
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
    private final BenutzerVerzeichnisPflege benutzerVerzeichnis;
    private final TokenQuellIp quellIp;
    private final Clock uhr;
    private final Map<Schluesselgrund, Instant> zuletztGemeldet = new ConcurrentHashMap<>();

    @Inject
    public SchluesselEreignisProtokoll(ZugriffProtokoll protokoll, SchluesselEreignisSchreiber schreiber,
                                       BenutzerVerzeichnisPflege benutzerVerzeichnis, TokenQuellIp quellIp) {
        this(protokoll, schreiber, benutzerVerzeichnis, Clock.systemUTC(), quellIp);
    }

    SchluesselEreignisProtokoll(ZugriffProtokoll protokoll, SchluesselEreignisSchreiber schreiber,
                                BenutzerVerzeichnisPflege benutzerVerzeichnis, Clock uhr) {
        this(protokoll, schreiber, benutzerVerzeichnis, uhr, Optional::empty);
    }

    SchluesselEreignisProtokoll(ZugriffProtokoll protokoll, SchluesselEreignisSchreiber schreiber,
                                BenutzerVerzeichnisPflege benutzerVerzeichnis, Clock uhr, TokenQuellIp quellIp) {
        this.protokoll = protokoll;
        this.schreiber = schreiber;
        this.benutzerVerzeichnis = benutzerVerzeichnis;
        this.uhr = uhr;
        this.quellIp = quellIp;
    }

    @Transactional
    public void erfassen(ApiClient client, ProtokollAktion aktion, Optional<String> benutzer) {
        if (client.halter().isPresent()) {
            MandantCode mandant = new MandantCode(client.mandant());
            String halter = benutzerVerzeichnis.anzeigename(mandant, client.halter().orElseThrow())
                    .orElse(client.halter().orElseThrow());
            ZugriffEintrag eintrag = new ZugriffEintrag(benutzer,
                    benutzer.filter(b -> !b.equals(Benutzerangaben.SYSTEM_KOMMANDO)).map(ignored -> "INHABER"), aktion,
                    Optional.empty(), ip(aktion), ProtokollDetails.token(client.id(),
                    halter, client.gueltigBis().orElseThrow()));
            protokoll.schreiben(mandant, eintrag);
        } else if (client.scope().webseitenSchluessel()) {
            String grund = "webseite.scope=" + client.scope().code()
                    + ";webseite.stufe=" + client.hoechsteStufe().orElseThrow()
                    + ";webseite.absenderPruefen=" + client.absenderPruefen()
                    + ";webseite.gueltigBis=" + client.gueltigBis().map(Instant::toString).orElse("unbegrenzt");
            schreiben(new MandantCode(client.mandant()), client.id(), aktion, benutzer, grund);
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
        ZugriffEintrag eintrag = new ZugriffEintrag(benutzer,
                benutzer.filter(b -> !b.equals(Benutzerangaben.SYSTEM_KOMMANDO)).map(ignored -> "INHABER"), aktion,
                Optional.empty(), ip(aktion), grund == null
                ? ProtokollDetails.token(schluesselId) : ProtokollDetails.token(schluesselId, grund));
        protokoll.schreiben(mandant, eintrag);
    }

    private Optional<IpAdresse> ip(ProtokollAktion aktion) {
        return aktion == ProtokollAktion.SCHLUESSEL_ANLEGEN || aktion == ProtokollAktion.SCHLUESSEL_AENDERN
                || aktion == ProtokollAktion.SCHLUESSEL_WIDERRUF
                ? quellIp.aktuelleAdresse().flatMap(IpAdresse::aus) : Optional.empty();
    }

    public enum Pruefgrund {
        GEHEIMNIS_UNGUELTIG, WIDERRUFEN, ABGELAUFEN, ABSENDER_ABGELEHNT
    }

    private record Schluesselgrund(String id, Pruefgrund grund) {
    }
}
