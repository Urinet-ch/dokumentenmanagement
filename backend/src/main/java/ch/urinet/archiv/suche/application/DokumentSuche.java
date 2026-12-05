package ch.urinet.archiv.suche.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Dokumente suchen (A2–A4, Req 14.1–14.5, 14.7). Die REST-Schicht prüft das Recht; hier bestimmt die
 * {@link Sichtregel} des Benutzers, welche Dokumente Treffer, Zähler und Seiten enthalten. Die Suche wird nicht
 * protokolliert (design.md «Protokoll und Manifest»), und der Suchbegriff kommt nie ins Log.
 */
@ApplicationScoped
@Transactional
public class DokumentSuche {

    private final SuchePort port;
    private final Function<Benutzer, Sichtregel> sichtregeln;
    private final BiFunction<MandantCode, Benutzer, Sichtregel> mandantenSichtregeln;

    @Inject
    public DokumentSuche(SuchePort port, SichtregelAnwendung sichtregeln) {
        this(port, sichtregeln::fuer, sichtregeln::fuer);
    }

    public DokumentSuche(SuchePort port) {
        this(port, Sichtregel::fuer, (mandant, benutzer) -> Sichtregel.fuer(benutzer));
    }

    private DokumentSuche(SuchePort port, Function<Benutzer, Sichtregel> sichtregeln,
                          BiFunction<MandantCode, Benutzer, Sichtregel> mandantenSichtregeln) {
        this.port = port;
        this.sichtregeln = sichtregeln;
        this.mandantenSichtregeln = mandantenSichtregeln;
    }

    /** Suche der PWA: mit Dateinamen in Auszug und Treffer (Req 14.8, 14.9). */
    public Suchergebnis suchen(Benutzer benutzer, Suchanfrage anfrage) {
        return suchen(benutzer, anfrage, true);
    }

    /** Suche der Webseiten-Erfassung: Dateinamen werden weder gesucht noch zurückgegeben (Req 3.13, Spec 03 Req 10). */
    public Suchergebnis suchen(Benutzer benutzer, Suchanfrage anfrage, boolean mitDateiname) {
        return port.suchen(anfrage, sichtregeln.apply(benutzer), mitDateiname);
    }

    /** Suche mit bereits aus dem verifizierten Anfragekontext aufgelöstem Mandanten. */
    public Suchergebnis suchen(Benutzer benutzer, MandantCode mandant, Suchanfrage anfrage) {
        return suchen(benutzer, mandant, anfrage, true);
    }

    public Suchergebnis suchen(Benutzer benutzer, MandantCode mandant, Suchanfrage anfrage, boolean mitDateiname) {
        Sichtregel regel = benutzer.rolle() == Rolle.TREUHAENDER
                ? mandantenSichtregeln.apply(mandant, benutzer) : Sichtregel.fuer(benutzer);
        return port.suchen(anfrage, regel, mitDateiname);
    }
}
