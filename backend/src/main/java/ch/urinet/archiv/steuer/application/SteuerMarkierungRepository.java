package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.steuer.domain.SteuerMarkierung;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SteuerMarkierungRepository {

    void anlegen(SteuerMarkierung markierung);

    List<SteuerMarkierung> fuerDokument(UUID dokumentId);

    Optional<SteuerMarkierung> aktuelle(UUID id, boolean sperren);

    List<SteuerMarkierung> historie(UUID id);

    boolean versionAnhaengen(SteuerMarkierung markierung, int erwarteteVersion);
}
