package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerMappeVerwaltung;
import ch.urinet.archiv.steuer.application.SteuerMappeProtokoll;
import ch.urinet.archiv.steuer.domain.SteuerMappe;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Path("/steuerjahre/{jahr}/mappen")
@Tag(name = "Steuerunterlagen")
@Produces(MediaType.APPLICATION_JSON)
public class SteuerMappeResource {
    private final SteuerMappeVerwaltung verwaltung;
    private final AblagePort ablage;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;
    private final SteuerMappeProtokoll protokoll;

    public SteuerMappeResource(SteuerMappeVerwaltung verwaltung, AblagePort ablage, MandantAufloesung aufloesung,
                               SecurityIdentity identitaet, SteuerMappeProtokoll protokoll) {
        this.verwaltung = verwaltung;
        this.ablage = ablage;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
        this.protokoll = protokoll;
    }

    @POST
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Transactional
    @Protokolliert(aktion = ProtokollAktion.EXPORTIEREN, manuell = true)
    @Operation(summary = "PDF-Steuermappe anfordern")
    @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER,
            required = false, description = "UUID je logischem Versuch; bei Wiederholung unverändert senden",
            schema = @Schema(format = "uuid"))
    @APIResponse(responseCode = "202", description = "Asynchroner Mappe-Auftrag eingereiht")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: bereits eine offene Mappe "
            + "für dieses Jahr oder Schlüssel mit anderem Anfrageinhalt")
    public Response anfordern(@PathParam("jahr") int jahr,
                              @HeaderParam("Idempotency-Key") String idempotencyKey,
                              @HeaderParam("X-Real-Ip") @Parameter(hidden = true) String ip) {
        aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        UUID schluessel = idempotenzSchluessel(idempotencyKey);
        byte[] anfrage = Integer.toString(jahr).getBytes(StandardCharsets.UTF_8);
        SteuerMappe mappe = schluessel == null ? verwaltung.anfordern(benutzer, jahr)
                : verwaltung.anfordern(benutzer, jahr, schluessel, anfrage);
        protokoll.schreiben(benutzer, jahr, mappe.id(), ProtokollAktion.EXPORTIEREN, "ANGEFORDERT",
                List.of(), IpAdresse.aus(ip));
        return Response.status(Response.Status.ACCEPTED).entity(dto(mappe)).build();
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

    @GET
    @Path("/{id}")
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Status der PDF-Steuermappe abfragen")
    @APIResponse(responseCode = "200", description = "Auftragsstatus und Fortschritt")
    @APIResponse(responseCode = "403", description = "Rolle nicht berechtigt")
    @APIResponse(responseCode = "404", description = "Mappe nicht gefunden oder nicht sichtbar")
    public Response status(@PathParam("jahr") int jahr, @PathParam("id") String id) {
        aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        verwaltung.rollePruefen(benutzer);
        SteuerMappe mappe = verwaltung.status(benutzer, jahr, uuid(id));
        return Response.ok(dto(mappe)).header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @GET
    @Path("/{id}/download")
    @Produces("application/pdf")
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Transactional
    @Protokolliert(aktion = ProtokollAktion.HERUNTERLADEN, manuell = true)
    @Operation(summary = "PDF-Steuermappe herunterladen")
    @APIResponse(responseCode = "200", description = "PDF-Datei, nicht zwischenspeichern")
    @APIResponse(responseCode = "403", description = "Rolle nicht berechtigt")
    @APIResponse(responseCode = "404", description = "Mappe nicht gefunden, nicht sichtbar oder abgelaufen")
    public Response herunterladen(@PathParam("jahr") int jahr, @PathParam("id") String id,
                                  @HeaderParam("X-Real-Ip") @Parameter(hidden = true) String ip) {
        MandantCode mandant = aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        verwaltung.rollePruefen(benutzer);
        UUID mappeId = uuid(id);
        SteuerMappeVerwaltung.Download download = verwaltung.download(benutzer, jahr, mappeId);
        protokoll.schreiben(benutzer, jahr, mappeId, ProtokollAktion.HERUNTERLADEN, "DOWNLOAD",
                download.quellen(), IpAdresse.aus(ip));
        StreamingOutput strom = ziel -> {
            Kopie kopie = ablage.steuerMappeKopieren(mandant, download.schluessel(), download.versionId(), ziel);
            if (!kopie.sha256().equals(download.sha256()) || kopie.groesse() != download.groesse()) {
                throw new IOException("Prüfsumme der PDF-Mappe stimmt nicht");
            }
        };
        String dateiname = "steuer-mappe-" + jahr + "-" + mappeId + ".pdf";
        return Response.ok(strom).type("application/pdf")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + dateiname + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    static SteuerMappeDto dto(SteuerMappe mappe) {
        Clock uhr = Clock.systemUTC();
        return new SteuerMappeDto(mappe.id(), mappe.steuerjahr(), mappe.status(uhr.instant()).name(),
                mappe.erstellt().orElseThrow(), mappe.fertig().orElse(null), mappe.gueltigBis().orElse(null),
                mappe.fortschrittDokumente(), mappe.anzahlDokumente(), mappe.seiten(),
                mappe.groesse().orElse(null), mappe.fehlermeldung().orElse(null));
    }

    private Benutzer benutzer() {
        return new Benutzer(identitaet.getPrincipal().getName(),
                Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow());
    }

    static UUID uuid(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    public record SteuerMappeDto(UUID id, int steuerjahr, String status, Instant erstellt, Instant fertig,
                                 Instant gueltigBis, int fortschrittDokumente, int anzahlDokumente, int seiten,
                                 Long groesse, String fehlermeldung) {
    }
}
