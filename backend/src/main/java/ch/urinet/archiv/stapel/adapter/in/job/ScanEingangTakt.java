package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.gemeinsam.adapter.in.job.TaktThread;
import ch.urinet.archiv.gemeinsam.adapter.in.job.VorMigrationUeberspringen;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.stapel.application.ScanDateien;
import ch.urinet.archiv.stapel.application.ScanStabilitaet;
import ch.urinet.archiv.stapel.application.ScanVerzeichnisse;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

@ApplicationScoped
public class ScanEingangTakt {
    private static final Logger LOG = Logger.getLogger(ScanEingangTakt.class);
    private final ScanDateien dateien;
    private final StapelEmpfang empfang;
    private final MandantKontext kontext;
    private final boolean aktiv;

    public ScanEingangTakt(StapelEmpfang empfang, MandantKontext kontext,
                           @ConfigProperty(name = "archiv.rolle") String rolle,
                           @ConfigProperty(name = "archiv.stufe", defaultValue = "B") String stufe,
                           @ConfigProperty(name = "archiv.scan.verzeichnis") String wurzel,
                           @ConfigProperty(name = "archiv.scan.mandanten") Optional<String> zuordnung,
                           @ConfigProperty(name = "archiv.scan.stabil") Duration stabil,
                           @ConfigProperty(name = "archiv.scan.ignorieren") String ignorieren) {
        this.empfang = empfang;
        this.kontext = kontext;
        this.aktiv = Arrays.stream(rolle.split(",")).map(String::trim).anyMatch("worker"::equals)
                && Stufe.aus(Optional.ofNullable(stufe)) != Stufe.P;
        this.dateien = new ScanDateien(Path.of(wurzel), ScanVerzeichnisse.lesen(zuordnung.orElse("")),
                new ScanStabilitaet(stabil, Pattern.compile(ignorieren)));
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
            dateien.abrufen(Instant.now(), (mandant, profil, datei, beobachtet) -> {
                try {
                    kontext.mit(mandant, () -> {
                        try {
                            empfang.annehmen(mandant, profil, datei, beobachtet);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
                } catch (RuntimeException e) {
                    LOG.warnf("Scan-Empfang für Mandant %s fehlgeschlagen, ursache=%s",
                            mandant.wert(), Ursachen.kette(e));
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
