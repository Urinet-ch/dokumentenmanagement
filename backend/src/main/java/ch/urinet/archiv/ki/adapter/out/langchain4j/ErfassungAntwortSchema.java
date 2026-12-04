package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.KiKlassifikation;
import ch.urinet.archiv.ki.domain.SteuerKategorie;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Baut das strikte Antwortschema aus den KI-fähigen Feldern des aktuellen Mandanten. */
final class ErfassungAntwortSchema {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ErfassungAntwortSchema() {
    }

    /**
     * Löst lokale Verweise ({@code #/$defs/x}) einer Felddefinition auf, denn das Antwortschema trägt die {@code $defs}
     * des Zusatz-Schemas nicht. Verweise, die danach bleiben (verschachtelt, entfernt), sind ein Konfigurationsfehler.
     */
    private static JsonNode verweisAufloesen(JsonNode zusatz, JsonNode typ) {
        JsonNode aktuell = typ;
        for (int tiefe = 0; aktuell.has("$ref") && tiefe < 8; tiefe++) {
            String ref = aktuell.get("$ref").asText();
            JsonNode ziel = ref.startsWith("#/") ? zusatz.at(ref.substring(1)) : null;
            if (ziel == null || ziel.isMissingNode() || !ziel.isObject()) {
                throw new IllegalStateException("KI-Feld mit nicht auflösbarem Verweis im Zusatz-Schema");
            }
            aktuell = ziel;
        }
        if (aktuell.toString().contains("\"$ref\"")) {
            throw new IllegalStateException("KI-Feld mit verschachteltem Verweis im Zusatz-Schema");
        }
        return aktuell;
    }

    static String json(List<ArtEintrag> arten, List<KiKlassifikation> klassifikationen) {
        return json(arten, klassifikationen, List.of());
    }

    static String json(List<ArtEintrag> arten, List<KiKlassifikation> klassifikationen,
                       List<SteuerKategorie> steuerKategorien) {
        ObjectNode schema = (ObjectNode) lesen(AntwortSchema.json());
        ObjectNode eigenschaften = (ObjectNode) schema.path("properties");
        ArrayNode codes = JSON.createArrayNode();
        arten.forEach(art -> codes.add(art.code()));
        eigenschaften.with("art").set("enum", codes);
        List<String> aktiveSteuerCodes = steuerKategorien.stream()
                .filter(SteuerKategorie::aktiv)
                .filter(kategorie -> !kategorie.gesperrt())
                .map(SteuerKategorie::code)
                .toList();
        if (aktiveSteuerCodes.isEmpty()) {
            eigenschaften.remove("steuerVorschlaege");
            requiredEntfernen(schema.path("required"), Set.of("steuerVorschlaege"));
        } else {
            eigenschaften.set("steuerVorschlaege", steuerSchema(aktiveSteuerCodes));
            anhaengenPflichtfelder(schema, Set.of("steuerVorschlaege"));
        }
        if (arten.stream().noneMatch(art -> art.gruppen().contains("finanz"))) {
            finanzfelderEntfernen(schema);
        }

        Map<String, List<JsonNode>> zusatzSchemas = new LinkedHashMap<>();
        for (ArtEintrag art : arten) {
            JsonNode zusatz = lesen(art.zusatzSchema());
            JsonNode felder = zusatz.path("properties");
            for (String feld : art.kiFelder()) {
                if (!feld.equals("zugriff") && !feld.equals("veroeffentlicht")) {
                    JsonNode typ = felder.get(feld);
                    if (typ == null) {
                        throw new IllegalStateException("KI-Feld fehlt im Zusatz-Schema");
                    }
                    typ = verweisAufloesen(zusatz, typ);
                    zusatzSchemas.computeIfAbsent("zusatz." + feld, ignoriert -> new ArrayList<>())
                            .add(nullable(typ));
                }
            }
        }
        zusatzSchemas.forEach((feld, varianten) -> eigenschaften.set(feld, vereinigen(varianten)));
        anhaengenPflichtfelder(schema, zusatzSchemas.keySet());
        sicherheitAnhaengen(schema, zusatzSchemas.keySet());

        Map<String, JsonNode> klassifikationsSchemas = new LinkedHashMap<>();
        for (KiKlassifikation klassifikation : klassifikationen) {
            List<String> werte = klassifikation.werte().stream().filter(KiKlassifikation.Wert::aktiv)
                    .map(KiKlassifikation.Wert::code).toList();
            if (werte.isEmpty()) {
                continue;
            }
            String feld = "klassifikationen." + klassifikation.code();
            klassifikationsSchemas.put(feld, klassifikationSchema(klassifikation, werte));
        }
        klassifikationsSchemas.forEach(eigenschaften::set);
        anhaengenPflichtfelder(schema, klassifikationsSchemas.keySet());
        sicherheitAnhaengen(schema, klassifikationsSchemas.keySet());

        try {
            return JSON.writeValueAsString(schema);
        } catch (Exception e) {
            throw new IllegalStateException("Antwortschema nicht serialisierbar", e);
        }
    }

