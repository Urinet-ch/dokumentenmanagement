package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Führt die Aufbewahrung des Stapel-Originals bei einer Metadatenänderung mit (Spec 09, Req 5.4). */
@ApplicationScoped
public class StapelSperreNachfuehren {

    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final Logger LOG = Logger.getLogger(StapelSperreNachfuehren.class);

    private final StapelAbschlussPort stapel;
    private final AblagePort ablage;
    private final InhaberBenachrichtigung benachrichtigung;
    private final StapelAlarmSpeicher alarme;
    private final Clock uhr;

    @Inject
    public StapelSperreNachfuehren(StapelAbschlussPort stapel, AblagePort ablage,
                                   InhaberBenachrichtigung benachrichtigung, StapelAlarmSpeicher alarme) {
        this(stapel, ablage, benachrichtigung, alarme, Clock.systemUTC());
    }

    StapelSperreNachfuehren(StapelAbschlussPort stapel, AblagePort ablage,
                            InhaberBenachrichtigung benachrichtigung, StapelAlarmSpeicher alarme, Clock uhr) {
        this.stapel = stapel;
        this.ablage = ablage;
        this.benachrichtigung = benachrichtigung;
        this.alarme = alarme;
        this.uhr = uhr;
    }

    /**
     * Wird in der Transaktion der Dokumentänderung aufgerufen. Die Datenbankänderung bleibt atomar mit den
     * Dokumentmetadaten; eine bereits ausgeführte S3-Verlängerung ist bei einem späteren Fehler unschädlich und beim
     * nächsten Aufruf idempotent.
     */
    @Transactional(Transactional.TxType.MANDATORY)
    public void nachfuehren(MandantCode mandant, UUID dokumentId, boolean gesetzlichePflicht,
                            LocalDate aufbewahrenBis) {
        Optional<UUID> stapelId = stapel.stapelVon(dokumentId);
        if (stapelId.isEmpty()) {
            return;
        }
        StapelAbschlussPort.Stand stand = stapel.ladenUndSperren(stapelId.get()).orElse(null);
        if (stand == null || stand.status() != StapelStatus.ABGESCHLOSSEN) {
            return;
        }
        StapelEntscheid.Dokument bisher = stand.dokumente().stream()
                .filter(d -> d.id().equals(dokumentId)).findFirst()
                .orElseThrow(() -> new IllegalStateException("Dokument des abgeschlossenen Stapels fehlt"));
        if (bisher.stand() != StapelEntscheid.Stand.ARCHIVIERT
                || !restriktiver(bisher.gesetzlichePflicht(), bisher.aufbewahrenBis(),
                gesetzlichePflicht, aufbewahrenBis)) {
            return;
        }

        List<StapelEntscheid.Dokument> dokumente = stand.dokumente().stream()
                .map(d -> d.id().equals(dokumentId)
                        ? new StapelEntscheid.Dokument(d.id(), d.stand(), gesetzlichePflicht, aufbewahrenBis) : d)
                .toList();
        if (!(StapelEntscheid.entscheiden(dokumente) instanceof StapelEntscheid.Archivieren entscheid)) {
            LOG.errorf("Unerwarteter Entscheid für abgeschlossenen Stapel: stapel=%s", stapelId.get());
            Befund befund = new Befund(Befund.Quelle.DOKUMENT, stapelId.get().toString(),
                    Befund.STAPEL_ENTSCHEID_UNGUELTIG);
            alarme.beanspruchen(mandant, befund).ifPresent(anspruch -> {
                if (benachrichtigung.alarm(mandant, befund)) {
                    try {
                        alarme.bestaetigen(mandant, befund, anspruch);
                    } catch (RuntimeException e) {
                        LOG.warnf("Stapel-Alarm %s für Mandant %s nicht bestätigt; nächster Lauf wiederholt (%s)",
                                befund.quelle(), mandant.wert(), e.getClass().getName());
                    }
                } else {
                    try {
                        alarme.freigeben(mandant, befund, anspruch);
                    } catch (RuntimeException e) {
                        // Die Dokumentänderung hängt nicht am Alarm; der Anspruch verfällt nach zehn Minuten von selbst
                        LOG.warnf("Stapel-Alarm %s für Mandant %s nicht freigegeben; Anspruch verfällt (%s)",
                                befund.quelle(), mandant.wert(), e.getClass().getName());
                    }
                }
            });
            return;
        }
        boolean neuePflicht = stand.gesetzlichePflicht() || entscheid.gesetzlichePflicht();
        LocalDate neueFrist = stand.gesetzlichePflicht() && !entscheid.gesetzlichePflicht()
                ? stand.aufbewahrenBis() : nieVerkuerzen(stand.aufbewahrenBis(), entscheid.aufbewahrenBis());
        LocalDate sperreBis = stand.sperreBis();

        LocalDate sperrZiel = entscheid.aufbewahrenBis();
        if (entscheid.gesetzlichePflicht() && (!stand.gesetzlichePflicht() || sperreBis == null
                || sperrZiel == null || sperrZiel.isAfter(sperreBis))) {
            String schluessel = stand.archivSchluessel()
                    .orElseThrow(() -> new IllegalStateException("Abgeschlossenem Stapel fehlt der Archivschlüssel"));
            String version = stand.archivVersion()
                    .orElseThrow(() -> new IllegalStateException("Abgeschlossenem Stapel fehlt die Archivversion"));
            AbgelegteDatei original = new AbgelegteDatei(schluessel, version, stand.sha256(), stand.groesse(),
                    Optional.empty());
            List<SperrAenderung> ergebnis = ablage.sperreVerlaengern(mandant, List.of(original),
                    new Sperrvorgabe(true, sperrZiel, false));
            SperrAenderung aenderung = ergebnis.stream().findFirst()
                    .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt im Ergebnis"));
            Optional<Instant> tatsaechlich = aenderung.sperreBis();
            if (tatsaechlich.isEmpty() && (sperrZiel == null || sperrZiel.isAfter(LocalDate.now(uhr.withZone(ZUERICH))))) {
                throw new IllegalStateException("Sperre des Stapel-Originals wurde nicht gesetzt");
            }
            if (tatsaechlich.isPresent()) {
                LocalDate ende = tatsaechlich.get().minusNanos(1).atZone(ZUERICH).toLocalDate();
                sperreBis = sperreBis == null || ende.isAfter(sperreBis) ? ende : sperreBis;
            }
        }

        if (Objects.equals(sperreBis, stand.sperreBis())
                && neuePflicht == stand.gesetzlichePflicht()
                && Objects.equals(neueFrist, stand.aufbewahrenBis())) {
            return;
        }
        if (!stapel.aufbewahrungNachfuehren(stapelId.get(), sperreBis, neuePflicht, neueFrist)) {
            throw new IllegalStateException("Aufbewahrung des abgeschlossenen Stapels konnte nicht nachgeführt werden");
        }
    }

    private static boolean restriktiver(boolean bisherPflicht, LocalDate bisher, boolean neuPflicht, LocalDate neu) {
        return neuPflicht && !bisherPflicht
                || bisher != null && (neu == null || neu.isAfter(bisher));
    }

    private static LocalDate nieVerkuerzen(LocalDate bisher, LocalDate neu) {
        return bisher == null || neu == null ? null : bisher.isAfter(neu) ? bisher : neu;
    }
}
