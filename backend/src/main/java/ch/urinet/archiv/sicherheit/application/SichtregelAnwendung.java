package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/** Ergänzt die normale Dokumentensicht im Privatmandanten um aktive Jahresfreigaben des Treuhänders. */
@ApplicationScoped
public class SichtregelAnwendung {

    private final MandantAufloesung aufloesung;
    private final MandantRegister mandanten;
    private final JahresfreigabeRepository freigaben;

    public SichtregelAnwendung(MandantAufloesung aufloesung, MandantRegister mandanten,
                               JahresfreigabeRepository freigaben) {
        this.aufloesung = aufloesung;
        this.mandanten = mandanten;
        this.freigaben = freigaben;
    }

    @Transactional
    public Sichtregel fuer(Benutzer benutzer) {
        Sichtregel regel = Sichtregel.fuer(benutzer);
        if (benutzer.rolle() != Rolle.TREUHAENDER) {
            return regel;
        }
        return fuer(aufloesung.pruefen(), benutzer);
    }

    /** Für asynchrone Arbeit mit dem Mandanten, den die API aus dem geprüften Token festgehalten hat. */
    @Transactional
    public Sichtregel fuer(MandantCode code, Benutzer benutzer) {
        Sichtregel regel = Sichtregel.fuer(benutzer);
        if (benutzer.rolle() != Rolle.TREUHAENDER) {
            return regel;
        }
        Mandant mandant = mandanten.finden(code)
                .orElseThrow(() -> new MandantVerweigert("Mandant konnte nicht eindeutig aufgelöst werden"));
        if (!mandant.privatmandant()) {
            return regel;
        }
        return regel.mitJahresfreigaben(freigaben.freigegebeneJahre(code, benutzer.id()));
    }
}
