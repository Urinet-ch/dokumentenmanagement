package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.StapelTrenner;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.SystemException;
import jakarta.transaction.TransactionManager;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Setzt die Zeitgrenze, bevor die transaktionale Erfassung beginnt. */
@ApplicationScoped
public class StapelTrennungSpeichern {
    private static final Logger LOG = Logger.getLogger(StapelTrennungSpeichern.class);

    private final StapelTrennungTransaktion transaktion;
    private final TransactionManager transaktionen;
    private final int zeitgrenzeSekunden;

    public StapelTrennungSpeichern(StapelTrennungTransaktion transaktion, TransactionManager transaktionen,
                                   @ConfigProperty(name = "archiv.stapel.trennung.transaktion-zeitgrenze")
                                   Duration zeitgrenze,
                                   @ConfigProperty(name = "archiv.auftrag.zeitgrenze.STAPEL_TRENNEN")
                                   Duration auftragZeitgrenze,
                                   @ConfigProperty(name = "archiv.stapel.trennung.anweisung-zeitgrenze")
                                   Duration anweisung,
                                   @ConfigProperty(name = "archiv.stapel.trennung.sperre-wartezeit")
                                   Duration sperre) {
        if (zeitgrenze.isNegative() || zeitgrenze.toSeconds() < 1 || zeitgrenze.compareTo(auftragZeitgrenze) >= 0
                || anweisung.isNegative() || anweisung.isZero() || anweisung.compareTo(zeitgrenze) >= 0
                || sperre.isNegative() || sperre.isZero() || sperre.compareTo(zeitgrenze) >= 0) {
            throw new IllegalArgumentException("Zeitgrenzen der Stapeltrennung müssen gültig und unter "
                    + "archiv.auftrag.zeitgrenze.STAPEL_TRENNEN liegen");
        }
        this.transaktion = transaktion;
        this.transaktionen = transaktionen;
        this.zeitgrenzeSekunden = Math.toIntExact(zeitgrenze.toSeconds());
    }

    public boolean erfassenUndTrennen(Auftrag auftrag, UUID stapelId, StapelTrenner.Ergebnis ergebnis,
                                      List<Auszug> auszüge,
                                      List<StapelTrennungSpeicher.Meldung> meldungen) throws Exception {
        transaktionen.setTransactionTimeout(zeitgrenzeSekunden);
        try {
            return transaktion.erfassenUndTrennen(auftrag, stapelId, ergebnis, auszüge, meldungen);
        } finally {
            try {
                transaktionen.setTransactionTimeout(0);
            } catch (SystemException e) {
                LOG.warnf("Zeitgrenze der Stapeltrennung nicht zurückgesetzt: %s", e.getClass().getSimpleName());
            }
        }
    }

    public record Auszug(StapelTrenner.Dokument dokument, Path pfad) {
    }

    static final class StapelAuszugAbgelehnt extends RuntimeException {
        private final int seite;

        StapelAuszugAbgelehnt(int seite) {
            super("Stapel-Auszug abgelehnt");
            this.seite = seite;
        }

        int seite() {
            return seite;
        }
    }
}
