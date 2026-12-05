package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;

/** Lesender Port, um Chatfragen und Werkzeugaufrufe auf die aktuelle Dokumentensicht zu begrenzen. */
public interface SichtregelPort {

    Sichtregel fuer(Benutzer benutzer);

    Sichtregel fuer(MandantCode mandant, Benutzer benutzer);
}
