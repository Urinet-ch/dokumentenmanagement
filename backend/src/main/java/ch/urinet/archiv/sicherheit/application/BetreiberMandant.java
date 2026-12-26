package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class BetreiberMandant {

    private final String code;

    public BetreiberMandant(@ConfigProperty(name = "archiv.zugang.betreiber-mandant", defaultValue = "urinet")
                            String code) {
        this.code = code;
    }

    public boolean istBetreiber(MandantCode mandant) {
        return mandant.wert().equals(code);
    }
}
