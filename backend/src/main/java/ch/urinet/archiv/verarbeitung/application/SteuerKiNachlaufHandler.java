package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudgetErschoepft;
import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufSpeichern;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.util.List;
import java.util.ArrayList;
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

    public SteuerKiNachlaufHandler(SteuerNachlaufPort nachlauf, SteuerNachlaufSpeichern speichern,
                                   SteuerNachlaufBudget budget, MetadatenExtraktion extraktion) {
        this.nachlauf = nachlauf;
        this.speichern = speichern;
        this.budget = budget;
        this.extraktion = extraktion;
    }

    @Override
    public AuftragTyp typ() {
        return TYP;
    }

    @Override
    public void ausfuehren(Auftrag auftrag) throws Exception {
        List<UUID> ids = new ArrayList<>();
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
        if (!budget.darfFortsetzen()) {
            LOG.warnf("Steuer-KI-Nachlauf für Auftrag %d wegen erreichtem Budget gestoppt", auftrag.id());
            throw new SteuerNachlaufBudgetErschoepft();
        }
        var belege = nachlauf.archivierteDokumenteLaden(Set.copyOf(ids)).stream()
                .collect(java.util.stream.Collectors.toMap(SteuerNachlaufPort.ArchivierterBeleg::id, beleg -> beleg));
        MandantCode mandant = auftrag.mandant();
        for (UUID id : ids) {
            if (!budget.darfFortsetzen()) {
                LOG.warnf("Steuer-KI-Nachlauf nach %d von %d Dokumenten wegen erreichtem Budget gestoppt",
                        ids.indexOf(id), ids.size());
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
                ergebnis = extraktion.vorschlagen(eingabe);
            } catch (SteuerNachlaufBudgetErschoepft e) {
                LOG.warnf("Steuer-KI-Nachlauf nach %d von %d Dokumenten wegen erreichtem Budget gestoppt",
                        ids.indexOf(id), ids.size());
                throw e;
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException("Steuer-KI-Nachlauf unterbrochen");
            }
            List<SteuerVorschlag> vorschlaege = ergebnis.map(Vorschlag::steuerVorschlaege).orElse(List.of());
            if (!vorschlaege.isEmpty()) {
                speichern.speichern(auftrag, id, vorschlaege);
            }
            LOG.infof("Steuer-KI-Nachlauf für Dokument %s mit %d Vorschlägen beendet", id, vorschlaege.size());
        }
    }
}
