package ch.urinet.archiv.wissen.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.wissen.application.WissenEntwurfLesen;
import ch.urinet.archiv.wissen.application.FreigabeDienst;
import ch.urinet.archiv.wissen.application.FreigabeAnnahme;
import ch.urinet.archiv.wissen.application.ManuellerWissensentwurf;
import ch.urinet.archiv.wissen.application.ChatWissensentwurf;
import ch.urinet.archiv.wissen.application.WissenIngestStarten;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.CacheControl;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.UUID;

@Path("/wissensentwuerfe")
@Tag(name = "Wissensbasis")
@Produces(MediaType.APPLICATION_JSON)
public class WissenEntwurfResource {
    private final WissenEntwurfLesen lesen;
    private final FreigabeDienst freigabe;
    private final ManuellerWissensentwurf manuell;
    private final ChatWissensentwurf analyse;
    private final WissenIngestStarten ingest;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final ObjectMapper mapper;

    public WissenEntwurfResource(WissenEntwurfLesen lesen, FreigabeDienst freigabe, ManuellerWissensentwurf manuell,
                                 ChatWissensentwurf analyse, WissenIngestStarten ingest, MandantAufloesung mandant,
                                 SecurityIdentity identitaet, ObjectMapper mapper) {
        this.lesen = lesen;
        this.freigabe = freigabe;
        this.manuell = manuell;
        this.analyse = analyse;
        this.ingest = ingest;
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.mapper = mapper;
    }

