package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.ki.application.chat.SichtregelPort;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.SichtregelAnwendung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import jakarta.enterprise.context.ApplicationScoped;

/** Bindet den lesenden Sichtregel-Port des Chats an die zentrale Berechtigungsanwendung an. */
@ApplicationScoped
public class SichtregelAdapter implements SichtregelPort {

    private final SichtregelAnwendung sichtregeln;

    public SichtregelAdapter(SichtregelAnwendung sichtregeln) {
        this.sichtregeln = sichtregeln;
    }

    @Override
    public Sichtregel fuer(Benutzer benutzer) {
        return sichtregeln.fuer(benutzer);
    }

    @Override
    public Sichtregel fuer(MandantCode mandant, Benutzer benutzer) {
        return sichtregeln.fuer(mandant, benutzer);
    }
}
