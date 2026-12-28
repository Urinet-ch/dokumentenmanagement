package ch.urinet.archiv.konfiguration.application;

import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Abfrage bestätigter Dokumente für die deklarativen Regeln. */
public interface RegelDatenPort {

    /**
     * {@code true}, wenn ein anderes bestätigtes Dokument dieselben Werte trägt. Mit {@code sperren} serialisiert der
     * Aufruf gleiche Werte derselben Regel bis zum Commit (nur Schreibpfade; Lesepfade sperren nicht).
     */
    boolean dubletteVorhanden(String art, boolean ueberAlleArten, List<String> felder, List<Object> werte,
                              UUID dokumentId, boolean sperren);

    /** Dokument-IDs, für die mindestens ein anderes bestätigtes Dokument dieselben Werte trägt. */
    default Set<UUID> dublettenVorhanden(String art, boolean ueberAlleArten, List<String> felder,
                                         Map<UUID, List<Object>> werteJeDokument) {
        Set<UUID> treffer = new LinkedHashSet<>();
        werteJeDokument.forEach((id, werte) -> {
            if (dubletteVorhanden(art, ueberAlleArten, felder, werte, id, false)) {
                treffer.add(id);
            }
        });
        return Set.copyOf(treffer);
    }
}
