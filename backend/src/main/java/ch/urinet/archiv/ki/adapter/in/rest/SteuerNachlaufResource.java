package ch.urinet.archiv.ki.adapter.in.rest;

import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.NichtDokumentbezogen;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Explizite Auswahl archivierter Dokumente für OD-9 B; nur ein Vorschlagsauftrag wird eingereiht. */
@Path("/steuer-nachlaeufe")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class SteuerNachlaufResource {

    private static final int MAX_DOKUMENTE = 19;

    private final SteuerNachlaufPort nachlauf;
    private final SteuerNachlaufBudget budget;
    private final AuftragService auftraege;
    private final MandantAufloesung mandant;

    public SteuerNachlaufResource(SteuerNachlaufPort nachlauf, SteuerNachlaufBudget budget,
                                  AuftragService auftraege, MandantAufloesung mandant) {
        this.nachlauf = nachlauf;
        this.budget = budget;
        this.auftraege = auftraege;
        this.mandant = mandant;
    }

    public record Anfrage(List<UUID> dokumente) {
    }

    public record Antwort(List<Long> auftraege) {
    }

    public record FortschrittAntwort(long auftragId, String status, int abgeschlossen, int gesamt,
                                     boolean fortsetzbar) {
    }

    @POST
    @Transactional
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @APIResponse(responseCode = "202", description = "Nachlaufauftrag angenommen",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = Antwort.class)))
    @APIResponse(responseCode = "400", description = "Anfrage ungültig")
    @APIResponse(responseCode = "404", description = "Dokument nicht gefunden")
    @APIResponse(responseCode = "409", description = "Steuer-Nachlauf bereits aktiv")
    @APIResponse(responseCode = "429", description = "Steuer-Nachlaufbudget erschöpft")
    public Response starten(Anfrage anfrage) {
        if (anfrage == null || anfrage.dokumente() == null || anfrage.dokumente().isEmpty()
                || anfrage.dokumente().size() > MAX_DOKUMENTE
                || anfrage.dokumente().stream().anyMatch(java.util.Objects::isNull)) {
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
        LinkedHashSet<UUID> ids = new LinkedHashSet<>(anfrage.dokumente());
        if (ids.size() != anfrage.dokumente().size()) {
            return Response.status(Response.Status.BAD_REQUEST).build();
        }
        var archivierte = nachlauf.archivierteDokumenteLaden(ids);
        Set<UUID> geladeneIds = archivierte.stream()
                .map(SteuerNachlaufPort.ArchivierterBeleg::id)
                .collect(java.util.stream.Collectors.toSet());
        if (archivierte.size() != ids.size() || !geladeneIds.equals(ids)) {
            throw new NotFoundException();
        }
        if (!budget.darfFortsetzen()) {
            return Response.status(429).build();
        }
        if (auftraege.offen(SteuerKiNachlaufHandler.TYP, Optional.empty(), true).isPresent()) {
            return Response.status(Response.Status.CONFLICT).build();
        }
        Map<String, Object> nutzlast = new java.util.LinkedHashMap<>();
        int nummer = 1;
        for (UUID id : ids) {
            nutzlast.put("dokument" + nummer++, id);
        }
        long auftragId = auftraege.einreihen(SteuerKiNachlaufHandler.TYP, new Nutzlast(nutzlast));
        return Response.accepted(new Antwort(List.of(auftragId))).build();
    }

    @GET
    @Path("/{auftragId}")
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @APIResponse(responseCode = "200", description = "Nachlaufstatus ohne Dokumentinhalte")
    @APIResponse(responseCode = "404", description = "Nachlauf nicht gefunden")
    public FortschrittAntwort fortschritt(@jakarta.ws.rs.PathParam("auftragId") long auftragId) {
        return nachlauf.fortschritt(auftragId, mandant.pruefen())
                .map(stand -> new FortschrittAntwort(auftragId, stand.status(), stand.abgeschlossen(),
                        stand.gesamt(), stand.fortsetzbar()))
                .orElseThrow(NotFoundException::new);
    }

    @POST
    @Path("/{auftragId}/fortsetzen")
    @Consumes(MediaType.WILDCARD)
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_AENDERN)
    @APIResponse(responseCode = "202", description = "Budget-Nachlauf wird fortgesetzt")
    @APIResponse(responseCode = "404", description = "Nachlauf nicht gefunden")
    @APIResponse(responseCode = "409", description = "Nachlauf ist nicht wegen Budget erschöpft oder läuft bereits")
    @APIResponse(responseCode = "429", description = "Monatsbudget ist weiterhin erschöpft")
    public Response fortsetzen(@jakarta.ws.rs.PathParam("auftragId") long auftragId) {
        if (auftragId < 1) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        var mandantCode = mandant.pruefen();
        if (!nachlauf.fortschritt(auftragId, mandantCode).isPresent()) {
            throw new NotFoundException();
        }
        if (!budget.darfFortsetzen()) {
            return Response.status(429).build();
        }
        if (!nachlauf.wiederaufnehmen(auftragId, mandantCode)) {
            return Response.status(Response.Status.CONFLICT).build();
        }
        return Response.accepted().build();
    }
}
