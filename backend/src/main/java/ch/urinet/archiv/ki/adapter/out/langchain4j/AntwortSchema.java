package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.dokument.application.Bestaetigung;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.KiKlassifikation;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import dev.langchain4j.model.chat.request.json.JsonArraySchema;
import dev.langchain4j.model.chat.request.json.JsonBooleanSchema;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonIntegerSchema;
import dev.langchain4j.model.chat.request.json.JsonNumberSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonReferenceSchema;
import dev.langchain4j.model.chat.request.json.JsonSchemaElement;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import dev.langchain4j.service.output.JsonSchemas;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prüft die Rohantwort des Modells gegen das strikte Antwortschema, wie es im {@code response_format} hinausgeht (Req
 * 7.3): alle Felder {@code required}, {@code additionalProperties: false}, Typen und Enums. LangChain4j selbst füllt
 * fehlende Felder mit {@code null}; eine solche Antwort ist ausser bei Steuerwerten ein Schemafehler und löst die
 * eine Nachfrage aus. Ungültige einzelne Steuerwerte werden vor der Prüfung als fehlend behandelt.
 */
public final class AntwortSchema {

    /** Begrenzt (zuletzt benutzte zuerst verdrängt): jede Konfigurationsänderung ergibt ein neues Schema. */
    private static final int MAX_SCHEMAS = 64;
    private static final Map<String, Schema> SCHEMAS = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Schema> aeltester) {
                    return size() > MAX_SCHEMAS;
                }
            });

    private AntwortSchema() {
    }

    /** Strikte Fassung des Antwortschemas als JSON (gleich dem {@code json_schema.schema} der Anfrage). */
    public static String json() {
        return json(MetadatenVorschlag.class);
    }

    public static String json(List<ArtEintrag> arten, List<KiKlassifikation> klassifikationen) {
        return ErfassungAntwortSchema.json(arten, klassifikationen);
    }

    static String json(Class<?> antworttyp) {
        try {
            return new ObjectMapper().writeValueAsString(striktesSchema(
                    JsonSchemas.jsonSchemaFrom(antworttyp).orElseThrow().rootElement(), true, null,
                    antworttyp == MetadatenVorschlag.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Antwortschema nicht serialisierbar", e);
        }
    }

    private static Map<String, Object> striktesSchema(JsonSchemaElement element, boolean pflicht, String feld,
                                                       boolean metadaten) {
        Map<String, Object> schema = new LinkedHashMap<>();
        if (element instanceof JsonReferenceSchema referenz) {
            if (referenz.reference() != null) {
                schema.put("$ref", "#/$defs/" + referenz.reference());
            }
            return schema;
        }
        String typ = switch (element) {
            case JsonObjectSchema ignoriert -> "object";
            case JsonArraySchema ignoriert -> "array";
            case JsonEnumSchema ignoriert -> "string";
            case JsonStringSchema ignoriert -> "string";
            case JsonIntegerSchema ignoriert -> "integer";
            case JsonNumberSchema ignoriert -> "number";
            case JsonBooleanSchema ignoriert -> "boolean";
            default -> throw new IllegalArgumentException("Unbekannter JSON-Schematyp: " + element.getClass().getName());
        };
        schema.put("type", pflicht ? typ : List.of(typ, "null"));
        if (element.description() != null) {
            schema.put("description", element.description());
        }
        if (metadaten && element instanceof JsonStringSchema) {
            if ("titel".equals(feld)) {
                schema.put("maxLength", Bestaetigung.TITEL_MAX);
            } else if ("partnerName".equals(feld)) {
                schema.put("maxLength", Bestaetigung.PARTNER_MAX);
            } else if ("tags".equals(feld)) {
                schema.put("maxLength", Bestaetigung.TAG_MAX);
            }
        }
        if (element instanceof JsonObjectSchema objekt) {
            Map<String, Object> eigenschaften = new LinkedHashMap<>();
            objekt.properties().forEach((name, wert) ->
                    eigenschaften.put(name, striktesSchema(wert, objekt.required().contains(name), name, metadaten)));
            schema.put("properties", eigenschaften);
            schema.put("required", List.copyOf(objekt.properties().keySet()));
            schema.put("additionalProperties", false);
            if (!objekt.definitions().isEmpty()) {
                Map<String, Object> definitionen = new LinkedHashMap<>();
                objekt.definitions().forEach((name, wert) ->
                        definitionen.put(name, striktesSchema(wert, true, name, metadaten)));
                schema.put("$defs", definitionen);
            }
        } else if (element instanceof JsonArraySchema array) {
            schema.put("items", array.items() == null ? Map.of() : striktesSchema(array.items(), true, feld, metadaten));
            if (metadaten && "tags".equals(feld)) {
                schema.put("maxItems", Bestaetigung.TAGS_MAX);
            }
        } else if (element instanceof JsonEnumSchema auswahl) {
            schema.put("enum", auswahl.enumValues());
        }
        return schema;
    }

    /** {@code true}, wenn der Text gültiges JSON nach dem strikten Schema ist; leerer Text oder {@code null} nie. */
    static boolean gueltig(String roh) {
        return gueltig(roh, json());
    }

    /** Prüft die Rohantwort gegen das Antwortschema des jeweiligen KI-Aufrufs. */
    static boolean gueltig(String roh, Class<?> antworttyp) {
        return gueltig(roh, json(antworttyp));
    }

    /** Prüft die Rohantwort gegen das mandantenspezifische Antwortschema des KI-Aufrufs. */
    static boolean gueltig(String roh, String jsonSchema) {
        if (roh == null || roh.isBlank()) {
            return false;
        }
        try {
            return schemaFuer(jsonSchema).validate(roh, InputFormat.JSON).isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    static Schema schemaFuer(String jsonSchema) {
        synchronized (SCHEMAS) {
            return SCHEMAS.computeIfAbsent(jsonSchema, AntwortSchema::schema);
        }
    }

    private static Schema schema(String jsonSchema) {
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
                .getSchema(jsonSchema, InputFormat.JSON);
    }
}
