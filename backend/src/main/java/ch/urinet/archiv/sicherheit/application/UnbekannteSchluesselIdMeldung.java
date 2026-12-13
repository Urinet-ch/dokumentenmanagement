package ch.urinet.archiv.sicherheit.application;

import java.util.Optional;

/** Erfasst abgelehnte Prüfungen mit nicht zuordenbarer Schlüssel-ID. */
public interface UnbekannteSchluesselIdMeldung {

    void abgelehnt(Optional<String> quelle);
}
