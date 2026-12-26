package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;

public interface ZugangEinstellungPort {

    record Aenderung(ZugangEinstellung vorher, ZugangEinstellung aktuell) {
    }

    ZugangEinstellung lesen();

    Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten, String benutzer);
}
