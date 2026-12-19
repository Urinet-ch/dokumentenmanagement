package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class PrueflaufManuell {

    private final PrueflaufHandler handler;
    private final PrueflaufSpeichern speichern;
    private final PrueflaufSperre sperre;
    private final MandantKontext kontext;

    public PrueflaufManuell(PrueflaufHandler handler, PrueflaufSpeichern speichern,
                            PrueflaufSperre sperre, MandantKontext kontext) {
        this.handler = handler;
        this.speichern = speichern;
        this.sperre = sperre;
        this.kontext = kontext;
    }

    public PrueflaufHandler.ErgebnisProbe ausfuehren(MandantCode mandant) {
        try (PrueflaufSperre.Sperre gehalten = sperre.versuchen(mandant)
                .orElseThrow(PrueflaufSperre.Belegt::new)) {
            return kontext.mit(mandant, () -> {
                if (speichern.prueflaufOffen()) {
                    throw new PrueflaufSperre.Belegt();
                }
                try {
                    return handler.manuell(mandant);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Prüflauf unterbrochen", e);
                }
            });
        }
    }
}
