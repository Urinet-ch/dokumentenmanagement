package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.verarbeitung.application.SpeicherAlarm;
import ch.urinet.archiv.verarbeitung.application.SpeicherUeberwachung.Stufe;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

@ApplicationScoped
public class ScanPlatzWaechter {
    private static final Logger LOG = Logger.getLogger(ScanPlatzWaechter.class);

    @FunctionalInterface
    interface FreierPlatz {
        long lesen(Path verzeichnis) throws IOException;
    }

    private final long warnschwelle;
    private final long hartschwelle;
    private final SpeicherAlarm alarm;
    private final FreierPlatz freierPlatz;
    private final Set<Stufe> gemeldet = EnumSet.noneOf(Stufe.class);
    private Stufe letzteStufe;

    @Inject
    public ScanPlatzWaechter(
            @ConfigProperty(name = "archiv.scan.platz.warnschwelle") long warnschwelle,
            @ConfigProperty(name = "archiv.scan.platz.hartschwelle") long hartschwelle,
            @ConfigProperty(name = "archiv.scan.max-groesse") long maxGroesse,
            SpeicherAlarm alarm) {
        this(warnschwelle, hartschwelle, maxGroesse, alarm, verzeichnis -> {
            if (!Files.exists(verzeichnis, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(verzeichnis)) {
                throw new IOException("Scan-Eingang ist nicht verfügbar");
            }
            return Files.getFileStore(verzeichnis).getUsableSpace();
        });
    }

    ScanPlatzWaechter(long warnschwelle, long hartschwelle, long maxGroesse, SpeicherAlarm alarm,
                      FreierPlatz freierPlatz) {
        if (maxGroesse < 1 || hartschwelle < maxGroesse || warnschwelle <= hartschwelle) {
            throw new IllegalArgumentException("archiv.scan.platz: max-groesse <= hartschwelle < warnschwelle verlangt");
        }
        this.warnschwelle = warnschwelle;
        this.hartschwelle = hartschwelle;
        this.alarm = alarm;
        this.freierPlatz = freierPlatz;
    }

    public synchronized void pruefen(Path verzeichnis) throws IOException {
        long frei;
        try {
            frei = freierPlatz.lesen(verzeichnis);
        } catch (IOException e) {
            LOG.errorf("Freier Platz des Scan-Eingangs konnte nicht geprüft werden (%s)", e.getClass().getName());
            throw e;
        }
        if (frei < 0) {
            throw new IOException("Freier Platz des Scan-Eingangs ist ungültig");
        }
        Stufe stufe = frei < hartschwelle ? Stufe.KRITISCH : frei < warnschwelle ? Stufe.WARNUNG : null;
        if (stufe != letzteStufe) {
            if (stufe == null) {
                LOG.info("Freier Platz des Scan-Eingangs ist wieder über der Warnschwelle");
            } else {
                LOG.warnf("Freier Platz des Scan-Eingangs unter Schwelle: stufe=%s", stufe);
            }
            letzteStufe = stufe;
        }
        gemeldet.removeIf(bereits -> stufe == null || bereits.compareTo(stufe) > 0);
        if (stufe != null && !gemeldet.contains(stufe) && alarm.scanEingangPlatzKnapp(stufe, frei)) {
            gemeldet.addAll(EnumSet.range(Stufe.WARNUNG, stufe));
        }
        if (frei < hartschwelle) {
            throw new ScanPlatzUnterschritten();
        }
    }
}
