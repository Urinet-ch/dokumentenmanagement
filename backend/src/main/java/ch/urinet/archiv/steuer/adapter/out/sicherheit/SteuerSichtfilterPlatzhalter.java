package ch.urinet.archiv.steuer.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;

/** Fail-closed Basis; Jahresfreigabe und vollständige Dokumentsicht ergänzt der CDI-Decorator. */
@ApplicationScoped
public class SteuerSichtfilterPlatzhalter implements SteuerSichtfilter {
    private final SecurityIdentity identitaet;

    public SteuerSichtfilterPlatzhalter(SecurityIdentity identitaet) {
        this.identitaet = identitaet;
    }

    @Override
    public void pruefen(SteuerAktion aktion, int steuerjahr) {
        if (!identitaet.hasRole("inhaber")) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
    }
}
