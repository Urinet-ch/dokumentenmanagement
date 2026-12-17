package ch.urinet.archiv.ki.adapter.out.vorschlag;

import ch.urinet.archiv.dokument.application.Bestaetigung;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** JSON-Ein- und Ausgabe des mandantenunabhängigen Formats v1. */
public final class VorschlagsdateiJson {
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .enable(com.fasterxml.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private static final ObjectMapper MODELL_JSON = new ObjectMapper();
    private static final Set<String> TEXT = Set.of("art", "titel", "datum", "partnerName", "partnerUid",
            "partnerIban", "partnerEmail", "belegnummer", "richtung", "waehrung", "faelligkeit", "qrReferenz",
            "vertraulichkeit");
    private static final Set<String> OHNE_SICHERHEIT = Set.of("partnerUid", "partnerIban", "partnerEmail",
            "qrReferenz", "tags");

    private static final int MAX_FELDER = 100;
    private static final int MAX_TEXT_FEST = 255;
    private static final int MAX_TEXT_DYNAMISCH = 1000;

    private VorschlagsdateiJson() {
    }

    public static Vorschlagsdatei lesen(byte[] bytes) {
        if (bytes == null || bytes.length > Vorschlagsdatei.MAX_BYTES) {
            throw ungueltig("Dateigrösse");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw ungueltig("Zeichencodierung");
        }
        JsonNode wurzel;
        try (JsonParser parser = JSON.createParser(text)) {
            wurzel = JSON.readTree(parser);
        } catch (IOException e) {
            throw ungueltig("JSON");
        }
        if (wurzel == null || !wurzel.isObject() || wurzel.size() != 4
                || !namenErlaubt(wurzel, Set.of("format", "sha256", "modell", "felder"))
                || !textIst(wurzel.path("format"), Vorschlagsdatei.FORMAT)
                || !wurzel.path("sha256").isTextual()
                || !wurzel.path("sha256").textValue().matches("[0-9a-f]{64}")
                || !wurzel.path("modell").isTextual() || wurzel.path("modell").textValue().isEmpty()
                || wurzel.path("modell").textValue().codePointCount(0, wurzel.path("modell").textValue().length()) > 100
                || !wurzel.path("felder").isObject()) {
            throw ungueltig("Hülle");
        }
        if (wurzel.path("felder").size() > MAX_FELDER || !inhaltIstZulaessig(wurzel)) {
            throw ungueltig("Inhalt");
        }
        Map<String, Vorschlagsdatei.Wert> felder = new LinkedHashMap<>();
        wurzel.path("felder").properties().forEach(eintrag -> {
            String name = eintrag.getKey();
            JsonNode feld = eintrag.getValue();
            boolean dynamisch = name.matches("zusatz\\.[a-z][a-z0-9_]{0,62}")
                    || name.matches("klassifikationen\\.[a-z][a-z0-9_]{0,39}");
            if (!(TEXT.contains(name) || name.equals("betrag") || name.equals("tags") || dynamisch)
                    || !feld.isObject() || !namenErlaubt(feld, Set.of("wert", "sicherheit"))
                    || OHNE_SICHERHEIT.contains(name) && feld.has("sicherheit")) {
                throw ungueltig("Feld");
            }
            JsonNode wert = feld.get("wert");
            JsonNode sicherheit = feld.get("sicherheit");
            if (sicherheit != null && !sicherheit.isNull()
                    && (!sicherheit.isNumber() || sicherheit.decimalValue().compareTo(BigDecimal.ZERO) < 0
                    || sicherheit.decimalValue().compareTo(BigDecimal.ONE) > 0)) {
                throw ungueltig("Sicherheit");
            }
            if (wert != null && !wert.isNull()) {
                if (TEXT.contains(name) && !wert.isTextual() || name.equals("betrag") && !wert.isNumber()
                        || name.equals("tags") && !gueltigeTags(wert)) {
                    throw ungueltig("Feldtyp");
                }
                if (name.equals("titel") && wert.textValue().length() > Bestaetigung.TITEL_MAX
                        || name.equals("partnerName") && wert.textValue().length() > Bestaetigung.PARTNER_MAX
                        || TEXT.contains(name) && !name.equals("titel") && !name.equals("partnerName")
                        && wert.textValue().codePointCount(0, wert.textValue().length()) > MAX_TEXT_FEST) {
                    throw ungueltig("Feldlänge");
                }
            }
            Object objekt = wert == null || wert.isNull() ? null
                    : name.equals("betrag") ? wert.decimalValue() : modellwert(wert);
            felder.put(name, new Vorschlagsdatei.Wert(objekt,
                    sicherheit == null || sicherheit.isNull() ? null : sicherheit.decimalValue()));
        });
        return new Vorschlagsdatei(wurzel.path("sha256").textValue(), wurzel.path("modell").textValue(), felder);
    }

    public static byte[] schreiben(Vorschlagsdatei datei) {
        ObjectNode wurzel = JSON.createObjectNode();
        wurzel.put("format", Vorschlagsdatei.FORMAT);
        wurzel.put("sha256", datei.sha256());
        wurzel.put("modell", datei.modell());
        ObjectNode felder = wurzel.putObject("felder");
        datei.felder().forEach((name, wert) -> {
            ObjectNode feld = felder.putObject(name);
            feld.set("wert", JSON.valueToTree(wert.wert()));
            if (wert.sicherheit() != null) {
                feld.put("sicherheit", wert.sicherheit());
            }
        });
        try {
            byte[] bytes = JSON.writeValueAsBytes(wurzel);
            lesen(bytes);
            return bytes;
        } catch (JsonProcessingException e) {
            throw ungueltig("JSON");
        }
    }

    private static boolean inhaltIstZulaessig(JsonNode knoten) {
        if (knoten.isTextual()) {
            String text = knoten.textValue();
            return text.codePointCount(0, text.length()) <= MAX_TEXT_DYNAMISCH && textIstSauber(text);
        }
        if (knoten.isFloatingPointNumber()) {
            BigDecimal dezimal = knoten.decimalValue();
            double wert = dezimal.doubleValue();
            return !Double.isInfinite(wert) && (wert != 0.0 || dezimal.signum() == 0);
        }
        if (knoten.isObject()) {
            return knoten.properties().stream()
                    .allMatch(e -> textIstSauber(e.getKey()) && inhaltIstZulaessig(e.getValue()));
        }
        if (knoten.isArray()) {
            for (JsonNode element : knoten) {
                if (!inhaltIstZulaessig(element)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean textIstSauber(String text) {
        return text.codePoints().noneMatch(cp -> Character.isISOControl(cp)
                || cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE);
    }

    private static boolean namenErlaubt(JsonNode objekt, Set<String> erlaubt) {
        return objekt.properties().stream().allMatch(e -> erlaubt.contains(e.getKey()));
    }

    private static Object modellwert(JsonNode wert) {
        try {
            return MODELL_JSON.readValue(wert.toString(), Object.class);
        } catch (JsonProcessingException e) {
            throw ungueltig("Feldwert");
        }
    }

    private static boolean textIst(JsonNode node, String wert) {
        return node.isTextual() && wert.equals(node.textValue());
    }

    private static boolean gueltigeTags(JsonNode tags) {
        if (!tags.isArray() || tags.size() > Bestaetigung.TAGS_MAX) {
            return false;
        }
        for (JsonNode tag : tags) {
            if (!tag.isTextual() || tag.textValue().length() > Bestaetigung.TAG_MAX) {
                return false;
            }
        }
        return true;
    }

    private static IllegalArgumentException ungueltig(String grund) {
        return new IllegalArgumentException("Vorschlagsdatei ungültig: " + grund);
    }
}
