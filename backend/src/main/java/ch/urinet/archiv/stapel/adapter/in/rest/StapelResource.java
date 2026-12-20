package ch.urinet.archiv.stapel.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.stapel.application.StapelWeb;
import ch.urinet.archiv.stapel.application.StapelWebSpeicher;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import io.quarkus.security.identity.SecurityIdentity;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stapelprotokoll, Seitenvorschau und Aktionen (Spec 09, Req 3.9, 5.7, 15.2). */
@Path("/stapel")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Stapel")
public class StapelResource {

    private static final String VORSCHAU = "image/png";
    private static final List<String> STATUS = List.of(
            "EMPFANGEN", "ANALYSIERT", "GETRENNT", "ANGEHALTEN", "ABGESCHLOSSEN", "VERWORFEN");

    private final StapelWeb stapel;
    private final SecurityIdentity identitaet;
    private final ZugriffProtokoll protokoll;
    private final HttpServerRequest anfrage;

    public StapelResource(StapelWeb stapel, SecurityIdentity identitaet, ZugriffProtokoll protokoll,
                          HttpServerRequest anfrage) {
        this.stapel = stapel;
        this.identitaet = identitaet;
        this.protokoll = protokoll;
        this.anfrage = anfrage;
    }

    @Schema(name = "StapelZusammenfassung")
    public record ZusammenfassungDto(UUID id, String profil, String status, Instant empfangen, String sha256,
                                    long groesse, Integer seiten, Integer inhalt, Integer trenn, Integer ordner,
                                    Integer leer, Integer dokumente, Boolean bilanzOk) {
        static ZusammenfassungDto aus(StapelWebSpeicher.Zusammenfassung wert) {
            return new ZusammenfassungDto(wert.id(), wert.profil(), wert.status(), wert.empfangen(), wert.sha256(),
                    wert.groesse(), wert.seiten(), wert.inhalt(), wert.trenn(), wert.ordner(), wert.leer(),
                    wert.dokumente(), wert.bilanzOk());
        }
    }

    @Schema(name = "StapelProtokoll")
    public record ProtokollDto(ZusammenfassungDto stapel, List<SeiteDto> seiten, List<DokumentDto> dokumente,
                               List<MeldungDto> meldungen) {
        static ProtokollDto aus(StapelWebSpeicher.Protokoll wert) {
            return new ProtokollDto(ZusammenfassungDto.aus(wert.stapel()),
                    wert.seiten().stream().map(SeiteDto::aus).toList(),
                    wert.dokumente().stream().map(DokumentDto::aus).toList(),
                    wert.meldungen().stream().map(MeldungDto::aus).toList());
        }
    }

    @Schema(name = "StapelSeite")
    public record SeiteDto(int nummer, String typ, boolean knappLeer, UUID dokumentId, Integer seiteImDokument) {
        static SeiteDto aus(StapelWebSpeicher.Seite wert) {
            return new SeiteDto(wert.nummer(), wert.typ(), wert.knappLeer(), wert.dokumentId(),
                    wert.seiteImDokument());
        }
    }

    @Schema(name = "StapelDokument")
    public record DokumentDto(UUID id, int von, int bis) {
        static DokumentDto aus(StapelWebSpeicher.Dokument wert) {
            return new DokumentDto(wert.id(), wert.von(), wert.bis());
        }
    }

    @Schema(name = "StapelMeldung")
    public record MeldungDto(String code, Integer seite) {
        static MeldungDto aus(StapelWebSpeicher.Meldung wert) {
            return new MeldungDto(wert.code(), wert.seite());
        }
    }

