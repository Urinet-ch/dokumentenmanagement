package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.adapter.in.rest.DokumentResource.DokumentDto;
import ch.urinet.archiv.dokument.application.DokumentLesen;
import ch.urinet.archiv.dokument.application.DokumentKlassifikationenPort;
import ch.urinet.archiv.dokument.application.Seite;
import ch.urinet.archiv.dokument.application.Seitenvermerke;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.application.KlassifikationVerwaltung;
import ch.urinet.archiv.ki.application.KiProbelaufPort;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungVerwalten;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Eingangskorb lesen (A5, Req 2.3, 2.24): nur sichtbare Dokumente, mitarbeiter nur selbst erfasste; die Gesamtzahl
 * zählt mit demselben Filter. Eigene Klasse, weil {@code /dokumente} als Klassenpfad der {@link DokumentResource}
 * gehört.
 */
@Path("/eingangskorb")
@Tag(name = "Dokumente")
@Produces(MediaType.APPLICATION_JSON)
public class EingangskorbResource {

    private final DokumentLesen lesen;
    private final KonfigurationLesen konfiguration;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;
    private final ObjectMapper json;
    private final DokumentKlassifikationenPort klassifikationen;
    private final KlassifikationVerwaltung klassifikationVerwaltung;
    private final Seitenvermerke seitenvermerke;
    private final KiProbelaufPort proben;
    private final KlassifizierungVerwalten klassifizierung;

    public EingangskorbResource(DokumentLesen lesen, KonfigurationLesen konfiguration, MandantAufloesung aufloesung,
                                SecurityIdentity identitaet,
                                ObjectMapper json, DokumentKlassifikationenPort klassifikationen,
                                KlassifikationVerwaltung klassifikationVerwaltung, Seitenvermerke seitenvermerke,
                                KiProbelaufPort proben, KlassifizierungVerwalten klassifizierung) {
        this.lesen = lesen;
        this.konfiguration = konfiguration;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
        this.json = json;
        this.klassifikationen = klassifikationen;
        this.klassifikationVerwaltung = klassifikationVerwaltung;
        this.seitenvermerke = seitenvermerke;
        this.proben = proben;
        this.klassifizierung = klassifizierung;
    }

    @Schema(name = "EingangskorbSeite")
    public record EingangskorbDto(@Schema(required = true) List<DokumentDto> eintraege,
                                  @Schema(required = true, description = "Zahl aller sichtbaren Einträge") long gesamt,
                                  @Schema(required = true) int seite,
                                  @Schema(required = true) int groesse,
                                  @Schema(required = true, description = "KI-Texte des Mandanten sind freigegeben")
                                  boolean kiFreigegeben) {
    }

    @GET
    @ErfordertAktion(Aktion.A5)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Eingangskorb lesen",
            description = "Dokumente in EINGANGSKORB, FEHLER und ARCHIVIERUNG_FEHLER, neueste zuerst; mitarbeiter "
                    + "sehen nur selbst erfasste (A5, Req 2.24). seite ab 0, groesse 1–100.")
    @APIResponse(responseCode = "200", description = "Eingangskorb",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = EingangskorbDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Seite oder Seitengrösse ungültig")
    public EingangskorbDto eingangskorb(@QueryParam("seite") @DefaultValue("0") int seite,
                                        @QueryParam("groesse") @DefaultValue("50") int groesse) {
        var mandant = aufloesung.pruefen();
        Benutzer benutzer = DokumentResource.benutzer(identitaet);
        Seite<Dokument> treffer = lesen.eingangskorb(benutzer, seite, groesse);
        var regeln = lesen.regeln();
        var konfigurationsstand = konfiguration.aktuell();
        List<UUID> dokumente = treffer.eintraege().stream().map(Dokument::id).toList();
        var vermerke = seitenvermerke.laden(dokumente);
        var klassifikationswerte = klassifikationen.laden(dokumente);
        var lokaleZustaende = klassifizierung.zustaende(dokumente);
        var dokumentWarnungen = lesen.warnungen(benutzer, treffer.eintraege(), klassifikationswerte, regeln);
        return new EingangskorbDto(treffer.eintraege().stream().map(d -> {
            var werte = klassifikationswerte.getOrDefault(d.id(), Map.of());
            var vorschlag = DokumentResource.lesenJson(d, d.kiVorschlag(), "ki_vorschlag", json);
            var probeFelder = vorschlag != null && vorschlag.path("probe").asBoolean()
                    ? proben.bewertbareFelder(mandant, d.id()) : null;
            return DokumentResource.dtoImEingangskorb(d, benutzer, json,
                    dokumentWarnungen.getOrDefault(d.id(), List.of()), lesen.schwelle(), werte,
                    klassifikationVerwaltung.markierteDokumentKlassifikationen(d.art(), werte,
                            d.bestaetigt() != null, konfigurationsstand),
                    vermerke.getOrDefault(d.id(), List.of()), probeFelder,
                    lokaleZustaende.get(d.id()));
        }).toList(),
                treffer.gesamt(), seite, groesse, konfigurationsstand.kiTexte().kiFreigegeben());
    }

    @POST
    @Path("/{id}/lokale-klassifizierung-zuruecksetzen")
    @ErfordertAktion(Aktion.A10)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.WIEDERHOLEN)
    @Operation(summary = "Lokale Klassifizierung zurücksetzen",
            description = "Ermöglicht mit Recht A10 einen neuen lokalen Versuch bei OHNE_ERGEBNIS, "
                    + "sofern kein Online-Vorschlag angefordert wird.")
    @APIResponse(responseCode = "204", description = "Lokale Klassifizierung zurückgesetzt")
    @APIResponse(responseCode = "403", description = "Aktion nicht erlaubt")
    @APIResponse(responseCode = "404", description = "Dokument fehlt oder hat nicht den Zustand OHNE_ERGEBNIS")
    public Response lokaleKlassifizierungZuruecksetzen(@PathParam("id") UUID dokumentId) {
        aufloesung.pruefen();
        klassifizierung.gescheiterteZuruecksetzen(dokumentId);
        return Response.noContent().build();
    }
}
