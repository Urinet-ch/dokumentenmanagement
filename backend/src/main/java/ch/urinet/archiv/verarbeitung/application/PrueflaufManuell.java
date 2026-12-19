package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

@ApplicationScoped
public class PrueflaufManuell {

    private static final Logger LOG = Logger.getLogger(PrueflaufManuell.class);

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
        PrueflaufSperre.Sperre gehalten = sperre.versuchen(mandant).orElseThrow(PrueflaufSperre.Belegt::new);
        PrueflaufHandler.ErgebnisProbe ergebnis;
        try {
            ergebnis = kontext.mit(mandant, () -> {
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
        } catch (RuntimeException | Error e) {
            try {
                gehalten.close();
            } catch (RuntimeException | Error freigabe) {
                e.addSuppressed(freigabe);
            }
            throw e;
        }
        try {
            gehalten.close();
        } catch (RuntimeException e) {
            LOG.warnf("Prüflauf %s abgeschlossen, Sperrfreigabe fehlgeschlagen (ursache=%s)",
                    ergebnis.laufId(), Ursachen.kette(e));
        }
        return ergebnis;
    }
}
