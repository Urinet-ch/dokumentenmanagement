package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.domain.Scanqualitaet;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Vermerke eines bereits auf Sichtbarkeit geprüften Dokuments. */
public interface Seitenvermerke {
    void speichern(UUID dokumentId, String volltext);

    Map<UUID, List<Scanqualitaet.Vermerk>> laden(List<UUID> dokumentIds);
}
