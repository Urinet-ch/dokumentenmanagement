package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.domain.SteuerKategorie;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.UUID;

/** Fail-closed Platzhalter bis die Mandantenkonfiguration und Markierungsablage aus 33.1/33.2 vorliegen. */
@ApplicationScoped
public class PlatzhalterSteuerVorschlagAblage implements SteuerVorschlagAblage {

    @Override
    public List<SteuerKategorie> kategorien(MandantCode mandant) {
        return List.of();
    }

    @Override
    public void vorschlaegeSpeichern(UUID dokumentId, List<SteuerVorschlag> vorschlaege) {
        if (!vorschlaege.isEmpty()) {
            throw new IllegalStateException("Steuervorschläge können erst nach der Markierungsablage gespeichert werden");
        }
    }
}