    private static JsonNode steuerSchema(List<String> codes) {
        ObjectNode item = JSON.createObjectNode();
        item.put("type", "object");
        item.put("additionalProperties", false);
        ObjectNode felder = item.putObject("properties");
        felder.set("steuerjahr", JSON.createObjectNode().put("type", "string").put("pattern", "^[0-9]{4}$"));
        ObjectNode kategorie = JSON.createObjectNode().put("type", "string");
        ArrayNode enumWerte = JSON.createArrayNode();
        codes.forEach(enumWerte::add);
        kategorie.set("enum", enumWerte);
        felder.set("kategorieCode", kategorie);
        felder.set("betrag", JSON.createObjectNode().put("type", "number"));
        for (String feld : List.of("sicherheitSteuerjahr", "sicherheitKategorie", "sicherheitBetrag")) {
            felder.set(feld, JSON.createObjectNode().put("type", "number").put("minimum", 0).put("maximum", 1));
        }
        ArrayNode required = item.putArray("required");
        felder.fieldNames().forEachRemaining(required::add);
        ObjectNode liste = JSON.createObjectNode().put("type", "array");
        liste.set("items", item);
        return liste;
    }

    private static JsonNode nullable(JsonNode schema) {
        ObjectNode kopie = schema.deepCopy();
        JsonNode typ = kopie.get("type");
        if (typ != null && typ.isTextual()) {
            ArrayNode typen = JSON.createArrayNode().add(typ.textValue()).add("null");
            kopie.set("type", typen);
            if (kopie.path("enum").isArray()) {
                ((ArrayNode) kopie.path("enum")).addNull();
            }
            return kopie;
        }
        if (typ != null && typ.isArray()) {
            ArrayNode typen = (ArrayNode) typ;
            if (!typen.toString().contains("\"null\"")) {
                typen.add("null");
            }
            if (kopie.path("enum").isArray()) {
                ((ArrayNode) kopie.path("enum")).addNull();
            }
            return kopie;
        }
        ObjectNode alternative = JSON.createObjectNode();
        ArrayNode alternativen = alternative.putArray("anyOf");
        alternativen.add(kopie);
        alternativen.add(JSON.createObjectNode().put("type", "null"));
        return alternative;
    }

    private static JsonNode vereinigen(List<JsonNode> varianten) {
        Set<String> eindeutige = new LinkedHashSet<>();
        ArrayNode alternativen = JSON.createArrayNode();
        varianten.forEach(variante -> {
            String json = variante.toString();
            if (eindeutige.add(json)) {
                alternativen.add(variante);
            }
        });
        return alternativen.size() == 1 ? alternativen.get(0) : JSON.createObjectNode().set("anyOf", alternativen);
    }

    private static JsonNode klassifikationSchema(KiKlassifikation klassifikation, List<String> werte) {
        ArrayNode enumWerte = JSON.createArrayNode();
        werte.forEach(enumWerte::add);
        if (!klassifikation.mehrfach()) {
            ObjectNode einzel = JSON.createObjectNode();
            einzel.putArray("type").add("string").add("null");
            einzel.set("enum", enumWerte.addNull());
            return einzel;
        }
        ObjectNode item = JSON.createObjectNode().put("type", "string");
        item.set("enum", enumWerte);
        ObjectNode array = JSON.createObjectNode();
        array.putArray("type").add("array").add("null");
        array.set("items", item);
        return array;
    }

    private static void anhaengenPflichtfelder(ObjectNode schema, Set<String> felder) {
        ArrayNode required = (ArrayNode) schema.path("required");
        felder.forEach(required::add);
    }

    private static void sicherheitAnhaengen(ObjectNode schema, Set<String> felder) {
        ObjectNode sicherheit = (ObjectNode) schema.path("properties").path("sicherheit");
        ObjectNode eigenschaften = (ObjectNode) sicherheit.path("properties");
        ArrayNode required = (ArrayNode) sicherheit.path("required");
        for (String feld : felder) {
            eigenschaften.set(feld, JSON.createObjectNode().putArray("type").add("number").add("null"));
            required.add(feld);
        }
    }

    private static void finanzfelderEntfernen(ObjectNode schema) {
        Set<String> felder = Set.of("partnerIban", "belegnummer", "richtung", "betrag", "waehrung",
                "faelligkeit", "qrReferenz");
        ObjectNode properties = (ObjectNode) schema.path("properties");
        felder.forEach(properties::remove);
        requiredEntfernen(schema.path("required"), felder);
        ObjectNode sicherheit = (ObjectNode) properties.path("sicherheit");
        ObjectNode sicherheitEigenschaften = (ObjectNode) sicherheit.path("properties");
        Set<String> sicherheitsfelder = Set.of("belegnummer", "richtung", "betrag", "waehrung", "faelligkeit");
        sicherheitsfelder.forEach(sicherheitEigenschaften::remove);
        requiredEntfernen(sicherheit.path("required"), sicherheitsfelder);
    }

    private static void requiredEntfernen(JsonNode requiredNode, Set<String> zuEntfernen) {
        ArrayNode required = (ArrayNode) requiredNode;
        List<String> behalten = new ArrayList<>();
        required.forEach(feld -> {
            if (feld.isTextual() && !zuEntfernen.contains(feld.asText())) {
                behalten.add(feld.asText());
            }
        });
        required.removeAll();
        behalten.forEach(required::add);
    }

    private static JsonNode lesen(String schema) {
        try {
            return JSON.readTree(schema);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Konfigurationsschema nicht lesbar", e);
        }
    }
}
