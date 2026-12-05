package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudgetErschoepft;
import ch.urinet.archiv.ki.application.SteuerNachlaufDeaktiviert;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufSpeichern;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Führt den ausdrücklich eingereihten KI-Nachlauf ausschliesslich auf archivierten IDs aus. */
@ApplicationScoped
public class SteuerKiNachlaufHandler implements AuftragHandler {

    public static final AuftragTyp TYP = new AuftragTyp("STEUER_KI_NACHLAUF");
    private static final Logger LOG = Logger.getLogger(SteuerKiNachlaufHandler.class);

    private final SteuerNachlaufPort nachlauf;
    private final SteuerNachlaufSpeichern speichern;
    private final SteuerNachlaufBudget budget;
    private final MetadatenExtraktion extraktion;
    private final SteuerVorschlagAblage ablage;

    public SteuerKiNachlaufHandler(SteuerNachlaufPort nachlauf, SteuerNachlaufSpeichern speichern,
                                   SteuerNachlaufBudget budget, MetadatenExtraktion extraktion,
                                   SteuerVorschlagAblage ablage) {
        this.nachlauf = nachlauf;
        this.speichern = speichern;
        this.budget = budget;
        this.extraktion = extraktion;
        this.ablage = ablage;
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        List<UUID> ids = new java.util.ArrayList<>();
        for (int nummer = 1; ; nummer++) {
            Optional<UUID> id = auftrag.nutzlast().uuid("dokument" + nummer);
            if (id.isEmpty()) {
                break;
            }
            ids.add(id.get());
        }
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Nutzlast ohne ausgewählte Dokumente");
        }
        long maske = auftrag.nutzlast().zahl("fertigMaske").orElse(0);
        long erlaubt = (1L << ids.size()) - 1;
        if (maske < 0 || (maske & ~erlaubt) != 0) {
            throw new IllegalStateException("Ungültiger Nachlauf-Fortschritt");
        }
        Set<UUID> offen = new java.util.LinkedHashSet<>();
        for (int i = 0; i < ids.size(); i++) {
            if ((maske & (1L << i)) == 0) {
                offen.add(ids.get(i));
            }
        }
        if (offen.isEmpty()) {
            return;
        }
        steuerfunktionPruefen();
        if (!budget.darfFortsetzen()) {
            LOG.warnf("Steuer-KI-Nachlauf nach %d von %d Dokumenten wegen erreichtem Budget gestoppt",
                    Long.bitCount(maske), ids.size());
            throw new SteuerNachlaufBudgetErschoepft();
        }
        var belege = nachlauf.archivierteDokumenteLaden(offen).stream()
                .collect(java.util.stream.Collectors.toMap(SteuerNachlaufPort.ArchivierterBeleg::id, beleg -> beleg));
        MandantCode mandant = auftrag.mandant();
        for (int nummer = 0; nummer < ids.size(); nummer++) {
            UUID id = ids.get(nummer);
            long bit = 1L << nummer;
            if ((maske & bit) != 0) {
                continue;
            }
            steuerfunktionPruefen();
            if (!budget.darfFortsetzen()) {
                LOG.warnf("Steuer-KI-Nachlauf nach %d von %d Dokumenten wegen erreichtem Budget gestoppt",
                        Long.bitCount(maske), ids.size());
                throw new SteuerNachlaufBudgetErschoepft();
            }
            SteuerNachlaufPort.ArchivierterBeleg beleg = belege.get(id);
            if (beleg == null) {
                throw new IllegalStateException("Dokument ist nicht archiviert oder nicht sichtbar");
            }
            var eingabe = new MetadatenExtraktion.Eingabe(id, mandant, beleg.text(), Optional.empty(),
                    Optional.empty(), beleg.eingang(), Optional.empty(), true);
            java.util.Optional<Vorschlag> ergebnis;
            try {
                steuerfunktionPruefen();
                ergebnis = extraktion.vorschlagen(eingabe);
            } catch (SteuerNachlaufBudgetErschoepft e) {
                LOG.warnf("Steuer-KI-Nachlauf nach %d von %d Dokumenten wegen erreichtem Budget gestoppt",
                        Long.bitCount(maske), ids.size());
                throw e;
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Steuer-KI-Nachlauf unterbrochen");
            }
            List<SteuerVorschlag> vorschlaege = ergebnis.map(Vorschlag::steuerVorschlaege)
                    .orElseThrow(() -> new IllegalStateException("KI-Nachlauf ohne verwertbare Modellantwort"));
            maske |= bit;
            speichern.speichern(auftrag, id, vorschlaege, maske);
            LOG.infof("Steuer-KI-Nachlauf für Dokument %s mit %d Vorschlägen beendet", id, vorschlaege.size());
        }
    }

    private void steuerfunktionPruefen() {
        if (!ablage.steuerfunktionAktiv()) {
            throw new SteuerNachlaufDeaktiviert();
        }
    }
}
