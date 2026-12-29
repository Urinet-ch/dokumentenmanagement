package ch.urinet.archiv.sicherheit.application;

import java.util.Optional;

/** Protokolliert nur sichere, normalisierte Angaben zu abgewiesenen Klassifizierungszugriffen. */
public interface KlassifizierungsZugangsverweigerung {

    void verweigert(Optional<String> tokenPrincipal, Optional<String> mandant, Pfadklasse pfadklasse, Grund grund,
                    Optional<String> quellAdresse);

    enum Pfadklasse {
        ABHOLEN, SEITE, VORSCHLAG, FREIGEBEN, ANDERER_PFAD
    }

    enum Grund {
        TAILNET
    }
}
