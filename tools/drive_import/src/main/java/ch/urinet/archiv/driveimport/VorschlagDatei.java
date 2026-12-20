package ch.urinet.archiv.driveimport;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Vorprüfung einer Vorschlagsdatei vor dem Upload (Spec 09, Requirement 17.2, 17.10): Grösse, UTF-8, Hülle,
 * {@code format} und SHA-256 des Originals. Die Werte der Felder prüft allein das Archiv. Die Fehlercodes sind lokal
 * und enthalten weder Dateinamen noch Werte.
 */
final class VorschlagDatei {

    static final String ENDUNG = ".vorschlag.json";
    static final int MAX_BYTES = 64 * 1024;
    static final String FORMAT = "urinet-vorschlag-v1";
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Set<String> HUELLE = Set.of("format", "sha256", "modell", "felder");
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);

    /** Ergebnis: {@code inhalt} ist die geprüfte Datei, sonst nennt {@code fehlercode} den Grund. */
    record Pruefung(byte[] inhalt, String fehlercode) {
        boolean gueltig() {
            return fehlercode == null;
        }
    }

    private VorschlagDatei() {
    }

    static boolean istVorschlag(String name) {
        return name.length() > ENDUNG.length() && name.endsWith(ENDUNG);
    }

    static String originalName(String vorschlagName) {
        return vorschlagName.substring(0, vorschlagName.length() - ENDUNG.length());
    }

    static Pruefung pruefen(Path datei, String sha256Original) {
        byte[] bytes;
        try (InputStream ein = Files.newInputStream(datei, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            bytes = ein.readNBytes(MAX_BYTES + 1);
        } catch (IOException e) {
            return fehler("VORSCHLAG_NICHT_LESBAR");
        }
        if (bytes.length > MAX_BYTES) {
            return fehler("VORSCHLAG_ZU_GROSS");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return fehler("VORSCHLAG_KEIN_JSON");
        }
        JsonNode wurzel;
        try {
            wurzel = JSON.readTree(text);
        } catch (IOException e) {
            return fehler("VORSCHLAG_KEIN_JSON");
        }
        if (wurzel == null || !wurzel.isObject()) {
            return fehler("VORSCHLAG_KEIN_JSON");
        }
        if (!FORMAT.equals(textOderNull(wurzel.get("format")))) {
            return fehler("VORSCHLAG_FORMAT");
        }
        String modell = textOderNull(wurzel.get("modell"));
        boolean unbekannt = false;
        for (var namen = wurzel.fieldNames(); namen.hasNext(); ) {
            unbekannt |= !HUELLE.contains(namen.next());
        }
        if (unbekannt || modell == null || modell.isEmpty() || modell.codePointCount(0, modell.length()) > 100
                || !wurzel.path("felder").isObject()) {
            return fehler("VORSCHLAG_HUELLE");
        }
        String sha = textOderNull(wurzel.get("sha256"));
        if (sha == null || !SHA256.matcher(sha).matches()) {
            return fehler("VORSCHLAG_SHA256_UNGUELTIG");
        }
        if (!sha.equals(sha256Original)) {
            return fehler("VORSCHLAG_SHA256_ABWEICHUNG");
        }
        return new Pruefung(bytes, null);
    }

    private static String textOderNull(JsonNode knoten) {
        return knoten != null && knoten.isTextual() ? knoten.asText() : null;
    }

    private static Pruefung fehler(String code) {
        return new Pruefung(null, code);
    }
}
