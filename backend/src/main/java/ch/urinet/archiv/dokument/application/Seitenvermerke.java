package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.domain.Scanqualitaet;

import java.util.List;
import java.util.UUID;

/** Vermerke eines bereits auf Sichtbarkeit geprüften Dokuments. */
public interface Seitenvermerke {
    void speichern(UUID dokumentId, String volltext);

    List<Scanqualitaet.Vermerk> laden(UUID dokumentId);
}
