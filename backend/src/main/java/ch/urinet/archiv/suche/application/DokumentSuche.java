package ch.urinet.archiv.suche.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

/**
 * Dokumente suchen (A2–A4, Req 14.1–14.5, 14.7). Die REST-Schicht prüft das Recht; hier bestimmt die
 * {@link Sichtregel} des Benutzers, welche Dokumente Treffer, Zähler und Seiten enthalten. Die Suche wird nicht
 * protokolliert (design.md «Protokoll und Manifest»), und der Suchbegriff kommt nie ins Log.
 */
@ApplicationScoped
@Transactional
public class DokumentSuche {

    private final SuchePort port;

    public DokumentSuche(SuchePort port) {
        this.port = port;
    }

    /** Suche der PWA: mit Dateinamen in Auszug und Treffer (Req 14.8, 14.9). */
    public Suchergebnis suchen(Benutzer benutzer, Suchanfrage anfrage) {
        return suchen(benutzer, anfrage, true);
    }

    /** Suche der Webseiten-Erfassung: Dateinamen werden weder gesucht noch zurückgegeben (Req 3.13, Spec 03 Req 10). */
    public Suchergebnis suchen(Benutzer benutzer, Suchanfrage anfrage, boolean mitDateiname) {
        return suchen(Sichtregel.fuer(benutzer), anfrage, mitDateiname);
    }

    public Suchergebnis suchen(Sichtregel sichtregel, Suchanfrage anfrage, boolean mitDateiname) {
        return port.suchen(anfrage, sichtregel, mitDateiname);
    }
}
