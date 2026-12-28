package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

@Alternative
@Priority(1)
@ApplicationScoped
public class ModellPortPruefungAttrappe extends ModellPortPruefung {

    @Override
    public boolean gehoertDemBenutzer(String modellAdresse) {
        return true;
    }
}
