package ch.urinet.archiv.verarbeitung.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.sicherheit.application.ErlaubtScope;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungVerwalten;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.HeaderParam;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

/** Pull-Endpunkte der lokalen Erstklassifizierung (Spec 09, Req 18.3–18.7). */
@Path("/klassifizierung")
@Tag(name = "Klassifizierung")
@Produces(MediaType.APPLICATION_JSON)
public class KlassifizierungResource {

    static final String PNG = "image/png";
    static final String ERWARTETER_MANDANT = "X-Archiv-Erwarteter-Mandant";

    private final KlassifizierungVerwalten klassifizierung;
    private final SecurityIdentity identitaet;
    private final ObjectMapper json;
    private final int renderSeitenMax;

    public KlassifizierungResource(KlassifizierungVerwalten klassifizierung, SecurityIdentity identitaet,
                                   ObjectMapper json,
                                   @ConfigProperty(name = "archiv.ki.render-seiten-max") int renderSeitenMax) {
        this.klassifizierung = klassifizierung;
        this.identitaet = identitaet;
        this.json = json;
        this.renderSeitenMax = renderSeitenMax;
    }

    @Schema(name = "LokaleKlassifizierungEingabe", description = "Text- und QR-Eingaben, nie das Original")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EingabeDto(
            @Schema(required = true) UUID sperre,
            @Schema(required = true) UUID dokumentId,
            @Schema(required = true) int dokumentVersion,
            @Schema(required = true, format = "date-time") java.time.Instant laeuftAb,
            @Schema(required = true, pattern = "^[0-9a-f]{64}$") String sha256,
            @Schema(required = true) String volltext,
            @Schema(required = true, nullable = true, type = SchemaType.OBJECT) JsonNode qrDaten,
            @Schema(required = true) int konfigurationVersion,
            @Schema(required = true) String promptVersion,
            @Schema(required = true) String schemaVersion,
            @Schema(required = true) boolean bildweg,
            @Schema(description = "Begrenzte Seitenzahl des PDF/A; Bildseiten werden nur über den "
                    + "Seiten-Endpunkt geladen")
            Integer seiten,
            @Schema(required = true,
                    description = "Die letzte Seite ist zusätzlich zu den begrenzten Seiten abrufbar")
            boolean letzteSeiteAnhaengen) {
    }

    @Schema(name = "LokalerKlassifizierungVorschlag")
    public record VorschlagDto(
            @Schema(required = true) String promptVersion,
            @Schema(required = true) String schemaVersion,
            @Schema(required = true) Integer konfigurationVersion,
            @Schema(required = true, type = SchemaType.OBJECT,
                    description = "Vorschlagsdatei urinet-vorschlag-v1") JsonNode vorschlag) {
    }

