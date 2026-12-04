package ch.urinet.archiv.steuer.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Set;

@ApplicationScoped
public class SteuerSichtfilterPlatzhalter implements SteuerSichtfilter {
    @Override
    public void pruefen(int steuerjahr, Set<String> rollen) {
        if (!rollen.contains("inhaber")) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }
}
