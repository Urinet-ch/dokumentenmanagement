package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.startseite.domain.StartseitenElement;

import java.util.Set;

/** Sichtbare Kacheln nach Rolle, Rechtematrix und Funktionsschaltern des aktuellen Mandanten. */
public interface ElementSichtbarkeit {

    Set<StartseitenElement> sichtbar(Benutzer benutzer, MandantCode mandant);
}
