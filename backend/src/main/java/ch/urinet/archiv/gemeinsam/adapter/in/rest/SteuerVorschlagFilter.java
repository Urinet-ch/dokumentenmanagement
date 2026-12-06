package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Entfernt Steuerinformationen aus allgemeinen KI-Vorschlagsantworten ohne Steuerrecht. */
public final class SteuerVorschlagFilter {

    private SteuerVorschlagFilter() {
    }

    public static JsonNode ohneSteuerdaten(JsonNode daten) {
        if (daten == null || daten.isNull()) {
            return null;
        }
        if (!(daten instanceof ObjectNode objekt)) {
            throw new IllegalStateException("KI-Vorschlag oder Sicherheit ist kein JSON-Objekt");
        }
        ObjectNode bereinigt = objekt.deepCopy();
        bereinigt.remove("steuerVorschlaege");
        return bereinigt;
    }
}
