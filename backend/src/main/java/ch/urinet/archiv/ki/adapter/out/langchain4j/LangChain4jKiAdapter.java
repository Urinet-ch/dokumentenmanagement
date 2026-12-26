package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.KiKlassifikation;
import ch.urinet.archiv.wissen.application.WissenAusgeschaltet;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ImageContent;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.TextContent;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.request.json.JsonEnumSchema;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonSchema;
import dev.langchain4j.model.chat.request.json.JsonRawSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.output.JsonSchemas;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Adapter des {@link KiPort} mit Quarkus LangChain4j gegen Infomaniak AI Services (design.md «KI»; Req 7.1, 7.3, 7.13):
 * genau ein Request je Methodenaufruf, ohne Transportwiederholung ({@link KiModell}). Die explizite
 * {@link #metadatenWiederholen(KiPort.Anfrage)} verwendet nach Ausgabegrenze einmalig die doppelte Tokenzahl. Eine
 * Antwort ausserhalb des Schemas (nicht lesbar, leer oder gegen das strikte Schema ungültig, {@link AntwortSchema}) ist ein
 * {@link KiPort.Schemafehler}, jeder andere Fehler ein {@link KiPort.Ausfall}; die Gründe nennen nur Klassennamen (Req
 * 16.7). Ohne Token ({@link KiModell#bereit()}) kein Request, sondern {@link KiPort.OhneZugang}. Nur über
 * {@code KiAuswahl} wählbar.
 */
@ApplicationScoped
@Typed(LangChain4jKiAdapter.class)
public class LangChain4jKiAdapter implements KiPort {

    private static final Logger LOG = Logger.getLogger(LangChain4jKiAdapter.class);
    private static final int MAX_ERFASSUNG_TOKENS = 2048;
    private static final int MAX_WIEDERHOLUNG_TOKENS = 4096;

    private final TokenZaehler zaehler;
    private final KiModell modell;
    private final Wissensfreischaltung freischaltung;
    private final int maxAusgabeTokens;

    @Inject
    public LangChain4jKiAdapter(TokenZaehler zaehler, KiModell modell, Wissensfreischaltung freischaltung,
                               @ConfigProperty(name = "archiv.ki.erfassung.max-tokens") int maxAusgabeTokens) {
        this.zaehler = zaehler;
        this.modell = modell;
        this.freischaltung = freischaltung;
        if (maxAusgabeTokens < 1 || maxAusgabeTokens > MAX_ERFASSUNG_TOKENS) {
            throw new IllegalArgumentException("archiv.ki.erfassung.max-tokens muss zwischen 1 und 2048 liegen");
        }
        this.maxAusgabeTokens = maxAusgabeTokens;
    }

    @Override
    public Antwort metadaten(Anfrage anfrage) {
        return metadaten(anfrage, maxAusgabeTokens);
    }

    @Override
    public Antwort metadatenWiederholen(Anfrage anfrage) {
        return metadaten(anfrage, Math.min(maxAusgabeTokens * 2, MAX_WIEDERHOLUNG_TOKENS));
    }

    private Antwort metadaten(Anfrage anfrage, int maxTokens) {
        if (!modell.bereit()) {
            return new OhneZugang(new Verbrauch(modell.modell(), 0, 0));
        }
        zaehler.zuruecksetzen();
        long start = System.nanoTime();
        String schema = null;
        int benutzerZeichen = 0;
        try {
            String benutzer = benutzertext(anfrage);
            benutzerZeichen = benutzer.length();
            schema = antwortschema(anfrage);
            ChatResponse ergebnis = modell.get().chat(aufbau(anfrage, schema, benutzer, maxTokens));
            String roh = ergebnis == null || ergebnis.aiMessage() == null ? null : ergebnis.aiMessage().text();
            TokenUsage tokenUsage = ergebnis == null ? null : ergebnis.tokenUsage();
            Verbrauch verbrauch = tokenUsage == null || tokenUsage.inputTokenCount() == null
                    || tokenUsage.outputTokenCount() == null
                    ? verbrauch(null) : verbrauch(tokenUsage, modell.modell());
            if (ergebnis != null && ergebnis.finishReason() == FinishReason.LENGTH) {
                diagnose(anfrage, schema, benutzerZeichen, "Ausgabegrenze", start);
                return new AusgabeAbgeschnitten(verbrauch);
            }
            if (roh == null) {
                diagnose(anfrage, schema, benutzerZeichen, "leere Antwort", start);
                return new Schemafehler("leere Antwort", verbrauch);
            }
            roh = steuerwerteBereinigen(roh, schema);
            if (!AntwortSchema.gueltig(roh, schema)) {
                diagnose(anfrage, schema, benutzerZeichen, "Schemafehler", start);
                return new Schemafehler("Antwort ausserhalb des Schemas", verbrauch);
            }
            return new Gueltig(roh(roh), verbrauch);
        } catch (RuntimeException e) {
            Verbrauch verbrauch = verbrauch(null);
            String grund = KiFehler.grund(e);
            diagnose(anfrage, schema, benutzerZeichen, grund, start);
            return KiFehler.istSchemafehler(e) ? new Schemafehler(grund, verbrauch)
                    : new Ausfall(grund, verbrauch);
        } finally {
            zaehler.zuruecksetzen();
        }
    }

    static String steuerwerteBereinigen(String roh, String schema) {
        ObjectMapper mapper = new ObjectMapper();
        try {
            JsonNode antwort = mapper.readTree(roh);
            if (antwort == null) {
                return roh;
            }
            JsonNode positionen = antwort.path("steuerVorschlaege");
            JsonNode felder = mapper.readTree(schema).path("properties").path("steuerVorschlaege")
                    .path("items").path("properties");
            if (!positionen.isArray() || !felder.isObject()) {
                return roh;
            }
            for (JsonNode position : positionen) {
                if (position instanceof com.fasterxml.jackson.databind.node.ObjectNode objekt) {
                    felder.properties().forEach(eintrag -> {
                        JsonNode wert = objekt.get(eintrag.getKey());
                        if (wert == null || !AntwortSchema.gueltig(wert.toString(), eintrag.getValue().toString())) {
                            objekt.putNull(eintrag.getKey());
                        }
                    });
                }
            }
            return mapper.writeValueAsString(antwort);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            return roh;
        }
    }

    @Override
    public WissensAntwort wissensIngest(WissensAnfrage anfrage) {
        if (!modell.bereit()) {
            return new WissensOhneZugang(new Verbrauch(anfrage.modell(), 0, 0));
        }
        zaehler.zuruecksetzen();
        try {
            Class<?> antworttyp = WissenIngestSchemas.antworttyp(anfrage.schritt());
            JsonSchema schema = JsonSchema.builder()
                    .name("wissen_ingest_" + anfrage.schritt().name().toLowerCase(Locale.ROOT))
                    .rootElement(JsonSchemas.jsonSchemaFrom(antworttyp).orElseThrow().rootElement())
                    .build();
            ChatRequest request = ChatRequest.builder()
                    .messages(SystemMessage.from(anfrage.systemPrompt()), UserMessage.from(anfrage.nachricht()))
                    .parameters(ChatRequestParameters.builder()
                            .modelName(anfrage.modell())
                            .temperature(0.0)
                            .topP(1.0)
                            .presencePenalty(0.0)
                            .frequencyPenalty(0.0)
                            .maxOutputTokens(anfrage.maxAusgabeTokens())
                            .responseFormat(schema)
                            .build())
                    .build();
            // Spec 04, Req 22.9: unmittelbar vor dem Aufruf, für Ingest, Neuerzeugung und Lint an einer Stelle
            freischaltung.modellaufrufPruefen();
            ChatResponse ergebnis = modell.get().chat(request);
            String roh = ergebnis == null || ergebnis.aiMessage() == null ? null : ergebnis.aiMessage().text();
            TokenUsage tokenUsage = ergebnis == null ? null : ergebnis.tokenUsage();
            Verbrauch verbrauch = tokenUsage == null || tokenUsage.inputTokenCount() == null
                    || tokenUsage.outputTokenCount() == null
                    ? new Verbrauch(anfrage.modell(),
                            anfrage.systemPrompt().getBytes(StandardCharsets.UTF_8).length
                                    + anfrage.nachricht().getBytes(StandardCharsets.UTF_8).length + 64L,
                            anfrage.maxAusgabeTokens())
                    : verbrauch(tokenUsage, anfrage.modell());
            if (!AntwortSchema.gueltig(roh, antworttyp)) {
                return new WissensSchemafehler("Antwort ausserhalb des Schemas", verbrauch);
            }
            return new WissensGueltig(WissenIngestSchemas.lesen(roh, anfrage.schritt()), verbrauch);
        } catch (WissenAusgeschaltet e) {
            throw e;
        } catch (RuntimeException e) {
            Verbrauch verbrauch = verbrauch(null, anfrage.modell());
            return KiFehler.istSchemafehler(e) ? new WissensSchemafehler(KiFehler.grund(e), verbrauch)
                    : new WissensAusfall(KiFehler.grund(e), verbrauch);
        } finally {
            zaehler.zuruecksetzen();
        }
    }

    private ChatRequest aufbau(Anfrage anfrage, String schema, String text, int maxTokens) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(SystemMessage.from(anfrage.systemPrompt()));
        if (anfrage.bildJpeg().isPresent()) {
            Image bild = Image.builder().base64Data(Base64.getEncoder().encodeToString(anfrage.bildJpeg().get()))
                    .mimeType("image/jpeg").build();
            messages.add(UserMessage.from(TextContent.from(text), ImageContent.from(bild)));
        } else {
            messages.add(UserMessage.from(text));
        }
        JsonSchema antwortschema = JsonSchema.builder().name("metadaten_vorschlag")
                .rootElement(JsonRawSchema.builder().schema(schema).build()).build();
        return ChatRequest.builder().messages(messages)
                .parameters(ChatRequestParameters.builder()
                        .modelName(modell.modell())
                        .temperature(0.0)
                        .topP(1.0)
                        .presencePenalty(0.0)
                        .frequencyPenalty(0.0)
                        .maxOutputTokens(maxTokens)
                        .responseFormat(antwortschema)
                        .build())
                .build();
    }

    static String benutzertext(Anfrage anfrage) {
        String vorlage = anfrage.bildJpeg().isPresent() ? ErfassungPrompt.BENUTZER_K1 : ErfassungPrompt.BENUTZER;
        int qrPosition = vorlage.indexOf("{qr}");
        return (anfrage.beispiele().isEmpty() ? ""
                : ErfassungPrompt.BEISPIELE.replace("{beispiele}", anfrage.beispiele()))
                + vorlage.substring(0, qrPosition) + ErfassungPrompt.jsonZeichenkette(anfrage.qr())
                + vorlage.substring(qrPosition + "{qr}".length())
                        .replace("{text}", ErfassungPrompt.jsonZeichenkette(anfrage.text()))
                + anfrage.fehler().map(fehler -> ErfassungPrompt.NACHFRAGE.replace("{fehler}", fehler)).orElse("");
    }

    private void diagnose(Anfrage anfrage, String schema, int benutzerZeichen, String grund, long start) {
        long zeichen = (long) anfrage.systemPrompt().length() + benutzerZeichen
                + (schema == null ? 0 : schema.length());
        int bildBytes = anfrage.bildJpeg().map(bytes -> bytes.length).orElse(0);
        LOG.warnf("KI-Aufruf fehlgeschlagen: grund=%s dauer-ms=%d modell=%s eingabe-zeichen=%d bild-bytes=%d "
                        + "bild-seiten=%d", grund, java.util.concurrent.TimeUnit.NANOSECONDS
                        .toMillis(System.nanoTime() - start), modell.modell(), zeichen, bildBytes,
                anfrage.bildSeiten());
    }

    /** Tokens aus dem Listener (auch bei nicht parsebarer Antwort), sonst aus dem Ergebnis. */
    private Verbrauch verbrauch(TokenUsage nutzung) {
        return verbrauch(nutzung, modell.modell());
    }

    private Verbrauch verbrauch(TokenUsage nutzung, String modellname) {
        TokenZaehler.Stand stand = zaehler.stand();
        if (stand.antworten() > 0 || nutzung == null) {
            return new Verbrauch(modellname, stand.ein(), stand.aus());
        }
        return new Verbrauch(modellname, nutzung.inputTokenCount() == null ? 0 : nutzung.inputTokenCount(),
                nutzung.outputTokenCount() == null ? 0 : nutzung.outputTokenCount());
    }

    @Override
    public String antwortschema() {
        return schema();
    }

    @Override
    public String antwortschema(Anfrage anfrage) {
        return ErfassungAntwortSchema.json(anfrage.arten(), anfrage.klassifikationen(), anfrage.steuerKategorien());
    }

    @Override
    public String antwortschemaFuerKennung(Anfrage anfrage) {
        return antwortschema(anfrage);
    }

    @Override
    public List<String> artCodes() {
        return List.of();
    }

    /** Antwortschema aus {@link MetadatenVorschlag}, wie es LangChain4j an das Modell sendet (Prompt-Hash). */
    public static String schema() {
        return AntwortSchema.json();
    }

    /** Art-Codes werden je Anfrage aus der Konfiguration gebildet. */
    public static List<String> codes() {
        return List.of();
    }

    static String schemaFuerKennung(List<ArtEintrag> arten, List<KiKlassifikation> klassifikationen) {
        boolean dynamischeFelder = arten.stream().flatMap(art -> art.kiFelder().stream())
                .anyMatch(feld -> !feld.equals("zugriff") && !feld.equals("veroeffentlicht"));
        boolean finanzfelder = arten.stream().anyMatch(art -> art.gruppen().contains("finanz"));
        if (arten.isEmpty() || !klassifikationen.isEmpty() || dynamischeFelder || !finanzfelder) {
            return AntwortSchema.json(arten, klassifikationen);
        }

        JsonObjectSchema basis = (JsonObjectSchema) JsonSchemas.jsonSchemaFrom(MetadatenVorschlag.class)
                .orElseThrow().rootElement();
        JsonEnumSchema art = JsonEnumSchema.builder()
                .description("Code der Dokumentart aus der Liste")
                .enumValues(arten.stream().map(ArtEintrag::code).toList())
                .build();
        JsonObjectSchema wurzel = basis.toBuilder().addProperty("art", art).build();
        return JsonSchema.builder().name(MetadatenVorschlag.class.getSimpleName()).rootElement(wurzel)
                .build().toString();
    }

    static Rohvorschlag roh(String inhalt) {
        JsonNode v;
        try {
            v = new ObjectMapper().readTree(inhalt);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalArgumentException("KI-Antwort ist kein gültiges JSON", e);
        }
        Map<Feld, BigDecimal> sicherheit = new EnumMap<>(Feld.class);
        JsonNode s = v.path("sicherheit");
        Map<String, BigDecimal> dynamischeSicherheit = new LinkedHashMap<>();
        if (s.isObject()) {
            s.properties().forEach(e -> {
                Feld feld = Arrays.stream(Feld.values()).filter(f -> f.schluessel().equals(e.getKey()))
                        .findFirst().orElse(null);
                if (feld != null && e.getValue().isNumber()) {
                    sicherheit.put(feld, e.getValue().decimalValue());
                } else if (e.getValue().isNumber()) {
                    dynamischeSicherheit.put(e.getKey(), e.getValue().decimalValue());
                }
            });
        }
        List<String> tags = new ArrayList<>();
        if (v.path("tags").isArray()) {
            v.path("tags").forEach(tag -> {
                if (tag.isTextual()) {
                    tags.add(tag.asText());
                }
            });
        }
        Map<String, Object> dynamischeWerte = new LinkedHashMap<>();
        v.properties().forEach(e -> {
            if ((e.getKey().startsWith("zusatz.") || e.getKey().startsWith("klassifikationen."))
                    && !e.getValue().isNull()) {
                dynamischeWerte.put(e.getKey(), new ObjectMapper().convertValue(e.getValue(), Object.class));
            }
        });
        List<SteuerVorschlag> steuerVorschlaege = new ArrayList<>();
        JsonNode steuer = v.path("steuerVorschlaege");
        if (steuer.isArray()) {
            steuer.forEach(position -> steuerVorschlaege.add(new SteuerVorschlag(text(position, "steuerjahr"),
                    text(position, "kategorieCode"), dezimal(position, "betrag"),
                    dezimal(position, "sicherheitSteuerjahr"), dezimal(position, "sicherheitKategorie"),
                    dezimal(position, "sicherheitBetrag"))));
        }
        return new Rohvorschlag(text(v, "art"), text(v, "titel"), text(v, "datum"), text(v, "partnerName"),
                text(v, "partnerUid"), text(v, "partnerIban"), text(v, "partnerEmail"), text(v, "belegnummer"),
                text(v, "richtung"), dezimal(v, "betrag"), text(v, "waehrung"), text(v, "faelligkeit"),
                text(v, "qrReferenz"), text(v, "vertraulichkeit"), tags, sicherheit, dynamischeWerte,
                dynamischeSicherheit, steuerVorschlaege);
    }

    private static String text(JsonNode node, String feld) {
        JsonNode wert = node.get(feld);
        return wert == null || wert.isNull() ? null : wert.asText();
    }

    private static BigDecimal dezimal(JsonNode node, String feld) {
        JsonNode wert = node.get(feld);
        return wert != null && wert.isNumber() ? wert.decimalValue() : null;
    }
}
