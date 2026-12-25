package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetWeg;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungVerwaltung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.Optional;

@Path("/verwaltung/zugang")
@Tag(name = "Verwaltung")
@Produces(MediaType.APPLICATION_JSON)
public class ZugangResource {

    @Schema(name = "ZugangEinstellung")
    public record ZugangDto(@Schema(required = true) boolean nurTailnet,
                            @Schema(required = true) boolean ausnahmeWebseiten) {
        static ZugangDto aus(ZugangEinstellung einstellung) {
            return new ZugangDto(einstellung.nurTailnet(), einstellung.ausnahmeWebseiten());
        }
    }

    @Schema(name = "ZugangAenderung")
    public record AenderungDto(@Schema(required = true) Boolean nurTailnet,
                               @Schema(required = true) Boolean ausnahmeWebseiten,
                               @Schema(required = true) Boolean bestaetigt) {
    }

    private final ZugangEinstellungVerwaltung verwaltung;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final Berechtigung berechtigung;
    private final ApiTokenPasskeyPruefung passkey;
    private final TailnetWeg tailnetWeg;
    private final String betreiberMandant;

    public ZugangResource(ZugangEinstellungVerwaltung verwaltung, MandantAufloesung mandant,
                          SecurityIdentity identitaet, Berechtigung berechtigung,
                          ApiTokenPasskeyPruefung passkey, TailnetWeg tailnetWeg,
                          @ConfigProperty(name = "archiv.zugang.betreiber-mandant", defaultValue = "urinet")
                          String betreiberMandant) {
        this.verwaltung = verwaltung;
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.berechtigung = berechtigung;
        this.passkey = passkey;
        this.tailnetWeg = tailnetWeg;
        this.betreiberMandant = betreiberMandant;
    }

    @GET
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Operation(summary = "Globale Zugangseinstellung lesen")
    @APIResponse(responseCode = "200", description = "Aktuelle Einstellung",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = ZugangDto.class)),
            headers = @Header(name = "ETag", description = "Starke Versionskennung der Einstellung"))
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT")
    @APIResponse(responseCode = "503", description = "SPEICHER_NICHT_ERREICHBAR")
    public Response lesen() {
        betreiberPruefen();
        ZugangEinstellung einstellung = verwaltung.lesen();
        return privat(Response.ok(ZugangDto.aus(einstellung)))
                .tag(new EntityTag(Integer.toString(einstellung.version()))).build();
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Operation(summary = "Globale Zugangseinstellung ändern",
            description = "Änderungen verlangen eine frische Passkey-Anmeldung und If-Match.")
    @APIResponse(responseCode = "200", description = "Einstellung gespeichert",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = ZugangDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT oder ZWEITER_FAKTOR_NOETIG")
    @APIResponse(responseCode = "409", description = "ZUGANG_NICHT_TAILNET")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    @APIResponse(responseCode = "503", description = "SPEICHER_NICHT_ERREICHBAR")
    public Response aendern(@HeaderParam("If-Match") String ifMatch, AenderungDto aenderung,
                            @Context HttpServerRequest anfrage) {
        betreiberPruefen();
        passkey.pruefen();
        if (aenderung == null || aenderung.nurTailnet() == null || aenderung.ausnahmeWebseiten() == null
                || aenderung.bestaetigt() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        int version = Versionskopf.version(ifMatch);
        boolean tailnet = tailnetWeg.istTailnet(peer(anfrage), anfrage.headers().getAll(TailnetIdentitaet.ZUGANGSWEG));
        ZugangEinstellung einstellung = verwaltung.aendern(version, aenderung.nurTailnet(),
                aenderung.ausnahmeWebseiten(), aenderung.bestaetigt(), tailnet,
                identitaet.getPrincipal().getName());
        return privat(Response.ok(ZugangDto.aus(einstellung)))
                .tag(new EntityTag(Integer.toString(einstellung.version()))).build();
    }

    private void betreiberPruefen() {
        MandantCode code = mandant.pruefen();
        if (!code.wert().equals(betreiberMandant)) {
            Optional<String> benutzer = Optional.ofNullable(identitaet.getPrincipal())
                    .map(java.security.Principal::getName);
            berechtigung.ohneZugang(benutzer, Optional.of(Rolle.INHABER), Optional.of(Aktion.A14));
        }
    }

    private static String peer(HttpServerRequest anfrage) {
        var adresse = anfrage.connection().remoteAddress();
        return adresse == null ? null : adresse.hostAddress();
    }

    private static Response.ResponseBuilder privat(Response.ResponseBuilder antwort) {
        return antwort.header("Cache-Control", "no-store");
    }
}