    @GET
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Wissensentwürfe auflisten",
            description = "A17 sieht alle Entwürfe; A18 nur den Status eigener Analysevorschläge.")
    @APIResponse(responseCode = "200", description = "Entwürfe")
    @APIResponse(responseCode = "403", description = "Rolle darf keine Entwürfe lesen")
    public Response liste(@QueryParam("status") String status) {
        mandant.pruefen();
        return privat(lesen.liste(benutzer(), status));
    }

    @GET
    @Path("/{id}")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.WISSEN_ANZEIGEN)
    @Operation(summary = "Wissensentwurf abrufen",
            description = "A17 sieht Fassungen und Diffs; A18 nur Status, Entscheide und Gründe eigener Analysen.")
    @APIResponse(responseCode = "200", description = "Entwurf mit Importherkunft für A17; nur Status für A18",
            content = @Content(schema = @Schema(oneOf = {
                    WissenEntwurfLesen.Vollansicht.class, WissenEntwurfLesen.StatusAnsicht.class})))
    @APIResponse(responseCode = "403", description = "Rolle darf den Entwurf nicht lesen")
    @APIResponse(responseCode = "404", description = "Entwurf nicht gefunden")
    public Response lesen(@PathParam("id") @Parameter(description = "ID des Entwurfs",
            schema = @Schema(format = "uuid")) String id) {
        mandant.pruefen();
        Benutzer benutzer = benutzer();
        UUID entwurfId;
        try {
            entwurfId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            lesen.nichtGefunden(benutzer);
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return privat(lesen.lesen(benutzer, entwurfId));
    }

    @POST
    @Path("/{entwurfId}/abschnitte/{nr}/wiederholen")
    @ErfordertAktion(Aktion.A17)
    @RolesAllowed({"inhaber", "geschaeftsstelle"})
    @Consumes(MediaType.APPLICATION_JSON)
    @Protokolliert(aktion = ProtokollAktion.WISSEN_INGEST)
    @Operation(summary = "Fehlerhaften Ingest-Abschnitt wiederholen",
            description = "Verarbeitet nur den betroffenen Abschnitt erneut und baut die Vorschläge darauf neu auf.")
    @APIResponse(responseCode = "202", description = "Abschnitt erneut eingereiht",
            content = @Content(schema = @Schema(implementation = WissenIngestResource.AuftragDto.class)))
    @APIResponse(responseCode = "400", description = "Abschnittsnummer ungültig")
    @APIResponse(responseCode = "403", description = "Rolle darf den Abschnitt nicht wiederholen")
    @APIResponse(responseCode = "404", description = "Ingest-Entwurf nicht gefunden")
    @APIResponse(responseCode = "409", description = "Entwurf, Quelle oder Abschnitt ist nicht mehr aktuell")
    @APIResponse(responseCode = "429", description = "Ingest- oder Monatsbudget reicht nicht aus")
    public Response abschnittWiederholen(@PathParam("entwurfId") UUID entwurfId, @PathParam("nr") int nummer) {
        mandant.pruefen();
        Benutzer benutzer = benutzer();
        WissenIngestStarten.Ergebnis ergebnis;
        try {
            ergebnis = ingest.abschnittWiederholen(entwurfId, nummer, benutzer.id());
        } catch (FachFehler fehler) {
            if (fehler.code() == Fehlercode.NICHT_GEFUNDEN) {
                lesen.nichtGefunden(benutzer);
            }
            throw fehler;
        }
        return Response.accepted(new WissenIngestResource.AuftragDto(ergebnis.entwurfId(), ergebnis.status(),
                ergebnis.geschaetzteTokens(), ergebnis.hinweis())).build();
    }

    @Schema(name = "WissenVerwerfen")
    public record VerwerfenDto(String grund) {
    }

    @Schema(name = "WissenAnnehmen")
    public record AnnehmenDto(FreigabeAnnahme.Bearbeitung fassung, String vertraulichkeit, String grund) {
    }

    @Schema(name = "WissenAnalyse")
    public record AnalyseDto(String nachrichtId) {
    }

    @POST
    @Path("/analyse")
    @ErfordertAktion(Aktion.A18)
    @RolesAllowed({"inhaber", "mitarbeiter", "geschaeftsstelle"})
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Eigene Chat-Antwort als Analyse vorschlagen")
    @APIResponse(responseCode = "201", description = "Analyseentwurf angelegt")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: Schlüssel mit anderem Anfrageinhalt")
    @APIResponse(responseCode = "403", description = "Rolle darf keine Analyse vorschlagen")
    @APIResponse(responseCode = "404", description = "Antwort oder Quelle nicht sichtbar")
    @APIResponse(responseCode = "422", description = "Analyse aus diesem Gespräch nicht möglich")
    @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = false,
            description = "UUID je logischem Versuch; bei Wiederholung unverändert senden",
            schema = @Schema(format = "uuid"))
    public Response analyse(AnalyseDto eingabe, @HeaderParam("Idempotency-Key") String idempotencyKey) {
        mandant.pruefen();
        UUID schluessel = idempotenzSchluessel(idempotencyKey);
        Benutzer benutzer = benutzer();
        UUID id = schluessel == null ? analyse.anlegen(benutzer, eingabe == null ? null : eingabe.nachrichtId())
                : analyse.anlegen(benutzer, eingabe == null ? null : eingabe.nachrichtId(),
                identitaet.getPrincipal().getName(), schluessel, serialisieren(eingabe));
        return Response.status(Response.Status.CREATED).entity(java.util.Map.of("id", id)).build();
    }

    @POST
    @ErfordertAktion(Aktion.A17)
    @RolesAllowed({"inhaber", "geschaeftsstelle"})
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Manuellen Wissensentwurf anlegen")
    @APIResponse(responseCode = "201", description = "Entwurf angelegt und geprüft")
    @APIResponse(responseCode = "400", description = "Anfrage ungültig")
    @APIResponse(responseCode = "403", description = "Rolle darf keine Entwürfe anlegen")
    @APIResponse(responseCode = "404", description = "Seite nicht vorhanden oder nicht sichtbar")
    public Response anlegen(ManuellerWissensentwurf.Eingabe eingabe) {
        mandant.pruefen();
        UUID id = manuell.anlegen(benutzer(), eingabe);
        return Response.status(Response.Status.CREATED).entity(java.util.Map.of("id", id)).build();
    }

    @POST
    @Path("/{entwurfId}/aenderungen/{nr}/annehmen")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Eine Wissensänderung annehmen")
    @APIResponse(responseCode = "204", description = "Änderung angenommen")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "Rolle darf Änderungen nicht annehmen")
    @APIResponse(responseCode = "404", description = "Änderung nicht gefunden oder nicht sichtbar")
    @APIResponse(responseCode = "409", description = "Änderung ist nicht offen")
    @APIResponse(responseCode = "412", description = "Version veraltet")
    @APIResponse(responseCode = "422", description = "Fassung hat Befunde oder die Vertraulichkeit ist ungültig")
    @APIResponse(responseCode = "428", description = "If-Match fehlt")
    public Response annehmen(@PathParam("entwurfId") UUID entwurfId, @PathParam("nr") int nummer,
                             @HeaderParam("If-Match") @Parameter(required = true) String ifMatch,
                             @HeaderParam("X-Real-Ip") @Parameter(hidden = true) String realIp,
                             AnnehmenDto angaben) {
        mandant.pruefen();
        freigabe.annehmen(benutzer(), entwurfId, nummer, () -> Versionskopf.version(ifMatch),
                angaben == null ? null : angaben.fassung(), angaben == null ? null : angaben.vertraulichkeit(),
                angaben == null ? null : angaben.grund(), realIp);
        return Response.noContent().build();
    }

    @POST
    @Path("/{entwurfId}/aenderungen/{nr}/verwerfen")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Wissensänderung verwerfen")
    @APIResponse(responseCode = "204", description = "Änderung verworfen")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "Rolle darf Änderungen nicht verwerfen")
    @APIResponse(responseCode = "404", description = "Änderung nicht gefunden oder nicht sichtbar")
    @APIResponse(responseCode = "409", description = "Änderung ist nicht offen")
    @APIResponse(responseCode = "412", description = "Version veraltet")
    @APIResponse(responseCode = "422", description = "Grund fehlt")
    @APIResponse(responseCode = "428", description = "If-Match fehlt")
    public Response verwerfen(@PathParam("entwurfId") UUID entwurfId, @PathParam("nr") int nummer,
                              @HeaderParam("If-Match") @Parameter(required = true) String ifMatch,
                              @HeaderParam("X-Real-Ip") @Parameter(hidden = true) String realIp,
                              VerwerfenDto angaben) {
        mandant.pruefen();
        freigabe.verwerfen(benutzer(), entwurfId, nummer, () -> Versionskopf.version(ifMatch),
                angaben == null ? null : angaben.grund(), realIp);
        return Response.noContent().build();
    }

    @POST
    @Path("/{entwurfId}/aenderungen/{nr}/neu-erzeugen")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Veraltete Wissensänderung neu erzeugen")
    @APIResponse(responseCode = "202", description = "Neuerzeugung eingereiht")
    @APIResponse(responseCode = "403", description = "Rolle darf Änderungen nicht neu erzeugen")
    @APIResponse(responseCode = "404", description = "Änderung nicht gefunden oder nicht sichtbar")
    @APIResponse(responseCode = "409", description = "Änderung kann nicht neu erzeugt werden")
    @APIResponse(responseCode = "412", description = "Version veraltet")
    @APIResponse(responseCode = "428", description = "If-Match fehlt")
    public Response neuErzeugen(@PathParam("entwurfId") UUID entwurfId, @PathParam("nr") int nummer,
                                @HeaderParam("If-Match") @Parameter(required = true) String ifMatch) {
        mandant.pruefen();
        freigabe.neuErzeugen(benutzer(), entwurfId, nummer, () -> Versionskopf.version(ifMatch));
        return Response.accepted().build();
    }

    private Benutzer benutzer() {
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles())
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_ERLAUBT));
        return new Benutzer(identitaet.getPrincipal().getName(), rolle);
    }

    private static Response privat(Object daten) {
        CacheControl cache = new CacheControl();
        cache.setPrivate(true);
        cache.setNoStore(true);
        return Response.ok(daten).cacheControl(cache).build();
    }

    private UUID idempotenzSchluessel(String wert) {
        if (wert == null) {
            return null;
        }
        try {
            UUID schluessel = UUID.fromString(wert);
            if (!schluessel.toString().equalsIgnoreCase(wert)) {
                throw new IllegalArgumentException();
            }
            return schluessel;
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private byte[] serialisieren(AnalyseDto eingabe) {
        try {
            return mapper.writeValueAsBytes(eingabe);
        } catch (JacksonException e) {
            throw new IllegalStateException("Analyseanfrage nicht serialisiert", e);
        }
    }
}
