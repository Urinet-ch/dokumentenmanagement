package ch.urinet.archiv.dokumentart.adapter.in.rest;

import ch.urinet.archiv.dokumentart.application.DokumentartAngaben;
import ch.urinet.archiv.dokumentart.application.DokumentartAngaben.Feld;
import ch.urinet.archiv.dokumentart.application.DokumentartVerwaltung;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.gemeinsam.adapter.StrengesJson;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationVerwaltung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dokumentarten des eigenen Mandanten (Req 9.1, 9.4, 9.5): lesen alle Archiv-Rollen, pflegen nur {@code inhaber}
 * (A11, Req 2.17). Der Mandant kommt nur aus der Anmeldung; jede Anfrage arbeitet im Schema dieses Mandanten.
 * Unbekannte Felder, doppelte Schlüssel und Zeichen nach dem JSON-Wert im Body lehnt die Resource ab (400), statt sie
 * still zu übergehen.
 */
@Path("/dokumentarten")
@Tag(name = "Dokumentarten")
@Produces(MediaType.APPLICATION_JSON)
public class DokumentartResource {

    private static final Pattern VERSION = Pattern.compile("^\"([0-9]+)\"$");
    private static final int GRUND_MAX = 1000;

    private static final Map<String, Feld> FELDER = Map.ofEntries(
            Map.entry("code", Feld.CODE), Map.entry("name", Feld.NAME), Map.entry("beschreibung", Feld.BESCHREIBUNG),
            Map.entry("gruppen", Feld.GRUPPEN), Map.entry("pflichtfelder", Feld.PFLICHTFELDER),
            Map.entry("zusatzSchema", Feld.ZUSATZ_SCHEMA), Map.entry("vertraulichkeit", Feld.VERTRAULICHKEIT),
            Map.entry("aufbewahrungJahre", Feld.AUFBEWAHRUNG_JAHRE),
            Map.entry("aufbewahrungAb", Feld.AUFBEWAHRUNG_AB),
            Map.entry("aufbewahrungFeld", Feld.AUFBEWAHRUNG_FELD),
            Map.entry("gesetzlichePflicht", Feld.GESETZLICHE_PFLICHT), Map.entry("aktiv", Feld.AKTIV),
            Map.entry("selbstAusgestellt", Feld.SELBST_AUSGESTELLT),
            Map.entry("belegnummerMuster", Feld.BELEGNUMMER_MUSTER),
            Map.entry("fremdbelegArt", Feld.FREMDBELEG_ART),
            Map.entry("ohneZahlungsdatenArt", Feld.OHNE_ZAHLUNGSDATEN_ART),
            Map.entry("kiVorschlag", Feld.KI_VORSCHLAG), Map.entry("kiFelder", Feld.KI_FELDER),
            Map.entry("kiHinweise", Feld.KI_HINWEISE), Map.entry("reihenfolge", Feld.REIHENFOLGE),
            Map.entry("qrReferenzMuster", Feld.QR_REFERENZ_MUSTER));

    private final DokumentartVerwaltung verwaltung;
    private final MandantAufloesung aufloesung;
    private final KonfigurationVerwaltung konfiguration;
    private final SecurityIdentity identitaet;
    private final ObjectMapper json;

    public DokumentartResource(DokumentartVerwaltung verwaltung, MandantAufloesung aufloesung,
                               KonfigurationVerwaltung konfiguration, SecurityIdentity identitaet, ObjectMapper json) {
        this.verwaltung = verwaltung;
        this.aufloesung = aufloesung;
        this.konfiguration = konfiguration;
        this.identitaet = identitaet;
        this.json = json;
    }

