package ch.urinet.archiv.steuerunterlagen.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeVerwaltung;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.Instant;
import java.util.List;

@Path("/steuer/jahresfreigaben")
@Tag(name = "Steuerunterlagen")
@Produces(MediaType.APPLICATION_JSON)
public class SteuerJahresfreigabeResource {

    private final JahresfreigabeVerwaltung verwaltung;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;

    public SteuerJahresfreigabeResource(JahresfreigabeVerwaltung verwaltung, MandantAufloesung mandant,
                                        SecurityIdentity identitaet) {
        this.verwaltung = verwaltung;
        this.mandant = mandant;
        this.identitaet = identitaet;
    }

    @Schema(name = "SteuerJahresfreigabe")
    public record FreigabeDto(@Schema(minimum = "1", maximum = "9999") int jahr,
                              @Schema(minLength = 1, maxLength = 200) String treuhaenderId) {
    }

    @Schema(name = "AktiveJahresfreigabeDto")
    public record AktiveJahresfreigabeDto(
            @Schema(required = true, minLength = 1, maxLength = 255) String treuhaenderId,
            @Schema(required = true, minimum = "1", maximum = "9999") int jahr,
            @Schema(required = true, format = "date-time") Instant freigegebenAm) {
        static AktiveJahresfreigabeDto aus(Jahresfreigabe freigabe) {
            return new AktiveJahresfreigabeDto(
                    freigabe.treuhaenderId(), freigabe.jahr(), freigabe.freigegebenAm());
        }
    }

    @GET
    @ErfordertAktion(Aktion.A37)
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @RolesAllowed("inhaber")
    @APIResponse(responseCode = "200", description = "Aktive Jahresfreigaben des eigenen Mandanten")
    @APIResponse(responseCode = "403", description = "Nur der Inhaber darf Jahresfreigaben lesen")
    public List<AktiveJahresfreigabeDto> aktiveFreigaben() {
        return verwaltung.aktiveFreigaben(akteur(), mandant.pruefen()).stream()
                .map(AktiveJahresfreigabeDto::aus).toList();
    }

    @POST
    @ErfordertAktion(Aktion.A37)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @RolesAllowed("inhaber")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "204", description = "Jahresfreigabe erteilt")
    @APIResponse(responseCode = "400", description = "Jahr, Kennung oder Freigabeziel ungültig")
    @APIResponse(responseCode = "403", description = "Nur der Inhaber darf Jahresfreigaben erteilen")
    public Response freigeben(FreigabeDto eingabe) {
        MandantCode mandantCode = mandant.pruefen();
        if (eingabe == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        verwaltung.freigeben(akteur(), mandantCode, eingabe.jahr(), eingabe.treuhaenderId());
        return Response.noContent().build();
    }

    @POST
    @Path("/{jahr}/{treuhaenderId}/widerrufen")
    @ErfordertAktion(Aktion.A37)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @RolesAllowed("inhaber")
    @APIResponse(responseCode = "204", description = "Jahresfreigabe widerrufen")
    @APIResponse(responseCode = "400", description = "Jahr oder Treuhänder-Kennung ungültig")
    @APIResponse(responseCode = "403", description = "Nur der Inhaber darf Jahresfreigaben widerrufen")
    public Response widerrufen(
            @Parameter(name = "jahr", in = ParameterIn.PATH, required = true,
                    schema = @Schema(minimum = "1", maximum = "9999"))
            @PathParam("jahr") int jahr,
            @Parameter(name = "treuhaenderId", in = ParameterIn.PATH, required = true,
                    schema = @Schema(minLength = 1, maxLength = 200))
            @PathParam("treuhaenderId") String treuhaenderId) {
        verwaltung.widerrufen(akteur(), mandant.pruefen(), jahr, treuhaenderId);
        return Response.noContent().build();
    }

    private Benutzer akteur() {
        String id = identitaet.getPrincipal().getName();
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow();
        return new Benutzer(id, rolle);
    }
}
