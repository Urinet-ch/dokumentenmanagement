package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.application.chat.KennzahlAbfrage;
import ch.urinet.archiv.ki.application.chat.OffenePostenAbfrage;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FinanzWerkzeugTesthilfe {
    private static final ObjectMapper JSON = new ObjectMapper();

    private FinanzWerkzeugTesthilfe() {
    }

    public static ChatEreignis.WerkzeugErgebnis ergebnis(String name, UUID id) throws JsonProcessingException {
        Object antwort = switch (name) {
            case "kennzahl" -> new KennzahlAbfrage.Antwort("EINNAHMEN", "01.01.2026", "31.12.2026",
                    "KEINE", "BELEGDATUM", List.of(new KennzahlAbfrage.Zeile("Total", "CHF 100.00", 1)),
                    "CHF 100.00", new KennzahlAbfrage.Datenstand("14.11.2026 09:00", 1, "nach Rechnungsdatum"),
                    List.of(id.toString()), 0L, null);
            case "offene_posten" -> new OffenePostenAbfrage.Antwort("14.11.2026", "EINNAHME",
                    new OffenePostenAbfrage.Fenster("16.08.2026", "14.12.2026"),
                    List.of(new OffenePostenAbfrage.Posten(id.toString(), "2026-001", "Beispiel", "CHF 100.00",
                            "14.11.2026", false, "UNBEKANNT", "/dokument/" + id)), 1,
                    new OffenePostenAbfrage.Datenstand("14.11.2026 09:00", 1, "nach Fälligkeit"), null);
            default -> throw new IllegalArgumentException(name);
        };
        return WerkzeugErgebnisse.abbilden(JSON, name, "{}", JSON.writeValueAsString(antwort), Instant::now);
    }
}
