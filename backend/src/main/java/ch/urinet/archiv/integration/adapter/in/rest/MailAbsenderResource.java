package ch.urinet.archiv.integration.adapter.in.rest;

import ch.urinet.archiv.integration.application.mail.MailAbsenderVerwaltung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;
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
import java.util.Optional;

@Path("/einstellungen/mail-absender")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@Tag(name = "Einstellungen")
public class MailAbsenderResource {
    private static final String REAL_IP = "X-Real-Ip";

    private final MailAbsenderVerwaltung verwaltung;
    private final MandantAufloesung mandant;
    private final ZugriffProtokoll protokoll;
    private final SecurityIdentity identitaet;
    private final Instance<HttpServerRequest> anfrage;

    public MailAbsenderResource(MailAbsenderVerwaltung verwaltung, MandantAufloesung mandant,
                               ZugriffProtokoll protokoll, SecurityIdentity identitaet,
                               Instance<HttpServerRequest> anfrage) {
        this.verwaltung = verwaltung;
        this.mandant = mandant;
        this.protokoll = protokoll;
        this.identitaet = identitaet;
        this.anfrage = anfrage;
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
    @Transactional
    @Protokolliert(aktion = ProtokollAktion.KONFIGURATION_AENDERN, manuell = true)
    @Operation(summary = "Absender zulassen")
    @RequestBody(description = "Vollständige Absenderadresse", required = true,
            content = @Content(schema = @Schema(implementation = Adresse.class)))
    @APIResponse(responseCode = "204", description = "Absender zugelassen")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "422", description = "Adresse ungültig oder nicht zulassbar")
    public Response hinzufuegen(Adresse eingabe) {
        protokollieren(verwaltung.hinzufuegen(mandant.pruefen(), eingabe == null ? null : eingabe.adresse()));
        return Response.noContent().build();
    }

    @DELETE
    @RolesAllowed("inhaber")
    @ErfordertAktion(Aktion.A20)
    @Transactional
    @Protokolliert(aktion = ProtokollAktion.KONFIGURATION_AENDERN, manuell = true)
    @Operation(summary = "Absender entfernen")
    @RequestBody(description = "Vollständige Absenderadresse", required = true,
            content = @Content(schema = @Schema(implementation = Adresse.class)))
    @APIResponse(responseCode = "204", description = "Absender entfernt")
    @APIResponse(responseCode = "422", description = "Adresse ungültig")
    public Response entfernen(Adresse eingabe) {
        protokollieren(verwaltung.entfernen(mandant.pruefen(), eingabe == null ? null : eingabe.adresse()));
        return Response.noContent().build();
    }

    private void protokollieren(MailAbsenderVerwaltung.Aenderung aenderung) {
        if (aenderung.vorher() == aenderung.nachher()) {
            return;
        }
        var details = new ProtokollDetails("mail.absender.anzahl: " + aenderung.vorher()
                + " -> " + aenderung.nachher(), null, null);
        protokoll.schreiben(new ZugriffEintrag(Optional.of(identitaet.getPrincipal().getName()),
                Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name),
                ProtokollAktion.KONFIGURATION_AENDERN, Optional.empty(), ip(), details));
    }

    private Optional<IpAdresse> ip() {
        if (!anfrage.isResolvable()) {
            return Optional.empty();
        }
        try {
            return IpAdresse.aus(anfrage.get().getHeader(REAL_IP));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
