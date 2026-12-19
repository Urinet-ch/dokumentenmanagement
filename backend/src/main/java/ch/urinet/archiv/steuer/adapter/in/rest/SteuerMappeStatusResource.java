package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerMappeVerwaltung;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/steuer-mappen")
@Tag(name = "Steuerunterlagen")
@Produces(MediaType.APPLICATION_JSON)
public class SteuerMappeStatusResource {
    private final SteuerMappeVerwaltung verwaltung;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;

    public SteuerMappeStatusResource(SteuerMappeVerwaltung verwaltung, MandantAufloesung aufloesung,
                                    SecurityIdentity identitaet) {
        this.verwaltung = verwaltung;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
    }

    @GET
    @Path("/{id}")
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "PDF-Steuermappe anhand ihrer ID abfragen")
    @APIResponse(responseCode = "200", description = "Auftragsstatus und Fortschritt")
    @APIResponse(responseCode = "403", description = "Rolle nicht berechtigt")
    @APIResponse(responseCode = "404", description = "Mappe nicht gefunden oder nicht sichtbar")
    public Response status(@PathParam("id") String id) {
        aufloesung.pruefen();
        Benutzer benutzer = new Benutzer(identitaet.getPrincipal().getName(),
                Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow());
        verwaltung.rollePruefen(benutzer);
        return Response.ok(SteuerMappeResource.dto(verwaltung.status(benutzer, SteuerMappeResource.uuid(id))))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }
}
