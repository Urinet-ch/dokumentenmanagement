package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen.Angaben;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen.VersionierteMarkierung;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.ParameterIn;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Path("/dokumente")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Steuerunterlagen")
@RolesAllowed("inhaber")
@Transactional
public class SteuerMarkierungResource {

    private static final int BEGRUENDUNG_MAX = 1000;

    private final SteuerMarkierungen steuerMarkierungen;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final ZugriffProtokoll protokoll;
    private final HttpServerRequest anfrage;
    private final ObjectMapper mapper;

    public SteuerMarkierungResource(SteuerMarkierungen steuerMarkierungen, MandantAufloesung mandant,
                                    SecurityIdentity identitaet, ZugriffProtokoll protokoll, HttpServerRequest anfrage,
                                    ObjectMapper mapper) {
        this.steuerMarkierungen = steuerMarkierungen;
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.protokoll = protokoll;
        this.anfrage = anfrage;
        this.mapper = mapper;
    }

    @Schema(name = "SteuerMarkierungAngaben", description = "Vollständiger Stand für Anlegen oder Ändern. "
            + "Manuelle Beträge, Teilbeträge und Korrekturen benötigen eine Begründung; Status wird separat bestätigt "
            + "oder abgelehnt.")
    public record AngabenDto(
            @Schema(required = true, minimum = "1", maximum = "9999") Integer steuerjahr,
            @Schema(required = true, minLength = 1, maxLength = 100) String kategorieCode,
            @Schema(required = true, description = "NUMERIC(12,2), nie als Gleitkommazahl") BigDecimal betrag,
            @Schema(required = true, pattern = "^[A-Z]{3}$") String waehrung,
            @Schema(required = true, enumeration = {"DOKUMENT", "MANUELL"}) String betragQuelle,
            @Schema(required = true) Boolean teilbetrag,
            @Schema(nullable = true, maxLength = BEGRUENDUNG_MAX) String begruendung) {

        Angaben angaben() {
            if (steuerjahr == null || kategorieCode == null || kategorieCode.isBlank() || betrag == null
                    || waehrung == null || betragQuelle == null || teilbetrag == null) {
                throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
            }
            if (kategorieCode.length() > 100 || begruendung != null && begruendung.codePointCount(0, begruendung.length())
                    > BEGRUENDUNG_MAX) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            SteuerBetragQuelle quelle;
            try {
                quelle = SteuerBetragQuelle.valueOf(betragQuelle);
            } catch (IllegalArgumentException e) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            return new Angaben(steuerjahr, kategorieCode.strip(), betrag, waehrung, quelle, teilbetrag,
                    begruendung);
        }
    }

    @Schema(name = "SteuerMarkierung")
    public record MarkierungDto(String id, String dokumentId, int version, int steuerjahr, String kategorieCode,
                                String kategorieName, String bereich, String status, String statusVorher,
                                BigDecimal betrag, String waehrung, String betragQuelle, boolean teilbetrag,
                                String begruendung, String konfigurationsversion, String geaendertVon,
                                Instant zeitUtc) {

        static MarkierungDto aus(SteuerMarkierung m) {
            return new MarkierungDto(m.id().toString(), m.dokumentId().toString(), m.version(), m.steuerjahr(),
                    m.kategorie().code(), m.kategorie().name(), m.kategorie().bereich().name(), m.status().name(),
                    m.statusVorher() == null ? null : m.statusVorher().name(), m.betrag(), m.waehrung(),
                    m.betragQuelle().name(), m.teilbetrag(), m.begruendung(), m.kategorie().konfigurationsversion(),
                    m.geaendertVon(), m.zeitUtc());
        }
    }

    @Schema(name = "SteuerMarkierungMehrfachAendern")
    public record MehrfachAendernDto(
            @Schema(required = true, minItems = 1, maxItems = 100) List<VersionDto> markierungen,
            @Schema(nullable = true, minimum = "1", maximum = "9999") Integer steuerjahr,
            @Schema(nullable = true, minLength = 1, maxLength = 100) String kategorieCode,
            @Schema(required = true, minLength = 1, maxLength = BEGRUENDUNG_MAX) String begruendung) {

        List<VersionierteMarkierung> versionierteMarkierungen() {
            if (markierungen == null) {
                throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
            }
            return markierungen.stream().map(eintrag -> {
                if (eintrag == null || eintrag.markierungId() == null) {
                    throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
                }
                return new VersionierteMarkierung(eintrag.markierungId(), Versionskopf.version(eintrag.etag()));
            }).toList();
        }
    }

    @Schema(name = "SteuerMarkierungVersion")
    public record VersionDto(
            @Schema(required = true, format = "uuid") UUID markierungId,
            @Schema(required = true, description = "Starkes ETag des aktuellen Stands") String etag) {
    }