    @Schema(name = "Dokumentart")
    public record DokumentartDto(
            @Schema(required = true, pattern = "^[A-Z][A-Z0-9_]{1,39}$") String code,
            @Schema(required = true, maxLength = Dokumentart.NAME_MAX) String name,
            @Schema(nullable = true, maxLength = Dokumentart.BESCHREIBUNG_MAX,
                    description = "Abgrenzung zu ähnlichen Arten; geht in den KI-Prompt (Req 9.2)") String beschreibung,
            @Schema(required = true, description = "Teilmenge von finanz, vertrag, frei") List<String> gruppen,
            @Schema(required = true, description = "Felder des Dokuments oder zusatz.<feld>") List<String> pflichtfelder,
            @Schema(required = true, type = SchemaType.OBJECT,
                    description = "JSON Schema Draft 2020-12 der Zusatzfelder") JsonNode zusatzSchema,
            @Schema(required = true, enumeration = {"NORMAL", "INTERN", "PERSONAL"}) String vertraulichkeit,
            @Schema(nullable = true, minimum = "1", maximum = "100", description = "null = unbefristet")
            Integer aufbewahrungJahre,
            @Schema(nullable = true, enumeration = {"GESCHAEFTSJAHR", "GUELTIG_BIS", "BELEGDATUM", "FELD"})
            String aufbewahrungAb,
            @Schema(nullable = true, description = "Pflichtiges Zusatzfeld vom Typ string mit format date; nur bei FELD")
            String aufbewahrungFeld,
            @Schema(required = true) boolean gesetzlichePflicht,
            @Schema(required = true) boolean aktiv,
            @Schema(required = true) boolean selbstAusgestellt,
            @Schema(required = true, description = "JDK-reguläre Ausdrücke; höchstens 20 Muster mit je 1'000 Zeichen")
            List<String> belegnummerMuster,
            @Schema(nullable = true) String fremdbelegArt,
            @Schema(nullable = true) String ohneZahlungsdatenArt,
            @Schema(required = true) boolean kiVorschlag,
            @Schema(required = true) List<String> kiFelder,
            @Schema(nullable = true, maxLength = Dokumentart.BESCHREIBUNG_MAX) String kiHinweise,
            @Schema(required = true) int reihenfolge,
            @Schema(nullable = true, maxLength = 1000, description = "JDK-RegEx mit Gruppen jahr und nr")
            String qrReferenzMuster) {
    }

    @Schema(name = "DokumentartAenderung",
            description = "Beim Anlegen sind code, name, vertraulichkeit und gesetzlichePflicht Pflicht; ohne "
                    + "aufbewahrungJahre gelten 10 Jahre, ohne aufbewahrungAb GESCHAEFTSJAHR, aufbewahrungJahre=null "
                    + "heisst unbefristet. Beim Ändern ersetzen die angegebenen Felder die bisherigen. Unbekannte "
                    + "Felder, doppelte Schlüssel → 400.")
    public record DokumentartAenderungDto(String code, String name, @Schema(nullable = true) String beschreibung,
            List<String> gruppen, List<String> pflichtfelder,
            @Schema(type = SchemaType.OBJECT) JsonNode zusatzSchema,
            @Schema(enumeration = {"NORMAL", "INTERN", "PERSONAL"}) String vertraulichkeit,
            @Schema(nullable = true, minimum = "1", maximum = "100") Integer aufbewahrungJahre,
            @Schema(nullable = true, enumeration = {"GESCHAEFTSJAHR", "GUELTIG_BIS", "BELEGDATUM", "FELD"})
            String aufbewahrungAb,
            @Schema(nullable = true) String aufbewahrungFeld,
            Boolean gesetzlichePflicht, Boolean aktiv,
            Boolean selbstAusgestellt, List<String> belegnummerMuster, String fremdbelegArt,
            String ohneZahlungsdatenArt, Boolean kiVorschlag, List<String> kiFelder,
            @Schema(nullable = true, maxLength = Dokumentart.BESCHREIBUNG_MAX) String kiHinweise,
            Integer reihenfolge, @Schema(nullable = true, maxLength = 1000) String qrReferenzMuster,
            @Schema(nullable = true, maxLength = GRUND_MAX, description = "Änderungsgrund für das Zugriffsprotokoll")
            String grund) {
    }

