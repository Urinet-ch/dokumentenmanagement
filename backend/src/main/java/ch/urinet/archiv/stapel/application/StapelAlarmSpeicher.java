package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Beansprucht ein Benachrichtigungsfenster unabhängig von der Dokumenttransaktion. */
public interface StapelAlarmSpeicher {
    Optional<Instant> beanspruchen(MandantCode mandant, Befund befund);

    /** Bestätigt den Versand für den aktuellen Anspruch. */
    void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch);

    /** Gibt einen fehlgeschlagenen Versand frei, sofern der Befund noch diesen Anspruch trägt. */
    void freigeben(MandantCode mandant, Befund befund, Instant anspruch);

    /** Fehlgeschlagene Zustellungen, die der wiederkehrende Überwachungstakt erneut versuchen soll. */
    List<Befund> offeneZustellungen(MandantCode mandant);
}
