package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.SperrAenderung;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.domain.StapelEntscheid;
import ch.urinet.archiv.stapel.domain.StapelStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Führt die Aufbewahrung des Stapel-Originals bei einer Metadatenänderung mit (Spec 09, Req 5.4). */
@ApplicationScoped
public class StapelSperreNachfuehren {

    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    private final StapelAbschlussPort stapel;
    private final AblagePort ablage;

    public StapelSperreNachfuehren(StapelAbschlussPort stapel, AblagePort ablage) {
        this.stapel = stapel;
        this.ablage = ablage;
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
        boolean neuePflicht = stand.gesetzlichePflicht()
                || dokumente.stream().anyMatch(StapelEntscheid.Dokument::gesetzlichePflicht);
        LocalDate neueFrist = spaetesteFrist(dokumente);
        neueFrist = nieVerkuerzen(stand.aufbewahrenBis(), neueFrist);
        LocalDate sperreBis = stand.sperreBis();

        if (neuePflicht && (sperreBis == null || restriktiver(stand.gesetzlichePflicht(),
                stand.aufbewahrenBis(), neuePflicht, neueFrist))) {
            String schluessel = stand.archivSchluessel()
                    .orElseThrow(() -> new IllegalStateException("Abgeschlossenem Stapel fehlt der Archivschlüssel"));
            String version = stand.archivVersion()
                    .orElseThrow(() -> new IllegalStateException("Abgeschlossenem Stapel fehlt die Archivversion"));
            AbgelegteDatei original = new AbgelegteDatei(schluessel, version, stand.sha256(), stand.groesse(),
                    Optional.empty());
            List<SperrAenderung> ergebnis = ablage.sperreVerlaengern(mandant, List.of(original),
                    new Sperrvorgabe(true, neueFrist, false));
            SperrAenderung aenderung = ergebnis.stream().findFirst()
                    .orElseThrow(() -> new IllegalStateException("Sperre des Stapel-Originals fehlt im Ergebnis"));
            Optional<Instant> tatsaechlich = aenderung.sperreBis();
            if (tatsaechlich.isEmpty() && (neueFrist == null || neueFrist.isAfter(LocalDate.now(ZUERICH)))) {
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

    private static LocalDate spaetesteFrist(List<StapelEntscheid.Dokument> dokumente) {
        List<StapelEntscheid.Dokument> archiviert = dokumente.stream()
                .filter(d -> d.stand() == StapelEntscheid.Stand.ARCHIVIERT).toList();
        if (archiviert.isEmpty() || archiviert.stream().anyMatch(d -> d.aufbewahrenBis() == null)) {
            return null;
        }
        return archiviert.stream().map(StapelEntscheid.Dokument::aufbewahrenBis)
                .max(Comparator.naturalOrder()).orElseThrow();
    }

    private static LocalDate nieVerkuerzen(LocalDate bisher, LocalDate neu) {
        return bisher == null || neu == null ? null : bisher.isAfter(neu) ? bisher : neu;
    }
}