    @GET
    @AlleArchivRollen
    @ErlaubtLesen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle", ApiTokenScope.ROLLE_LESEN})
    @Operation(summary = "Dokumentarten des Mandanten auflisten (aktive und inaktive)",
            description = "Auch für ein Lese-Token des Mandanten (Spec 15, Req 3.4).")
    @APIResponse(responseCode = "200", description = "Dokumentarten",
            headers = @org.eclipse.microprofile.openapi.annotations.headers.Header(
                    name = "ETag", description = "Aktuelle Konfigurationsversion für If-Match"),
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(type = SchemaType.ARRAY, implementation = DokumentartDto.class)))
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: Grenze des Lese-Tokens erreicht",
            headers = @org.eclipse.microprofile.openapi.annotations.headers.Header(
                    name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public Response liste() {
        aufloesung.pruefen();
        int version = konfiguration.aktuelleVersion();
        return Response.ok(verwaltung.alle().stream().map(this::dto).toList())
                .tag(new EntityTag(Integer.toString(version))).build();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A11)
    @RolesAllowed("inhaber")
    @Operation(summary = "Dokumentart anlegen",
            description = "If-Match mit der Konfigurationsversion ist Pflicht; fehlt → 428, veraltet → 412. "
                    + "Ungültiges Zusatz-Schema → 422 ZUSATZ_UNGUELTIG; vergebener Code → 409 DOKUMENTART_EXISTIERT.")
    @RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = DokumentartAenderungDto.class)))
    @APIResponse(responseCode = "201", description = "Angelegt", content = @Content(
            mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = DokumentartDto.class)),
            headers = @org.eclipse.microprofile.openapi.annotations.headers.Header(
                    name = "ETag", description = "Neue Konfigurationsversion"))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "DOKUMENTART_EXISTIERT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "422", description = "ZUSATZ_UNGUELTIG oder KONFIGURATION_UNGUELTIG")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response anlegen(@HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch,
                            String body) {
        aufloesung.pruefen();
        int version = version(ifMatch);
        DokumentartAnfrage anfrage = anfrage(body);
        Dokumentart art = verwaltung.anlegen(anfrage.angaben(), version, wer(), anfrage.grund());
        return Response.status(Response.Status.CREATED).entity(dto(art))
                .tag(new EntityTag(Integer.toString(konfiguration.aktuelleVersion()))).build();
    }

    @PATCH
    @Path("/{code}")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A11)
    @RolesAllowed("inhaber")
    @Operation(summary = "Dokumentart ändern oder deaktivieren",
            description = "If-Match mit der Konfigurationsversion ist Pflicht; fehlt → 428, veraltet → 412. "
                    + "Angegebene Felder ersetzen die bisherigen; der Code bleibt. aktiv=false deaktiviert.")
    @RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = DokumentartAenderungDto.class)))
    @APIResponse(responseCode = "200", description = "Geänderte Dokumentart",
            headers = @org.eclipse.microprofile.openapi.annotations.headers.Header(
                    name = "ETag", description = "Neue Konfigurationsversion"),
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = DokumentartDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "422", description = "ZUSATZ_UNGUELTIG oder KONFIGURATION_UNGUELTIG")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response aendern(@PathParam("code") String code,
                            @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch,
                            String body) {
        aufloesung.pruefen();
        int version = version(ifMatch);
        DokumentartAnfrage anfrage = anfrage(body);
        Dokumentart art = verwaltung.aendern(code, anfrage.angaben(), version, wer(), anfrage.grund());
        return Response.ok(dto(art)).tag(new EntityTag(Integer.toString(konfiguration.aktuelleVersion()))).build();
    }

    @DELETE
    @Path("/{code}")
    @ErfordertAktion(Aktion.A11)
    @RolesAllowed("inhaber")
    @Operation(summary = "Dokumentart löschen",
            description = "If-Match mit der Konfigurationsversion ist Pflicht; fehlt → 428, veraltet → 412. "
                    + "Nur ohne Dokumente (auch verworfene); sonst 409 DOKUMENTART_IN_GEBRAUCH.")
    @APIResponse(responseCode = "204", description = "Gelöscht",
            headers = @org.eclipse.microprofile.openapi.annotations.headers.Header(
                    name = "ETag", description = "Neue Konfigurationsversion"))
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    @APIResponse(responseCode = "409", description = "DOKUMENTART_IN_GEBRAUCH")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response loeschen(@PathParam("code") String code,
                             @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch) {
        aufloesung.pruefen();
        int version = version(ifMatch);
        verwaltung.loeschen(code, version, wer(), null);
        return Response.noContent().tag(new EntityTag(Integer.toString(konfiguration.aktuelleVersion()))).build();
    }

    private DokumentartDto dto(Dokumentart art) {
        JsonNode schema;
        try {
            schema = json.readTree(art.zusatzSchema());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("zusatz_schema der Art " + art.code() + " ist kein JSON", e);
        }
        return new DokumentartDto(art.code(), art.name(), art.beschreibung(), art.gruppen(), art.pflichtfelder(),
                schema, art.vertraulichkeit().name(), art.aufbewahrung().jahre(),
                art.aufbewahrung().ab() == null ? null : art.aufbewahrung().ab().name(), art.aufbewahrung().feld(),
                art.gesetzlichePflicht(),
                    art.aktiv(), art.selbstAusgestellt(), art.belegnummerMuster(), art.fremdbelegArt(),
                    art.ohneZahlungsdatenArt(), art.kiVorschlag(), art.kiFelder(), art.kiHinweise(), art.reihenfolge(),
                    art.qrReferenzMuster());
    }

    private static DokumentartAnfrage anfrage(String text) {
        JsonNode body;
        try {
            body = text == null ? null : StrengesJson.lesen(text);
        } catch (JsonProcessingException e) {
            throw ungueltig();
        }
        if (body == null || !body.isObject()) {
            throw ungueltig();
        }
        Set<Feld> gesetzt = EnumSet.noneOf(Feld.class);
        for (Iterator<String> namen = body.fieldNames(); namen.hasNext(); ) {
            String name = namen.next();
            if (name.equals("grund")) {
                continue;
            }
            Feld feld = FELDER.get(name);
            if (feld == null) {
                throw ungueltig();
            }
            gesetzt.add(feld);
        }
        String grund = text(body, "grund");
        if (grund != null && (grund.length() > GRUND_MAX
                || grund.codePoints().anyMatch(c -> Character.getType(c) == Character.CONTROL))) {
            throw ungueltig();
        }
        return new DokumentartAnfrage(new DokumentartAngaben(gesetzt, text(body, "code"), text(body, "name"),
                text(body, "beschreibung"),
                liste(body, "gruppen"), liste(body, "pflichtfelder"),
                wert(body, "zusatzSchema", JsonNode::toString, n -> true),
                text(body, "vertraulichkeit"),
                wert(body, "aufbewahrungJahre", JsonNode::intValue, JsonNode::isInt),
                text(body, "aufbewahrungAb"),
                wert(body, "gesetzlichePflicht", JsonNode::booleanValue, JsonNode::isBoolean),
                wert(body, "aktiv", JsonNode::booleanValue, JsonNode::isBoolean),
                wert(body, "selbstAusgestellt", JsonNode::booleanValue, JsonNode::isBoolean),
                liste(body, "belegnummerMuster"), text(body, "fremdbelegArt"),
                text(body, "ohneZahlungsdatenArt"),
                wert(body, "kiVorschlag", JsonNode::booleanValue, JsonNode::isBoolean),
                liste(body, "kiFelder"), text(body, "kiHinweise"),
                wert(body, "reihenfolge", JsonNode::intValue, JsonNode::isInt),
                text(body, "aufbewahrungFeld"), text(body, "qrReferenzMuster")), grund == null ? null : grund.strip());
    }

    private String wer() {
        return identitaet.getPrincipal().getName();
    }

    private static int version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) {
            throw new FachFehler(Fehlercode.VERSION_FEHLT);
        }
        Matcher treffer = VERSION.matcher(ifMatch.strip());
        if (!treffer.matches()) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
        try {
            return Integer.parseInt(treffer.group(1));
        } catch (NumberFormatException e) {
            throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
        }
    }

    private record DokumentartAnfrage(DokumentartAngaben angaben, String grund) {
    }

    private static String text(JsonNode body, String name) {
        return wert(body, name, JsonNode::textValue, JsonNode::isTextual);
    }

    private static List<String> liste(JsonNode body, String name) {
        return wert(body, name, n -> {
            List<String> werte = new ArrayList<>();
            for (JsonNode element : n) {
                if (!element.isTextual()) {
                    throw ungueltig();
                }
                werte.add(element.textValue());
            }
            return werte;
        }, JsonNode::isArray);
    }

    /** Fehlendes Feld oder {@code null} ergibt {@code null}; ein Wert vom falschen Typ ist 400. */
    private static <T> T wert(JsonNode body, String name, Function<JsonNode, T> lesen,
                              Predicate<JsonNode> typ) {
        JsonNode knoten = body.get(name);
        if (knoten == null || knoten.isNull()) {
            return null;
        }
        if (!typ.test(knoten)) {
            throw ungueltig();
        }
        return lesen.apply(knoten);
    }

    private static FachFehler ungueltig() {
        return new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
    }
}
