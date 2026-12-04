package ch.urinet.archiv.steuer.adapter.out.configuration;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;

/** Fail-closed bis zur Integration der Jahresfreigabe aus Aufgabe 33.3. */
@ApplicationScoped
public class SteuerSichtfilterPlatzhalter implements SteuerSichtfilter {
    private final SecurityIdentity identitaet;

    public SteuerSichtfilterPlatzhalter(SecurityIdentity identitaet) {
        this.identitaet = identitaet;
    }

    @Override
    public void pruefen(int steuerjahr) {
        if (!identitaet.hasRole("inhaber")) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }
}
