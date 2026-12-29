package ch.urinet.archiv.export.adapter.in.rest;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.export.application.ExportVerwaltung;
import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.Clock;
import java.time.Instant;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Jahresexport für Inhaber und Treuhänder (Spec 02, Req 7.1–7.5; design.md «Jahresexport»). Die Rechtematrix
 * (Spec 01, Req 2.6) hat für den Export keine Zeile: Die Endpunkte sind darum für alle Archiv-Rollen erklärt
 * ({@link AlleArchivRollen}, Mandant und Rolle prüft der Filter), und {@link ExportVerwaltung} lässt nur
 * {@code inhaber} und {@code treuhaender} zu, sonst 403 mit Eintrag {@code VERWEIGERT}. Die Download-Adresse ist ein
 * Zugangsschlüssel für 24 Stunden: Antworten mit Adresse werden nicht zwischengespeichert.
 */
@Path("/exporte")
@Tag(name = "Exporte")
@Produces(MediaType.APPLICATION_JSON)
public class ExportResource {

    private final ExportVerwaltung verwaltung;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;
    private final AblagePort ablage;
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Clock uhr = Clock.systemUTC();

    public ExportResource(ExportVerwaltung verwaltung, MandantAufloesung aufloesung, SecurityIdentity identitaet,
                          AblagePort ablage) {
        this.verwaltung = verwaltung;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
        this.ablage = ablage;
    }

    @Schema(name = "ExportAnfrage")
    public record ExportAnfrageDto(@Schema(required = true, minimum = "1900", maximum = "2999",
            description = "Geschäftsjahr, bezeichnet nach dem Kalenderjahr seines Endes") Integer geschaeftsjahr) {
    }

