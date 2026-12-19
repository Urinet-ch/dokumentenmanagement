package ch.urinet.archiv.integration.adapter.in.rest;

import ch.urinet.archiv.integration.application.mail.MailAbsenderVerwaltung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;

@Path("/einstellungen/mail-absender")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Einstellungen")
public class MailAbsenderResource {
    private final MailAbsenderVerwaltung verwaltung;
    private final MandantAufloesung mandant;

    public MailAbsenderResource(MailAbsenderVerwaltung verwaltung, MandantAufloesung mandant) {
        this.verwaltung = verwaltung;
        this.mandant = mandant;
    }

    @Schema(name = "MailAbsenderEingabe")
    public record Adresse(String adresse) {
    }

    @Schema(name = "MailAbsenderStand")
    public record Stand(String mandant, @Schema(nullable = true) String sammeladresse, List<String> adressen) {
    }

    @GET
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A20)
    @Operation(summary = "Zugelassene Absender lesen")
    public Stand lesen() {
        var stand = verwaltung.lesen(mandant.pruefen());
        return new Stand(stand.mandant(), stand.sammeladresse(), stand.adressen());
    }

    @POST
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A20)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Absender zulassen")
    @RequestBody(description = "Vollständige Absenderadresse", required = true,
            content = @Content(schema = @Schema(implementation = Adresse.class)))
    @APIResponse(responseCode = "204", description = "Absender zugelassen")
    @APIResponse(responseCode = "422", description = "Adresse ungültig oder nicht zulassbar")
    public Response hinzufuegen(Adresse eingabe) {
        verwaltung.hinzufuegen(mandant.pruefen(), eingabe == null ? null : eingabe.adresse());
        return Response.noContent().build();
    }

    @DELETE
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A20)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Absender entfernen")
    @RequestBody(description = "Vollständige Absenderadresse", required = true,
            content = @Content(schema = @Schema(implementation = Adresse.class)))
    @APIResponse(responseCode = "204", description = "Absender entfernt")
    @APIResponse(responseCode = "422", description = "Adresse ungültig")
    public Response entfernen(Adresse eingabe) {
        verwaltung.entfernen(mandant.pruefen(), eingabe == null ? null : eingabe.adresse());
        return Response.noContent().build();
    }
}
