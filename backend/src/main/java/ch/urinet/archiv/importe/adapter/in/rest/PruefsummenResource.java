package ch.urinet.archiv.importe.adapter.in.rest;

import ch.urinet.archiv.importe.application.quelle.QuellenVerwaltung;
import ch.urinet.archiv.protokoll.application.PruefsummenProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtScope;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.Optional;

/**
 * Prüfsummen-Abfrage für Trockenläufe der Werkzeuge (Spec 09, 10.6): welche SHA-256 im Mandanten schon zu einem nicht
 * verworfenen Dokument gehören, ohne IDs (wie Spec 01, 3.4). Recht A1 wie der Upload, dazu der Scope {@code import};
 * es entsteht kein Dokument, darum kein Eintrag {@code ERFASSEN}. Ein Benutzer erfährt nur von Dokumenten, die er
 * sieht (Spec 01, 2.3, 2.21); das Import-Token (nur vom Inhaber angelegt, A14) fragt ohne Sichtfilter. Eine Abfrage mit
 * diesem Token erzeugt vor der Antwort einen Eintrag {@code PRUEFSUMMEN_ABFRAGEN} mit angefragter Anzahl,
 * Trefferzahl und IP aus {@code X-Real-Ip}.
 */
@Path("/dokumente/pruefsummen")
@Tag(name = "Quellen")
@Produces(MediaType.APPLICATION_JSON)
public class PruefsummenResource {

    private final QuellenVerwaltung verwaltung;
    private final SecurityIdentity identitaet;
    private final PruefsummenProtokoll protokoll;

    public PruefsummenResource(QuellenVerwaltung verwaltung, SecurityIdentity identitaet,
                               PruefsummenProtokoll protokoll) {
        this.verwaltung = verwaltung;
        this.identitaet = identitaet;
        this.protokoll = protokoll;
    }

    @Schema(name = "PruefsummenAnfrage")
    public record AnfrageDto(@Schema(required = true, maxItems = QuellenVerwaltung.PRUEFSUMMEN_MAX,
            description = "SHA-256 als 64 Hex-Zeichen") List<String> sha256) {
    }

    @Schema(name = "PruefsummenAntwort")
    public record AntwortDto(@Schema(required = true, description = "die schon vorhandenen Prüfsummen, sortiert")
                             List<String> vorhanden) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A1)
    @ErlaubtScope(ApiTokenScope.IMPORT)
    @RolesAllowed({"inhaber", "mitarbeiter", "geschaeftsstelle", ApiTokenScope.ROLLE_IMPORT})
    @Operation(summary = "Prüfsummen abfragen", description = "Höchstens 1'000 Prüfsummen; Antwort ohne IDs, für "
            + "Benutzer nur sichtbare Dokumente (A1, Scope import)")
    @APIResponse(responseCode = "200", content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = AntwortDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: mehr als 1'000 oder keine gültige SHA-256")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: Prüfgrenze für API-Tokens erreicht",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public AntwortDto abfragen(AnfrageDto anfrage,
                               @HeaderParam("X-Real-Ip") @Parameter(hidden = true) String ip) {
        List<String> vorhanden = verwaltung.pruefsummen(anfrage == null ? null : anfrage.sha256(), benutzer()).stream()
                .sorted().toList();
        if (identitaet.getAttribute(TokenIdentitaet.SCOPE) == ApiTokenScope.IMPORT) {
            protokoll.schreiben(identitaet.getPrincipal().getName(), IpAdresse.aus(ip),
                    anfrage.sha256().size(), vorhanden.size());
        }
        return new AntwortDto(vorhanden);
    }

    private Optional<Benutzer> benutzer() {
        if (identitaet.getAttribute(TokenIdentitaet.SCOPE) != null) {
            return Optional.empty();
        }
        return Optional.of(new Benutzer(identitaet.getPrincipal().getName(),
                Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow()));
    }
}
