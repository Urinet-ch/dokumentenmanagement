package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;

import java.util.List;
import java.util.UUID;

/** Speichert die vollständig analysierten Seiten im aktuellen Mandanten. */
public interface SeitenAnalyseSpeicher {
    void speichern(UUID stapel, List<AnalysierteSeite> seiten);
}
