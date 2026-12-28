package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerExport;
import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.Blocking;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Path("/steuerjahre/{jahr}/export")
@Tag(name = "Steuerunterlagen")
public class SteuerExportResource {
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final SteuerExport export;
    private final SteuerExportProtokoll protokoll;

    public SteuerExportResource(MandantAufloesung mandant, SecurityIdentity identitaet, SteuerExport export,
                                SteuerExportProtokoll protokoll) {
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.export = export;
        this.protokoll = protokoll;
    }

    @GET
    @Path("/csv")
    @Produces("text/csv")
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.EXPORTIEREN, manuell = true)
    @Operation(summary = "Steuerunterlagen als CSV exportieren")
    @APIResponse(responseCode = "200", description = "Direkter CSV-Download")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Steuerjahr oder Kategorie ungültig")
    @APIResponse(responseCode = "403", description = "Steuerzugriff nicht erlaubt")
    @APIResponse(responseCode = "413", description = "Gefilterter Export enthält mehr als 5'000 Zeilen")
    public Response csv(@PathParam("jahr") int jahr, @QueryParam("kategorie") String kategorie,
                        @Parameter(description = "Vom Reverse Proxy gesetzte IP-Adresse der Anfrage")
                        @HeaderParam("X-Real-Ip") String ip) {
        return antwort(jahr, kategorie, false, ip);
    }

    @GET
    @Path("/xlsx")
    @Produces("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    @Blocking
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.EXPORTIEREN, manuell = true)
    @Operation(summary = "Steuerunterlagen als XLSX exportieren")
    @APIResponse(responseCode = "200", description = "Direkter XLSX-Download")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Steuerjahr oder Kategorie ungültig")
    @APIResponse(responseCode = "403", description = "Steuerzugriff nicht erlaubt")
    @APIResponse(responseCode = "413", description = "Gefilterter Export enthält mehr als 5'000 Zeilen")
    public Response xlsx(@PathParam("jahr") int jahr, @QueryParam("kategorie") String kategorie,
                         @Parameter(description = "Vom Reverse Proxy gesetzte IP-Adresse der Anfrage")
                         @HeaderParam("X-Real-Ip") String ip) {
        return antwort(jahr, kategorie, true, ip);
    }

    private Response antwort(int jahr, String kategorie, boolean xlsx, String ipHeader) {
        mandant.pruefen();
        UUID id = UUID.randomUUID();
        String benutzer = identitaet.getPrincipal().getName();
        Optional<String> rolle = Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name);
        Optional<IpAdresse> ip = IpAdresse.aus(ipHeader);
        protokoll.schreiben(id, jahr, benutzer, rolle, ip, "GESTARTET");
        List<SteuerExportZeile> zeilen;
        try {
            zeilen = export.laden(jahr, kategorie);
        } catch (RuntimeException e) {
            fehlgeschlagen(id, jahr, benutzer, rolle, ip, e);
            throw e;
        }
        StreamingOutput strom = ziel -> {
            try {
                if (xlsx) {
                    SteuerTabellen.xlsx(ziel, zeilen);
                } else {
                    SteuerTabellen.csv(ziel, zeilen);
                }
                protokoll.schreiben(id, jahr, benutzer, rolle, ip, "ABGESCHLOSSEN");
            } catch (IOException | RuntimeException e) {
                fehlgeschlagen(id, jahr, benutzer, rolle, ip, e);
                throw e;
            }
        };
        String endung = xlsx ? "xlsx" : "csv";
        String typ = xlsx ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                : "text/csv; charset=UTF-8";
        return Response.ok(strom).type(typ)
                .header("Content-Disposition", "attachment; filename=\"steuerunterlagen-" + jahr + "." + endung + "\"")
                .header("Cache-Control", "no-store").build();
    }

    private void fehlgeschlagen(UUID id, int jahr, String benutzer, Optional<String> rolle,
                               Optional<IpAdresse> ip, Exception fehler) {
        try {
            protokoll.schreiben(id, jahr, benutzer, rolle, ip, "FEHLGESCHLAGEN");
        } catch (RuntimeException protokollfehler) {
            protokollfehler.addSuppressed(fehler);
            throw protokollfehler;
        }
    }
}
