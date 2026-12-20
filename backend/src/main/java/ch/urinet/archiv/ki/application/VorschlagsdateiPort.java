package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.Vorschlagsdatei;

/** Driven Port: JSON-Form der Vorschlagsdatei {@code urinet-vorschlag-v1} (Spec 09, Req 17). */
public interface VorschlagsdateiPort {

    /** @throws IllegalArgumentException wenn die Datei das Format verletzt */
    Vorschlagsdatei lesen(byte[] bytes);

    byte[] schreiben(Vorschlagsdatei datei);
}
