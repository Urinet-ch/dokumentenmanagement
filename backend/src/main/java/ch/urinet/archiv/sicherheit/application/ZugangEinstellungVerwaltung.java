package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ZugangEinstellungVerwaltung {

    private final ZugangEinstellungPort einstellungen;
    private final ZugangZustandCache zustand;

    public ZugangEinstellungVerwaltung(ZugangEinstellungPort einstellungen, ZugangZustandCache zustand) {
        this.einstellungen = einstellungen;
        this.zustand = zustand;
    }

    public ZugangEinstellung lesen() {
        try {
            return einstellungen.lesen();
        } catch (ZugangSpeicherfehler e) {
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
    }

    public ZugangEinstellung aendern(int version, boolean nurTailnet, boolean ausnahmeWebseiten,
                                      boolean bestaetigt, boolean tailnetWeg, String benutzer) {
        if (nurTailnet && !bestaetigt) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (nurTailnet && !tailnetWeg) {
            throw new FachFehler(Fehlercode.ZUGANG_NICHT_TAILNET);
        }
        try {
            ZugangEinstellung aktualisiert = einstellungen.aendern(version, nurTailnet, ausnahmeWebseiten, benutzer);
            zustand.veroeffentlichen(aktualisiert);
            return aktualisiert;
        } catch (ZugangVersionKonflikt e) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        } catch (ZugangSpeicherfehler e) {
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        }
    }
}