    @GET
    @ErfordertAktion(Aktion.A25)
    @RolesAllowed({"inhaber", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Stapel nach Status auflisten", description = "Erfordert Recht A25.")
    @APIResponse(responseCode = "200", description = "Stapel des angemeldeten Mandanten",
            content = @Content(schema = @Schema(implementation = ZusammenfassungDto.class, type = SchemaType.ARRAY)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: unbekannter Status")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Recht A25 fehlt")
    public List<ZusammenfassungDto> listen(@QueryParam("status") String status) {
        Optional<String> filter = Optional.ofNullable(status);
        filter.ifPresent(wert -> {
            if (!STATUS.contains(wert)) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
        });
        return stapel.listen(filter, benutzer()).stream().map(ZusammenfassungDto::aus).toList();
    }

    @GET
    @Path("/{id}")
    @ErfordertAktion(Aktion.A25)
    @RolesAllowed({"inhaber", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Stapelprotokoll mit Seiten und Dokumentverweisen",
            description = "Dokument-IDs erscheinen nur, wenn der Benutzer das Dokument sehen darf (A25).")
    @APIResponse(responseCode = "200", description = "Stapelprotokoll",
            content = @Content(schema = @Schema(implementation = ProtokollDto.class)))
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Recht A25 fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN: Stapel nicht vorhanden")
    public ProtokollDto lesen(@PathParam("id") UUID id) {
        return stapel.lesen(id, benutzer()).map(ProtokollDto::aus)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    @GET
    @Path("/{id}/seiten/{nummer}/vorschau")
    @Produces(VORSCHAU)
    @ErfordertAktion(Aktion.A25)
    @RolesAllowed({"inhaber", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN, manuell = true)
    @Operation(summary = "Eine Originalseite als PNG mit 72 dpi anzeigen", description = "Erfordert Recht A25.")
    @APIResponse(responseCode = "200", description = "PNG-Seitenvorschau",
            content = @Content(mediaType = VORSCHAU, schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Recht A25 fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN: Stapel oder Seite nicht vorhanden")
    public Response vorschau(@PathParam("id") UUID id, @PathParam("nummer") int nummer) throws IOException {
        Benutzer benutzer = benutzer();
        StapelWeb.Seitenvorschau vorschau;
        try {
            vorschau = stapel.vorschau(id, nummer, benutzer)
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Seitenvorschau wurde unterbrochen", e);
        }
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(() -> protokoll.schreiben(
                new ZugriffEintrag(Optional.of(benutzer.id()), Optional.of(benutzer.rolle().name()),
                ProtokollAktion.ANZEIGEN, Optional.ofNullable(vorschau.dokumentId()),
                IpAdresse.aus(anfrage.getHeader("X-Real-Ip")),
                ProtokollDetails.stapel(id))));
        return Response.ok(vorschau.bild(), VORSCHAU).header("Cache-Control", "no-store").build();
    }

    @POST
    @Path("/{id}/neu-analysieren")
    @ErfordertAktion(Aktion.A26)
    @RolesAllowed({"inhaber", "geschaeftsstelle"})
    @Operation(summary = "Angehaltenen Stapel erneut analysieren", description = "Erfordert Recht A26.")
    @APIResponse(responseCode = "202", description = "Analyseauftrag eingereiht")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Recht A26 fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN: Stapel nicht vorhanden")
    @APIResponse(responseCode = "409", description = "STAPEL_STATUS: Stapel ist nicht angehalten")
    public Response neuAnalysieren(@PathParam("id") UUID id) {
        stapel.aktion(id, StapelWebSpeicher.AuftragAktion.NEU_ANALYSIEREN);
        return Response.accepted().build();
    }

    @POST
    @Path("/{id}/als-ein-dokument")
    @ErfordertAktion(Aktion.A26)
    @RolesAllowed({"inhaber", "geschaeftsstelle"})
    @Operation(summary = "Angehaltenen Stapel als ein Dokument übernehmen", description = "Erfordert Recht A26.")
    @APIResponse(responseCode = "202", description = "Übernahmeauftrag eingereiht")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Recht A26 fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN: Stapel nicht vorhanden")
    @APIResponse(responseCode = "409", description = "STAPEL_STATUS: Stapel ist nicht angehalten")
    public Response alsEinDokument(@PathParam("id") UUID id) {
        stapel.aktion(id, StapelWebSpeicher.AuftragAktion.ALS_EIN_DOKUMENT);
        return Response.accepted().build();
    }

    private Benutzer benutzer() {
        String id = identitaet.getPrincipal().getName();
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles())
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_ERLAUBT));
        return new Benutzer(id, rolle);
    }
}
