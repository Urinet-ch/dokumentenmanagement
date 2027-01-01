package ch.urinet.archiv.gemeinsam.application;

import ch.urinet.archiv.gemeinsam.domain.WiederholungsAnfrage;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsEintrag;

import java.time.Instant;

/** Driven Port für idempotente Schreibanfragen im aktuellen Mandantenschema. */
public interface WiederholungsRegister {

    WiederholungsEintrag reservieren(WiederholungsAnfrage anfrage, Instant abgelaufenVor);

    int abgelaufeneLoeschen(Instant grenze);
}
