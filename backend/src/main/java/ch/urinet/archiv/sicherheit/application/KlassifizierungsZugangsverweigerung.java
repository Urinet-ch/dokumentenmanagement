package ch.urinet.archiv.sicherheit.application;

import java.util.Optional;

/** Protokolliert nur sichere, normalisierte Angaben zu abgewiesenen Klassifizierungszugriffen. */
public interface KlassifizierungsZugangsverweigerung {

    void verweigert(Optional<String> tokenPrincipal, Pfadklasse pfadklasse, Grund grund);

    enum Pfadklasse {
        ABHOLEN, SEITE, VORSCHLAG, FREIGEBEN, ANDERER_PFAD
    }

    enum Grund {
        TAILNET
    }
}
