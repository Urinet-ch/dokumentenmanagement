package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.time.Instant;
import java.util.Set;

/** Driven Port: aktive Mandanten, deren Webseite lesen und damit den öffentlichen Chat nutzen kann (Spec 03, Req 6.4). */
public interface WebseitenMandanten {

    /** Mandanten mit mindestens einem aktiven, zum Zeitpunkt nicht abgelaufenen Lese-Schlüssel. */
    Set<MandantCode> mitLeseSchluessel(Instant jetzt);
}
