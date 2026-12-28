package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.application.DublettenRepository;
import ch.urinet.archiv.dokument.application.DublettenRepository.BelegnummerAlias;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.Optional;

/** Belegnummer-Aliasse pflegt nur ein Konto mit Recht A11 (Spec 09, Requirement 11.3). */
@Path("/dokumente/belegnummer-aliase")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Dokumente")
@RolesAllowed("inhaber")
@Transactional
public class BelegnummerAliasResource {

    private final DublettenRepository repository;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;

    public BelegnummerAliasResource(DublettenRepository repository, MandantAufloesung mandant,
                                    SecurityIdentity identitaet) {
        this.repository = repository;
        this.mandant = mandant;
        this.identitaet = identitaet;
    }

    @Schema(name = "BelegnummerAlias")
    public record AliasDto(@Schema(required = true, minLength = 1, maxLength = 100) String art,
                           @Schema(required = true, minLength = 1, maxLength = 100) String alias,
                           @Schema(required = true, minLength = 1, maxLength = 100) String belegnummer) {
    }

    @GET
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A11)
    @Operation(summary = "Belegnummer-Aliasse lesen")
    @APIResponse(responseCode = "200", description = "Aliasse des Mandanten")
    public List<BelegnummerAlias> lesen(@QueryParam("art") String art) {
        mandant.pruefen();
        return repository.belegnummerAliasse(Optional.ofNullable(art).map(String::strip).filter(s -> !s.isEmpty()));
    }

    @PUT
    @RolesAllowed("inhaber")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A11)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Belegnummer-Alias anlegen oder ändern")
    @APIResponse(responseCode = "204", description = "Alias gespeichert")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    public Response setzen(AliasDto alias) {
        mandant.pruefen();
        if (alias == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        String art = text(alias.art());
        String alt = text(alias.alias());
        String neu = text(alias.belegnummer());
        if (laengeUngueltig(art) || laengeUngueltig(alt) || laengeUngueltig(neu)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Benutzer benutzer = DokumentResource.benutzer(identitaet);
        repository.belegnummerAliasSetzen(art, alt, neu, benutzer.id());
        return Response.noContent().build();
    }

    @DELETE
    @Path("/{art}/{alias}")
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A11)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Belegnummer-Alias entfernen")
    @APIResponse(responseCode = "204", description = "Alias entfernt")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "404", description = "Alias nicht gefunden")
    public Response entfernen(@PathParam("art") String art, @PathParam("alias") String alias) {
        mandant.pruefen();
        String artWert = text(art);
        String aliasWert = text(alias);
        if (laengeUngueltig(artWert) || laengeUngueltig(aliasWert)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        repository.belegnummerAliasEntfernen(artWert, aliasWert);
        return Response.noContent().build();
    }

    private static String text(String wert) {
        return wert == null ? null : wert.strip();
    }

    private static boolean laengeUngueltig(String wert) {
        return wert == null || wert.isEmpty() || wert.length() > 100;
    }
}
