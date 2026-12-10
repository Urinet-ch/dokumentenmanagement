package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Befund;

/** Beansprucht ein Benachrichtigungsfenster unabhängig von der Dokumenttransaktion. */
public interface StapelAlarmSpeicher {
    boolean beanspruchen(MandantCode mandant, Befund befund);
}
