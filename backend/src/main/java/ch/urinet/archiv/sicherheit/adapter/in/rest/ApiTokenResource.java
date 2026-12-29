package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * API-Tokens des eigenen Mandanten verwalten (A14, nur {@code inhaber}; Req 2.5, 2.20). Der Mandant kommt nur aus der
 * Anmeldung. Das Token steht einzig in der Antwort auf {@code POST} und wird danach nirgends mehr ausgegeben.
 * {@code lesen}, {@code generator} und {@code klassifizieren} verlangen die ausdrückliche Bestätigung des Umfangs.
 */
@Path("/api-tokens")
@Tag(name = "API-Tokens")
@Produces(MediaType.APPLICATION_JSON)
public class ApiTokenResource {

    private final ApiTokenVerwaltung verwaltung;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;
    private final BenutzerVerzeichnisPflege benutzerVerzeichnis;
    private final ApiTokenPasskeyPruefung passkey;

    public ApiTokenResource(ApiTokenVerwaltung verwaltung, MandantAufloesung aufloesung, SecurityIdentity identitaet,
                            BenutzerVerzeichnisPflege benutzerVerzeichnis, ApiTokenPasskeyPruefung passkey) {
        this.verwaltung = verwaltung;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
        this.benutzerVerzeichnis = benutzerVerzeichnis;
        this.passkey = passkey;
    }

    @Schema(name = "ApiTokenNeu")
    public record ApiTokenNeuDto(
            @Schema(required = true, maxLength = 100, description = "Bezeichnung, z. B. «Rechnungsgenerator»") String name,
            @Schema(required = true, enumeration = {"generator", "import", "lesen", "klassifizieren"}) String scope,
            @Schema(format = "date", nullable = true, description = "Gültig bis einschliesslich dieses Tages; "
                    + "`lesen` und `klassifizieren` Pflicht und höchstens ein Jahr, `generator` optional und höchstens "
                    + "fünf Jahre voraus")
            LocalDate gueltigBis,
            @Schema(description = "Ausdrückliche Bestätigung des Umfangs; Pflicht für `lesen`, `generator` und "
                    + "`klassifizieren`")
            Boolean umfangBestaetigt) {
    }

    @Schema(name = "ApiTokenAblauf")
    public record ApiTokenAblaufDto(
            @Schema(required = true, format = "date", description = "Gültig bis einschliesslich dieses Tages")
            LocalDate gueltigBis) {
    }

    @Schema(name = "ApiToken")
    public record ApiTokenDto(String id, String name, @Schema(enumeration = {"generator", "import", "webseite-lesen",
            "webseite-erfassung", "lesen", "klassifizieren"}) String scope,
            boolean aktiv, Instant erstellt, @Schema(nullable = true) Instant zuletzt,
            @Schema(nullable = true) String webseite, @Schema(nullable = true) String hoechsteStufe,
            @Schema(nullable = true) Instant gueltigBis, boolean absenderPruefen, @Schema(nullable = true) String halter) {

        static ApiTokenDto aus(ApiClient client, String halter) {
            return new ApiTokenDto(client.id(), client.name(), client.scope().code(), client.aktiv(),
                    client.erstellt(), client.zuletzt().orElse(null), client.webseite().orElse(null),
                    client.hoechsteStufe().orElse(null), client.gueltigBis().orElse(null), client.absenderPruefen(),
                    halter);
        }
    }

    @Schema(name = "ApiTokenErstellt")
    public record ApiTokenErstelltDto(String id, String name,
            @Schema(enumeration = {"generator", "import", "lesen", "klassifizieren"}) String scope, Instant erstellt,
            @Schema(nullable = true) Instant gueltigBis,
            @Schema(description = "Das Token `ua_<id>_<geheimnis>`; wird nur dieses eine Mal ausgegeben.") String token) {
    }