    @Schema(name = "Export", description = "Jahresexport; status ABGELAUFEN heisst fertig, aber der Download-Link "
            + "(24 Stunden ab Fertigstellung) gilt nicht mehr")
    public record ExportDto(
            @Schema(required = true) UUID id,
            @Schema(required = true) int geschaeftsjahr,
            @Schema(required = true, enumeration = {"OFFEN", "FERTIG", "ABGELAUFEN", "FEHLER"}) String status,
            @Schema(required = true) Instant erstellt,
            @Schema(nullable = true) Instant fertig,
            @Schema(nullable = true, description = "Ende der Gültigkeit des Download-Links") Instant gueltigBis,
            @Schema(nullable = true, description = "Zahl der Belege (Dokumente)") Integer anzahl,
            @Schema(nullable = true, description = "Grösse des ZIP in Byte") Long groesse,
            @Schema(nullable = true, description = "SHA-256 des ZIP (hex)") String sha256,
            @Schema(nullable = true, description = "Download-Adresse des ZIP, nur bei einem fertigen, nicht "
                    + "abgelaufenen Export") String url,
            @Schema(nullable = true, description = "nur bei FEHLER: Fehler-ID des letzten Fehlversuchs, im Log des "
                    + "Archivs nachzuschlagen (keine Werte); fehlt bei älteren Fehlern") UUID fehlerId,
            @Schema(nullable = true, enumeration = {"VERWAIST", "ZEITGRENZE", "FEHLGESCHLAGEN"},
                    description = "nur bei FEHLER: VERWAIST = der Export wurde unterbrochen (z. B. Neustart des "
                            + "Archivs), ZEITGRENZE = er dauerte zu lange, FEHLGESCHLAGEN = anderer Fehler; fehlt bei "
                            + "älteren Fehlern") String fehlerArt) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Jahresexport anfordern",
            description = "Nur inhaber und treuhaender (Req 7.1, 7.5), sonst 403 NICHT_ERLAUBT ohne Auftrag. Reiht den "
                    + "Auftrag EXPORT_JAHR ein und protokolliert EXPORTIEREN. Ungültiges Geschäftsjahr → 400; läuft "
                    + "im Mandanten schon ein Export → 409 STATUS_KONFLIKT.")
    @RequestBody(required = true, content = @Content(schema = @Schema(implementation = ExportAnfrageDto.class)))
    @APIResponse(responseCode = "202", description = "Export angelegt und eingereiht",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = ExportDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: Export läuft bereits")
    public Response anfordern(String body) {
        aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        // erst das Recht, dann der Body: ohne Recht immer 403 mit VERWEIGERT, nie 400 (Req 7.5, 10.7)
        verwaltung.pruefen(benutzer);
        Export export = verwaltung.anfordern(benutzer, geschaeftsjahr(body));
        return Response.status(Response.Status.ACCEPTED).entity(dto(export, null)).build();
    }

    @GET
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Jahresexporte", description = "Die neuesten 20, neueste zuerst, ohne Download-Adresse. Nur "
            + "inhaber und treuhaender, sonst 403 NICHT_ERLAUBT.")
    public List<ExportDto> liste() {
        aufloesung.pruefen();
        return verwaltung.liste(benutzer()).stream().map(e -> dto(e, null)).toList();
    }

    @GET
    @Path("/{id}")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Jahresexport abrufen",
            description = "Bei einem fertigen Export mit der vorsignierten Adresse des ZIP, gültig bis 24 Stunden nach "
                    + "der Fertigstellung (Req 7.2); jede ausgegebene Adresse protokolliert HERUNTERLADEN. Nur "
                    + "inhaber und treuhaender, sonst 403 NICHT_ERLAUBT; unbekannt oder nicht sichtbar → 404 NICHT_GEFUNDEN.")
    @APIResponse(responseCode = "200", description = "Export, bei FERTIG mit Adresse; nicht zwischenspeichern",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = ExportDto.class)))
    public Response abrufen(@PathParam("id") String id) {
        MandantCode mandant = aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        // erst das Recht, dann die ID: ohne Recht immer 403 mit VERWEIGERT, nie 404 (Req 7.5, 10.7)
        verwaltung.pruefen(benutzer);
        UUID exportId = id(id);
        ExportVerwaltung.Abruf abruf = verwaltung.abrufen(benutzer, mandant, exportId);
        String url = abruf.apiDownload() ? "/api/v1/exporte/" + exportId + "/datei"
                : abruf.adresse().map(a -> a.url().toString()).orElse(null);
        return Response.ok(dto(abruf.export(), url)).header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @GET
    @Path("/{id}/datei")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Produces("application/zip")
    @Operation(summary = "Jahresexport herunterladen",
            description = "Liefert das ZIP nur nach erneuter Prüfung der Berechtigung und der aktuellen Jahresfreigabe. "
                    + "Rollen ohne Exportrecht erhalten 403; widerrufene, nicht sichtbare, fehlende oder abgelaufene Exporte 404.")
    @APIResponse(responseCode = "200", description = "ZIP des Jahresexports",
            content = @Content(mediaType = "application/zip",
                    schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "403", description = "Rolle ohne Exportrecht")
    @APIResponse(responseCode = "404", description = "Export fehlt, ist abgelaufen oder nicht sichtbar")
    public Response datei(@PathParam("id") String id) {
        MandantCode mandant = aufloesung.pruefen();
        Benutzer benutzer = benutzer();
        verwaltung.pruefen(benutzer);
        UUID exportId = id(id);
        Export export = verwaltung.dateiAbrufen(benutzer, mandant, exportId);
        String schluessel = export.schluessel().orElseThrow();
        String version = export.versionId().orElseThrow();
        String sha256 = export.sha256().orElseThrow();
        long groesse = export.groesse().orElseThrow();
        StreamingOutput inhalt = ziel -> {
            Kopie kopie = ablage.exportKopieren(mandant, schluessel, version, ziel);
            if (!kopie.sha256().equals(sha256) || kopie.groesse() != groesse) {
                throw new IOException("Prüfsumme des Jahresexports stimmt nicht");
            }
        };
        String dateiname = "jahresexport-" + mandant.wert() + "-" + export.geschaeftsjahr() + ".zip";
        return Response.ok(inhalt, "application/zip")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + dateiname + "\"")
                .header(HttpHeaders.CONTENT_LENGTH, groesse)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .build();
    }

    /** {@code {"geschaeftsjahr": <ganze Zahl>}}; alles andere ergibt 400 {@code ANFRAGE_UNGUELTIG}. */
    static Integer geschaeftsjahr(String body) {
        try {
            JsonNode wurzel = body == null || body.isBlank() ? null : JSON.readTree(body);
            JsonNode jahr = wurzel == null || !wurzel.isObject() ? null : wurzel.get("geschaeftsjahr");
            if (jahr == null || !jahr.isIntegralNumber() || !jahr.canConvertToInt()) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            return jahr.intValue();
        } catch (JsonProcessingException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private ExportDto dto(Export e, String url) {
        String status = e.status() == ExportStatus.FERTIG && !e.herunterladbar(uhr.instant()) ? "ABGELAUFEN"
                : e.status().name();
        return new ExportDto(e.id(), e.geschaeftsjahr(), status, e.erstellt(), e.fertig().orElse(null),
                e.gueltigBis().orElse(null), e.anzahl().orElse(null), e.groesse().orElse(null),
                e.sha256().orElse(null), url, e.fehlerId().orElse(null),
                e.fehlerart().map(Enum::name).orElse(null));
    }

    /** Der ZugangFilter hat Rolle und Benutzer-ID schon geprüft (sonst 403). */
    private Benutzer benutzer() {
        return new Benutzer(identitaet.getPrincipal().getName(),
                Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow());
    }

    private static UUID id(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }
}
