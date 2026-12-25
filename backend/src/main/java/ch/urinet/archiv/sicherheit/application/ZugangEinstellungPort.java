package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;

public interface ZugangEinstellungPort {

    ZugangEinstellung lesen();

    ZugangEinstellung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten, String benutzer);
}