    @POST
    @Path("/abholen")
    @ErlaubtScope(ApiTokenScope.KLASSIFIZIEREN)
    @RolesAllowed(ApiTokenScope.ROLLE_KLASSIFIZIEREN)
    @Operation(summary = "Bereitgestellte Dokumente abholen",
            description = "Sperrt bis zu fünf bereitgestellte Dokumente je zehn Minuten. Liefert nur Volltext, "
                    + "Swiss-QR-Werte, Versionskennungen und Seitenhinweise; Originale werden nie geliefert.")
    @APIResponse(responseCode = "200", description = "Abgeholte Dokumente; leere Liste, wenn nichts bereitsteht",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(type = SchemaType.ARRAY, implementation = EingabeDto.class)))
    @APIResponse(responseCode = "400", description = "Mandantenkennung ungültig")
    @APIResponse(responseCode = "401", description = "Anmeldung fehlt oder Zugang nicht über das Tailnet")
    @APIResponse(responseCode = "403", description = "Scope passt nicht oder Zugang im Modus «nur Tailnet» gesperrt")
    @APIResponse(responseCode = "413", description = "Anfrage überschreitet die Grössengrenze")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: API-Token-Prüfung begrenzt",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public List<EingabeDto> abholen(
            @HeaderParam(ERWARTETER_MANDANT)
            @Parameter(name = ERWARTETER_MANDANT, in = ParameterIn.HEADER, required = true,
                    description = "Lokale Mandantenkennung als Abgleich; bestimmt nie den Mandanten")
            String erwarteterMandant) {
        return klassifizierung.abholen(tokenId(), erwarteterMandant).stream().map(this::dto).toList();
    }

    @GET
    @Path("/{sperre}/seiten/{nr}")
    @Produces(PNG)
    @ErlaubtScope(ApiTokenScope.KLASSIFIZIEREN)
    @RolesAllowed(ApiTokenScope.ROLLE_KLASSIFIZIEREN)
    @Operation(summary = "Seite für den Bildweg lesen",
            description = "PNG einer gerenderten PDF/A-Seite, nur beim Bildweg und mit gültiger Sperre. "
                    + "Der Seitenwert «letzte» lädt bei langen Dokumenten die zusätzliche letzte Seite.")
    @APIResponse(responseCode = "200", description = "PNG-Seite",
            content = @Content(mediaType = PNG, schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "401", description = "Anmeldung fehlt oder Zugang nicht über das Tailnet")
    @APIResponse(responseCode = "403", description = "Scope passt nicht oder Zugang im Modus «nur Tailnet» gesperrt")
    @APIResponse(responseCode = "413", description = "Anfrage überschreitet die Grössengrenze")
    @APIResponse(responseCode = "404", description = "Seite fehlt oder ist nicht Teil des Bildwegs")
    @APIResponse(responseCode = "409", description = "SPERRE_UNGUELTIG")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: API-Token-Prüfung begrenzt",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public Response seite(@PathParam("sperre") UUID sperre, @PathParam("nr") String nr) {
        String id = tokenId();
        InputStream bild = "letzte".equals(nr) ? klassifizierung.letzteSeiteLaden(id, sperre)
                : klassifizierung.seiteLaden(id, sperre, seitenNummer(nr));
        return bildAntwort(bild);
    }

    private Response bildAntwort(InputStream bild) {
        StreamingOutput ausgabe = ziel -> {
            try (bild) {
                bild.transferTo(ziel);
            }
        };
        return Response.ok(ausgabe, PNG).header(HttpHeaders.CACHE_CONTROL, "private, no-store").build();
    }

    @PUT
    @Path("/{sperre}/vorschlag")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErlaubtScope(ApiTokenScope.KLASSIFIZIEREN)
    @RolesAllowed(ApiTokenScope.ROLLE_KLASSIFIZIEREN)
    @Operation(summary = "Lokalen Rohvorschlag zurückschreiben",
            description = "Prüft Sperre, Version und urinet-vorschlag-v1, speichert den Rohvorschlag und reiht die "
                    + "bestehende Nachbearbeitung ein. Das Archiv ruft kein Modell auf.")
    @APIResponse(responseCode = "202", description = "Vorschlag angenommen")
    @APIResponse(responseCode = "401", description = "Anmeldung fehlt oder Zugang nicht über das Tailnet")
    @APIResponse(responseCode = "403", description = "Scope passt nicht oder Zugang im Modus «nur Tailnet» gesperrt")
    @APIResponse(responseCode = "413", description = "Anfrage überschreitet die Grössengrenze")
    @APIResponse(responseCode = "409", description = "SPERRE_UNGUELTIG, DOKUMENT_GEAENDERT oder VERSION_ABWEICHEND")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "422", description = "VORSCHLAG_UNGUELTIG")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: API-Token-Prüfung begrenzt",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    @RequestBody(content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = VorschlagDto.class)))
    public Response vorschlag(@PathParam("sperre") UUID sperre, VorschlagDto anfrage) {
        if (anfrage == null || anfrage.vorschlag() == null) {
            throw new FachFehler(Fehlercode.VORSCHLAG_UNGUELTIG);
        }
        byte[] daten;
        try {
            daten = json.writeValueAsBytes(anfrage.vorschlag());
        } catch (JsonProcessingException e) {
            throw new FachFehler(Fehlercode.VORSCHLAG_UNGUELTIG);
        }
        klassifizierung.vorschlagZurueckschreiben(tokenId(), sperre, anfrage.promptVersion(),
                anfrage.schemaVersion(), anfrage.konfigurationVersion(), daten);
        return Response.accepted().build();
    }

    @DELETE
    @Path("/{sperre}")
    @ErlaubtScope(ApiTokenScope.KLASSIFIZIEREN)
    @RolesAllowed(ApiTokenScope.ROLLE_KLASSIFIZIEREN)
    @Operation(summary = "Klassifizierungssperre freigeben")
    @APIResponse(responseCode = "204", description = "Sperre freigegeben")
    @APIResponse(responseCode = "401", description = "Anmeldung fehlt oder Zugang nicht über das Tailnet")
    @APIResponse(responseCode = "403", description = "Scope passt nicht oder Zugang im Modus «nur Tailnet» gesperrt")
    @APIResponse(responseCode = "413", description = "Anfrage überschreitet die Grössengrenze")
    @APIResponse(responseCode = "404", description = "Sperre fehlt, ist abgelaufen oder gehört einem anderen Token")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: API-Token-Prüfung begrenzt",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public Response freigeben(@PathParam("sperre") UUID sperre,
                              @QueryParam("ohneErgebnis") boolean ohneErgebnis) {
        klassifizierung.freigeben(tokenId(), sperre, ohneErgebnis);
        return Response.noContent().build();
    }

    EingabeDto dto(Abholung abholung) {
        JsonNode qr;
        try {
            qr = abholung.qrDaten() == null ? json.nullNode() : json.readTree(abholung.qrDaten());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Gespeicherte QR-Daten sind kein gültiges JSON", e);
        }
        boolean letzteSeiteAnhaengen = KlassifizierungVerwalten.istBildweg(abholung.mime())
                && abholung.seiten() != null && abholung.seiten() > renderSeitenMax;
        Integer seiten = abholung.seiten() == null ? null : Math.min(abholung.seiten(), renderSeitenMax);
        return new EingabeDto(abholung.sperre(), abholung.dokumentId(), abholung.dokumentVersion(),
                abholung.ablauf(), abholung.sha256(), abholung.volltext(), qr, abholung.konfigurationVersion(),
                ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT,
                KlassifizierungVerwalten.istBildweg(abholung.mime()), seiten, letzteSeiteAnhaengen);
    }

    private String tokenId() {
        String name = identitaet.getPrincipal().getName();
        if (name == null || !name.matches("token:[a-z0-9]{12}")) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        return name.substring("token:".length());
    }

    private static int seitenNummer(String wert) {
        try {
            int nummer = Integer.parseInt(wert);
            if (nummer > 0) {
                return nummer;
            }
        } catch (NumberFormatException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
    }
}
