package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;

import java.util.List;
import java.util.Optional;

/**
 * Eingerichtete Passkeys der Benutzer eines Mandanten als Befunde (Entscheid Fabian 23.12.2026): Jeder neu
 * festgestellte Passkey ergibt genau eine Alarm-Mail; leer, wenn kein Identitätsdienst angebunden ist. Ein vorhandener
 * Stand ist vollständig; bei einer unvollständigen Abfrage wird eine Ausnahme ausgelöst, damit der Abgleich ausbleibt.
 */
public interface PasskeyUeberwachung {
    Optional<List<Befund>> eingerichtet(MandantCode mandant);
}
