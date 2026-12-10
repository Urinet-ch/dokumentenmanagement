package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.verarbeitung.application.Auftrag;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public interface StapelAnalyseSpeicher {
    Stand laden(UUID id);

    void speichern(Auftrag auftrag, UUID id, List<AnalysierteSeite> seiten);

    void fehlgeschlagen(UUID id, String meldung);

    record Stand(String status, String schluessel, String version, String sha256, long groesse,
                 BigDecimal schwelle) {
    }
}
