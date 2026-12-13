package ch.urinet.archiv.protokoll.application;

import java.util.Optional;
import java.util.UUID;

/** Meldet einen fehlgeschlagenen Eintrag einer Zugriffsverweigerung. */
public interface ProtokollFehlerMelder {

    void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                            Optional<String> aktion, RuntimeException ursache);
}
