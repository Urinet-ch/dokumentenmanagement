package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.gemeinsam.adapter.in.job.TaktThread;
import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.ScanDateien;
import ch.urinet.archiv.stapel.application.ScanPlatzUnterschritten;
import ch.urinet.archiv.stapel.application.ScanStabilitaet;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import ch.urinet.archiv.stapel.application.ScanWiederholungen;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import jakarta.annotation.PostConstruct;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@ApplicationScoped
public class ScanEingangTakt {
    private static final Logger LOG = Logger.getLogger(ScanEingangTakt.class);
    private final ScanDateien dateien;
    private final StapelEmpfang empfang;
    private final MandantKontext kontext;
    private final boolean aktiv;
    private final ScanWiederholungen wiederholungen;
    private final SftpSitzungskontingentMarkierungen kontingentMarkierungen;

    public ScanEingangTakt(StapelEmpfang empfang, MandantKontext kontext,
                           @ConfigProperty(name = "archiv.rolle") String rolle,
                           @ConfigProperty(name = "archiv.stufe", defaultValue = "B") String stufe,
                           @ConfigProperty(name = "archiv.scan.verzeichnis") String wurzel,
                           @ConfigProperty(name = "archiv.scan.mandanten") Optional<String> zuordnung,
                           @ConfigProperty(name = "archiv.scan.stabil") Duration stabil,
                           @ConfigProperty(name = "archiv.scan.ignorieren") String ignorieren,
                           @ConfigProperty(name = "archiv.scan.alarm-nach", defaultValue = "5") int alarmNach) {
        this.empfang = empfang;
        this.kontext = kontext;
        this.aktiv = Arrays.stream(rolle.split(",")).map(String::trim).anyMatch("worker"::equals)
                && Stufe.aus(Optional.ofNullable(stufe)) != Stufe.P;
        Map<String, MandantCode> scanZuordnung = ScanVerzeichnisse.lesen(zuordnung.orElse(""));
        this.dateien = new ScanDateien(Path.of(wurzel), scanZuordnung,
                new ScanStabilitaet(stabil, Pattern.compile(ignorieren)));
        this.kontingentMarkierungen = new SftpSitzungskontingentMarkierungen(Path.of(wurzel), scanZuordnung,
                empfang, kontext);
        this.wiederholungen = new ScanWiederholungen(alarmNach);
    }

    @PostConstruct
    void start() {
        try {
            var fehlend = dateien.nichtZugeordneteVerzeichnisse();
            if (!fehlend.isEmpty()) {
                LOG.warnf("Scan-Verzeichnisse ohne Mandantenzuordnung: %s", fehlend);
            }
        } catch (IOException e) {
            LOG.warnf("Scan-Verzeichnisse konnten beim Start nicht geprüft werden, ursache=%s", Ursachen.kette(e));
        }
    }

    @Scheduled(identity = "scan-eingang", every = "${archiv.scan.takt}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
            skipExecutionIf = VorMigrationUeberspringen.class)
    void abrufen() {
        if (aktiv) {
            try {
                TaktThread.ausfuehren("scan-eingang", this::einmal);
            } catch (RuntimeException e) {
                LOG.warnf("Scan-Eingang fehlgeschlagen, ursache=%s", Ursachen.kette(e));
            }
        }
    }

    void einmal() {
        try {
            kontingentMarkierungen.verarbeiten();
        } catch (IOException | RuntimeException e) {
            LOG.warnf("SFTP-Kontingentalarme konnten nicht geprüft werden, ursache=%s", Ursachen.kette(e));
        }
        try {
            empfang.fehlerAufraeumen();
        } catch (IOException | RuntimeException e) {
            LOG.warnf("Scan-Fehlerablage konnte nicht bereinigt werden, ursache=%s", Ursachen.kette(e));
        }
        try {
            empfang.platzPruefen();
            dateien.abrufen(Instant.now(), (mandant, profil, datei, beobachtet) -> {
                Instant jetzt = Instant.now();
                if (!wiederholungen.bereit(datei, beobachtet.size(), beobachtet.lastModifiedTime(),
                        beobachtet.fileKey(), jetzt)) {
                    return;
                }
                try {
                    kontext.mit(mandant, () -> {
                        try {
                            empfang.annehmen(mandant, profil, datei, beobachtet);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
                    wiederholungen.erfolgreich(datei);
                } catch (UncheckedIOException e) {
                    if (e.getCause() instanceof java.nio.file.NoSuchFileException) {
                        wiederholungen.erfolgreich(datei);
                        return;
                    }
                    if (e.getCause() instanceof ScanPlatzUnterschritten) {
                        return;
                    }
                    fehlgeschlagen(mandant, datei, beobachtet, e);
                } catch (RuntimeException e) {
                    fehlgeschlagen(mandant, datei, beobachtet, e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void fehlgeschlagen(ch.urinet.archiv.mandant.domain.MandantCode mandant, Path datei,
                               java.nio.file.attribute.BasicFileAttributes beobachtet, RuntimeException ursache) {
        LOG.warnf("Scan-Empfang für Mandant %s fehlgeschlagen, ursache=%s", mandant.wert(), Ursachen.kette(ursache));
        if (!Files.exists(datei, LinkOption.NOFOLLOW_LINKS)) {
            wiederholungen.erfolgreich(datei);
            return;
        }
        boolean alarmieren = wiederholungen.fehlgeschlagen(datei, beobachtet.size(),
                beobachtet.lastModifiedTime(), beobachtet.fileKey(), Instant.now());
        if (alarmieren) {
            try {
                empfang.scanFehlgeschlagen(mandant, datei);
                wiederholungen.alarmiert(datei);
            } catch (RuntimeException alarmFehler) {
                LOG.warnf("Scan-Alarm konnte nicht vorgemerkt werden, ursache=%s", Ursachen.kette(alarmFehler));
            }
        }
    }
}
