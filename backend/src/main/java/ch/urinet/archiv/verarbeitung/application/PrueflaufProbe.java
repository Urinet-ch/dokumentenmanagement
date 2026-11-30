package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PrueflaufProbe {

    private final PrueflaufHandler prueflauf;
    private final MandantKontext kontext;

    public PrueflaufProbe(PrueflaufHandler prueflauf, MandantKontext kontext) {
        this.prueflauf = prueflauf;
        this.kontext = kontext;
    }

    public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
        return kontext.mit(mandant, () -> {
            try {
                return prueflauf.probe(mandant);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Prüflauf unterbrochen", e);
            }
        });
    }
}