    @GET
    @Path("/{id}/steuer-markierungen")
    @ErfordertAktion(value = Aktion.A32, zusaetzlich = Aktion.A2)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @Operation(summary = "Steuermarkierungen eines archivierten Dokuments lesen")
    @APIResponse(responseCode = "200", description = "Aktuelle Markierungsstände")
    @APIResponse(responseCode = "404", description = "Dokument nicht gefunden")
    public List<MarkierungDto> fuerDokument(@PathParam("id") UUID dokumentId) {
        mandant.pruefen();
        return steuerMarkierungen.fuerDokument(dokumentId).stream().map(MarkierungDto::aus).toList();
    }

    @POST
    @Path("/{id}/steuer-markierungen")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_ANLEGEN, manuell = true)
    @Operation(summary = "Steuermarkierung als Vorschlag anlegen",
            description = "Manuell angelegte Markierungen beginnen immer mit VORGESCHLAGEN. Im Eingangskorb kann "
                    + "ein unvollständiger KI-Vorschlag korrigiert werden; manuelle Beträge benötigen eine Begründung.")
    @Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = false,
            description = "UUID je logischem Versuch; bei Wiederholung unverändert senden",
            schema = @Schema(format = "uuid"))
    @APIResponse(responseCode = "201", description = "Vorschlag angelegt",
            headers = @Header(name = "ETag", description = "Version für If-Match"),
            content = @Content(schema = @Schema(implementation = MarkierungDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT: Steuerfunktion nicht freigeschaltet")
    @APIResponse(responseCode = "404", description = "Dokument nicht gefunden")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: Dokument nicht archiviert oder "
            + "Schlüssel mit anderem Anfrageinhalt")
    @APIResponse(responseCode = "422", description = "Kategorie oder manuelle Begründung ungültig")
    public Response anlegen(@PathParam("id") UUID dokumentId, AngabenDto dto,
                            @HeaderParam("Idempotency-Key") String idempotencyKey) {
        mandant.pruefen();
        if (dto == null) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        UUID schluessel = idempotenzSchluessel(idempotencyKey);
        SteuerMarkierung markierung = schluessel == null
                ? steuerMarkierungen.anlegen(dokumentId, dto.angaben(), benutzer())
                : steuerMarkierungen.anlegen(dokumentId, dto.angaben(), benutzer(), schluessel,
                        serialisieren(dokumentId, dto));
        protokollieren(ProtokollAktion.STEUER_MARKIERUNG_ANLEGEN, markierung);
        return antwort(Response.status(Response.Status.CREATED), markierung);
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

    private byte[] serialisieren(UUID dokumentId, AngabenDto angaben) {
        try {
            return mapper.writeValueAsBytes(new AnlegeAnfrage(dokumentId, angaben));
        } catch (JacksonException e) {
            throw new IllegalStateException("Steuermarkierungsanfrage nicht serialisiert", e);
        }
    }

    private record AnlegeAnfrage(UUID dokumentId, AngabenDto angaben) {
    }

    @GET
    @Path("/{id}/steuer-markierungen/{markierungId}")
    @ErfordertAktion(value = Aktion.A32, zusaetzlich = Aktion.A2)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @Operation(summary = "Aktuelle Steuermarkierung lesen")
    @APIResponse(responseCode = "200", description = "Aktueller Stand",
            headers = @Header(name = "ETag", description = "Version für If-Match"),
            content = @Content(schema = @Schema(implementation = MarkierungDto.class)))
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    public Response aktuell(@PathParam("id") UUID dokumentId, @PathParam("markierungId") UUID markierungId) {
        mandant.pruefen();
        return antwort(Response.ok(), steuerMarkierungen.aktuell(dokumentId, markierungId));
    }

    @GET
    @Path("/{id}/steuer-markierungen/{markierungId}/historie")
    @ErfordertAktion(value = Aktion.A32, zusaetzlich = Aktion.A2)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @Operation(summary = "Append-only-Historie einer Steuermarkierung lesen")
    @APIResponse(responseCode = "200", description = "Versionen in aufsteigender Reihenfolge")
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    public List<MarkierungDto> historie(@PathParam("id") UUID dokumentId,
                                        @PathParam("markierungId") UUID markierungId) {
        mandant.pruefen();
        return steuerMarkierungen.historie(dokumentId, markierungId).stream().map(MarkierungDto::aus).toList();
    }

    @PATCH
    @Path("/{id}/steuer-markierungen/{markierungId}")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_AENDERN, manuell = true)
    @Operation(summary = "Steuermarkierung ändern",
            description = "Erfordert ein starkes If-Match-ETag. Änderungen an bestätigten oder abgelehnten "
            + "Markierungen erzeugen einen neuen VORGESCHLAGEN-Stand. Jede Korrektur benötigt eine "
            + "Begründung.")
    @APIResponse(responseCode = "200", description = "Neuer Vorschlag",
            headers = @Header(name = "ETag", description = "Neue Version"),
            content = @Content(schema = @Schema(implementation = MarkierungDto.class)))
    @APIResponse(responseCode = "400", description = "Anfrage ungültig")
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    @APIResponse(responseCode = "422", description = "Kategorie oder Korrekturbegründung ungültig")
    public Response aendern(@PathParam("id") UUID dokumentId, @PathParam("markierungId") UUID markierungId,
                            @Parameter(in = ParameterIn.HEADER, required = true, description = "Starkes ETag des "
                                    + "aktuellen Stands")
                            @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch, AngabenDto dto) {
        mandant.pruefen();
        if (dto == null) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        SteuerMarkierung neu = steuerMarkierungen.aendern(dokumentId, markierungId, Versionskopf.version(ifMatch),
                dto.angaben(), benutzer());
        protokollieren(ProtokollAktion.STEUER_MARKIERUNG_AENDERN, neu);
        return antwort(Response.ok(), neu);
    }

    @PATCH
    @Path("/{id}/steuer-markierungen/mehrfach")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_AENDERN, manuell = true)
    @Operation(summary = "Gemeinsame Steuerfelder mehrerer Markierungen atomar ändern",
            description = "Jede Markierung nennt ihre aktuelle ETag-Version. Ein ungültiger Wert oder ein Konflikt "
                    + "bricht die ganze Transaktion ab; jeder neue Stand bleibt als Vorschlag historisiert.")
    @APIResponse(responseCode = "200", description = "Neue Stände aller geänderten Markierungen")
    @APIResponse(responseCode = "400", description = "Anfrage oder ETag ungültig")
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    @APIResponse(responseCode = "422", description = "Pflichtfeld oder Kategorie ungültig")
    public List<MarkierungDto> gemeinsamAendern(@PathParam("id") UUID dokumentId, MehrfachAendernDto dto) {
        mandant.pruefen();
        if (dto == null) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        List<SteuerMarkierung> geaendert = steuerMarkierungen.gemeinsamAendern(dokumentId,
                dto.versionierteMarkierungen(), dto.steuerjahr(), dto.kategorieCode(), dto.begruendung(), benutzer());
        geaendert.forEach(m -> protokollieren(ProtokollAktion.STEUER_MARKIERUNG_AENDERN, m));
        return geaendert.stream().map(MarkierungDto::aus).toList();
    }

    @POST
    @Path("/{id}/steuer-markierungen/{markierungId}/bestaetigen")
    @ErfordertAktion(value = Aktion.A31, zusaetzlich = Aktion.A7)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_BESTAETIGEN, manuell = true)
    @Operation(summary = "Steuermarkierung ausdrücklich bestätigen")
    @APIResponse(responseCode = "200", description = "Bestätigt",
            headers = @Header(name = "ETag", description = "Neue Version"),
            content = @Content(schema = @Schema(implementation = MarkierungDto.class)))
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response bestaetigen(@PathParam("id") UUID dokumentId, @PathParam("markierungId") UUID markierungId,
                                @Parameter(in = ParameterIn.HEADER, required = true, description = "Starkes ETag des "
                                        + "aktuellen Stands")
                                @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        mandant.pruefen();
        SteuerMarkierung neu = steuerMarkierungen.bestaetigen(dokumentId, markierungId,
                Versionskopf.version(ifMatch), benutzer());
        protokollieren(ProtokollAktion.STEUER_MARKIERUNG_BESTAETIGEN, neu);
        return antwort(Response.ok(), neu);
    }

    @POST
    @Path("/{id}/steuer-markierungen/{markierungId}/ablehnen")
    @ErfordertAktion(value = Aktion.A31, zusaetzlich = Aktion.A7)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_ABLEHNEN, manuell = true)
    @Operation(summary = "Steuermarkierung ablehnen")
    @APIResponse(responseCode = "200", description = "Abgelehnt",
            headers = @Header(name = "ETag", description = "Neue Version"),
            content = @Content(schema = @Schema(implementation = MarkierungDto.class)))
    @APIResponse(responseCode = "404", description = "Markierung nicht gefunden")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response ablehnen(@PathParam("id") UUID dokumentId, @PathParam("markierungId") UUID markierungId,
                             @Parameter(in = ParameterIn.HEADER, required = true, description = "Starkes ETag des "
                                     + "aktuellen Stands")
                             @HeaderParam(HttpHeaders.IF_MATCH) String ifMatch) {
        mandant.pruefen();
        SteuerMarkierung neu = steuerMarkierungen.ablehnen(dokumentId, markierungId,
                Versionskopf.version(ifMatch), benutzer());
        protokollieren(ProtokollAktion.STEUER_MARKIERUNG_ABLEHNEN, neu);
        return antwort(Response.ok(), neu);
    }

    private String benutzer() {
        return identitaet.getPrincipal().getName();
    }

    private void protokollieren(ProtokollAktion aktion, SteuerMarkierung markierung) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer()),
                Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name), aktion,
                Optional.of(markierung.dokumentId()), IpAdresse.aus(anfrage.getHeader("X-Real-Ip")),
                ProtokollDetails.steuerMarkierung(markierung.id())));
    }

    private static Response antwort(Response.ResponseBuilder builder, SteuerMarkierung markierung) {
        return builder.tag(new EntityTag(Integer.toString(markierung.version())))
                .entity(MarkierungDto.aus(markierung)).build();
    }
}