    @GET
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Operation(summary = "API-Tokens des Mandanten auflisten (ohne Geheimnis)")
    public List<ApiTokenDto> liste() {
        MandantCode mandant = mandant();
        List<ApiClient> clients = verwaltung.liste(mandant);
        Set<String> halter = clients.stream().flatMap(client -> client.halter().stream()).collect(Collectors.toSet());
        Map<String, String> namen = benutzerVerzeichnis.anzeigenamen(mandant, halter);
        return clients.stream().map(client -> ApiTokenDto.aus(client, client.halter()
                        .map(kennung -> {
                            String name = namen.get(kennung);
                            return name == null || name.isBlank() ? kennung : name;
                        })
                        .orElse(null)))
                .toList();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Operation(summary = "API-Token anlegen", description = "Das Token steht nur in dieser Antwort. Scopes `lesen`, "
            + "`generator` und `klassifizieren` verlangen `umfangBestaetigt`.")
    @APIResponse(responseCode = "201", description = "Angelegt",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = ApiTokenErstelltDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "422", description = "PFLICHTFELD_FEHLT")
    public Response erstellen(ApiTokenNeuDto neu) {
        MandantCode mandant = mandant();
        passkey.pruefen();
        Optional<ApiTokenScope> scope = Optional.ofNullable(neu).map(ApiTokenNeuDto::scope)
                .flatMap(ApiTokenScope::ausCode);
        boolean ablaufPflicht = scope.filter(s -> s == ApiTokenScope.LESEN
                || s == ApiTokenScope.KLASSIFIZIEREN).isPresent();
        if (scope.filter(s -> s == ApiTokenScope.LESEN || s == ApiTokenScope.GENERATOR
                || s == ApiTokenScope.KLASSIFIZIEREN).isPresent()
                && !Boolean.TRUE.equals(neu.umfangBestaetigt())) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (ablaufPflicht && neu.gueltigBis() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        String benutzer = identitaet.getPrincipal().getName();
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant.wert(), neu == null ? null : neu.name(),
                neu == null ? null : neu.scope(), Optional.ofNullable(neu == null ? null : neu.gueltigBis()),
                Optional.of(benutzer), scope.filter(ApiTokenScope.LESEN::equals).isPresent()
                        ? Optional.of(benutzer) : Optional.empty());
        ApiClient client = erstellt.client();
        return Response.status(Response.Status.CREATED)
                .header("Cache-Control", "no-store")
                .entity(new ApiTokenErstelltDto(client.id(), client.name(), client.scope().code(), client.erstellt(),
                        client.gueltigBis().orElse(null), erstellt.token().text()))
                .build();
    }

    @PUT
    @Path("/{tokenId}/gueltig-bis")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Ablaufdatum eines API-Tokens setzen")
    @APIResponse(responseCode = "204", description = "Ablaufdatum gesetzt")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    @APIResponse(responseCode = "409", description = "API_TOKEN_ABGELAUFEN")
    @APIResponse(responseCode = "422", description = "PFLICHTFELD_FEHLT")
    public void gueltigBisSetzen(
            @PathParam("tokenId") @Parameter(description = "ID des API-Tokens") String tokenId,
            @RequestBody(description = "Neues Ablaufdatum, gültig bis einschliesslich dieses Tages")
            ApiTokenAblaufDto ablauf) {
        MandantCode mandant = mandant();
        passkey.pruefen();
        if (ablauf == null || ablauf.gueltigBis() == null) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        verwaltung.gueltigBisSetzen(mandant, tokenId, ablauf.gueltigBis(),
                Optional.of(identitaet.getPrincipal().getName()));
    }

    @DELETE
    @Path("/{tokenId}/gueltig-bis")
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Ablaufdatum eines API-Tokens entfernen")
    @APIResponse(responseCode = "204", description = "Ablaufdatum entfernt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    @APIResponse(responseCode = "409", description = "API_TOKEN_ABGELAUFEN")
    public void gueltigBisEntfernen(
            @PathParam("tokenId") @Parameter(description = "ID des API-Tokens") String tokenId) {
        MandantCode mandant = mandant();
        passkey.pruefen();
        verwaltung.gueltigBisEntfernen(mandant, tokenId, Optional.of(identitaet.getPrincipal().getName()));
    }

    @DELETE
    @Path("/{tokenId}")
    @ErfordertAktion(Aktion.A14)
    @RolesAllowed("inhaber")
    @Operation(summary = "API-Token widerrufen", description = "Wirkt sofort; fremde oder unbekannte IDs → 404.")
    @APIResponse(responseCode = "204", description = "Widerrufen")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    public void widerrufen(@PathParam("tokenId") @Parameter(description = "ID des API-Tokens") String tokenId) {
        verwaltung.widerrufen(mandant(), tokenId, Optional.of(identitaet.getPrincipal().getName()));
    }

    private MandantCode mandant() {
        return aufloesung.pruefen();
    }
}
