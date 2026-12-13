package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.dokument.application.Bestaetigung;
import ch.urinet.archiv.ki.application.chat.DokumentZeigen;
import ch.urinet.archiv.ki.domain.chat.DokumentDaten;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.List;
import java.util.Map;

/**
 * Kennzeichnet Dokumenttexte in Werkzeugantworten als Daten (Spec 02, Req 5.3): {@code inhalt} und {@code auszug}
 * gehen in den Block von {@link DokumentDaten}; weitere gespeicherte Textfelder werden einzeilig bereinigt.
 * Der interne Rerankerwert {@code aehnlichkeit} wird nicht an das Modell weitergegeben. Eine Antwort, die kein JSON
 * ist, geht nie unverändert an das Modell, sondern als {@code {"fehler":"Werkzeug nicht verfügbar"}}.
 */
final class DokumentTexte {

    static final List<String> FELDER = List.of("inhalt", "auszug");
    static final List<String> WISSEN_FELDER = List.of("titel", "beschreibung", "reiheCode", "reiheName", "ausgabe",
            "kategorieName", "kategorie", "partner");
    private static final Map<String, Integer> GESPEICHERTE_TEXTFELDER = Map.of(
            "titel", Bestaetigung.TITEL_MAX,
            "partner", Bestaetigung.PARTNER_MAX,
            "partnerName", Bestaetigung.PARTNER_MAX,
            "belegnummer", Bestaetigung.PARTNER_MAX,
            "hoechste", Bestaetigung.PARTNER_MAX,
            "gruppe", Bestaetigung.PARTNER_MAX,
            "beschreibung", Bestaetigung.TITEL_MAX,
            "kuendigungsfrist", Bestaetigung.TITEL_MAX);
    static final String NICHT_VERFUEGBAR = "{\"fehler\":\"Werkzeug nicht verfügbar\"}";

    private DokumentTexte() {
    }

    static String kennzeichnen(ObjectMapper json, String antwort) {
        return kennzeichnen(json, antwort, false);
    }

    static String kennzeichnen(ObjectMapper json, String antwort, boolean wissen) {
        try {
            JsonNode wurzel = json.readTree(antwort);
            if (wurzel == null || !wurzel.isContainerNode()) {
                return NICHT_VERFUEGBAR;
            }
            kennzeichnen(wurzel, wissen);
            return json.writeValueAsString(wurzel);
        } catch (JsonProcessingException e) {
            return NICHT_VERFUEGBAR;
        }
    }

    private static void kennzeichnen(JsonNode knoten, boolean wissen) {
        if (knoten instanceof ObjectNode objekt) {
            objekt.remove("aehnlichkeit");
            for (String feld : FELDER) {
                JsonNode wert = objekt.get(feld);
                if (wert != null && wert.isTextual()) {
                    objekt.put(feld, DokumentDaten.kennzeichnen(wert.asText()));
                }
            }
            GESPEICHERTE_TEXTFELDER.forEach((feld, max) -> {
                JsonNode wert = objekt.get(feld);
                if (wert != null && wert.isTextual()) {
                    objekt.put(feld, DokumentZeigen.einzeilig(wert.asText(), max));
                }
            });
            JsonNode tags = objekt.get("tags");
            if (tags instanceof ArrayNode array) {
                for (int i = 0; i < array.size(); i++) {
                    JsonNode tag = array.get(i);
                    if (tag.isTextual()) {
                        array.set(i, TextNode.valueOf(DokumentZeigen.einzeilig(tag.asText(), Bestaetigung.TAG_MAX)));
                    }
                }
            }
            if (wissen) {
                for (String feld : WISSEN_FELDER) {
                    JsonNode wert = objekt.get(feld);
                    if (wert != null && wert.isTextual()) {
                        objekt.put(feld, DokumentDaten.kennzeichnen(wert.asText()));
                    }
                }
            }
            objekt.forEach(k -> {
                if (k.isContainerNode()) {
                    kennzeichnen(k, wissen);
                }
            });
        } else {
            knoten.forEach(k -> kennzeichnen(k, wissen));
        }
    }
}
