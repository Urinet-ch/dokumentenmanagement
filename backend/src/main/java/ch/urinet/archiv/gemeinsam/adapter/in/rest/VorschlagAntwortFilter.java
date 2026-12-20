package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class VorschlagAntwortFilter {

    private VorschlagAntwortFilter() {
    }

    public static JsonNode ohneQrCode(JsonNode daten) {
        if (daten == null || daten.isNull()) {
            return null;
        }
        if (!(daten instanceof ObjectNode objekt)) {
            throw new IllegalStateException("KI-Vorschlag ist kein JSON-Objekt");
        }
        ObjectNode bereinigt = objekt.deepCopy();
        bereinigt.remove("qrCode");
        return bereinigt;
    }
}
