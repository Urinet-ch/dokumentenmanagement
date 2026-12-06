package ch.urinet.archiv.startseite.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.startseite.application.StartseiteLesen;
import ch.urinet.archiv.startseite.application.StartseiteSpeichern;
import ch.urinet.archiv.startseite.application.StartseiteZuruecksetzen;
import ch.urinet.archiv.startseite.domain.ElementZustand;
import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

@Path("/ich/startseite")
@Tag(name = "Mein Konto")
@Produces(MediaType.APPLICATION_JSON)
public class StartseiteResource {

    @Schema(name = "StartseitenElementId", enumeration = {
            "eingangskorb", "erfassen", "suche", "chat", "trennblaetter", "stapel", "kontakte", "wissen",
            "wissen-entwuerfe", "importe", "steuer", "vollstaendigkeit", "jahresexport",
            "verwaltung-einstellungen", "verwaltung-benutzer", "verwaltung-dokumentarten", "verwaltung-protokoll",
            "chat-auswertung", "verwaltung-api-tokens", "quellen"
    })
    public enum StartseitenElementId {
        EINGANGSKORB("eingangskorb"),
        ERFASSEN("erfassen"),
        SUCHE("suche"),
        CHAT("chat"),
        TRENNBLAETTER("trennblaetter"),
        STAPEL("stapel"),
        KONTAKTE("kontakte"),
        WISSEN("wissen"),
        WISSEN_ENTWUERFE("wissen-entwuerfe"),
        IMPORTE("importe"),
        STEUER("steuer"),
        VOLLSTAENDIGKEIT("vollstaendigkeit"),
        JAHRESEXPORT("jahresexport"),
        VERWALTUNG_EINSTELLUNGEN("verwaltung-einstellungen"),
        VERWALTUNG_BENUTZER("verwaltung-benutzer"),
        VERWALTUNG_DOKUMENTARTEN("verwaltung-dokumentarten"),
        VERWALTUNG_PROTOKOLL("verwaltung-protokoll"),
        CHAT_AUSWERTUNG("chat-auswertung"),
        VERWALTUNG_API_TOKENS("verwaltung-api-tokens"),
        QUELLEN("quellen");

        private final String id;

        StartseitenElementId(String id) {
            this.id = id;
        }

        @JsonValue
        public String id() {
            return id;
        }

        @JsonCreator
        public static StartseitenElementId ausId(String id) {
            return Arrays.stream(values()).filter(element -> element.id.equals(id)).findFirst().orElse(null);
        }

        StartseitenElement fachwert() {
            return StartseitenElement.ausId(id).orElseThrow(() -> new IllegalStateException("Katalog inkonsistent"));
        }

        static StartseitenElementId aus(StartseitenElement element) {
            return ausId(element.id());
        }
    }

    @Schema(name = "StartseitenZustand", enumeration = {"FAVORIT", "AUSGEBLENDET"})
    public enum ZustandDto {
        FAVORIT,
        AUSGEBLENDET;

        ElementZustand fachwert() {
            return ElementZustand.valueOf(name());
        }
    }

    @Schema(name = "StartseitenElement")
    public record ElementDto(@Schema(required = true) StartseitenElementId id,
                             @Schema(required = true) ZustandDto zustand,
                             @Schema(nullable = true, description = "Position nur für Favoriten") Integer position) {
    }

    @Schema(name = "StartseiteAenderung")
    public record AenderungDto(@Schema(required = true, type = SchemaType.ARRAY, maxItems = 20)
                               List<ElementDto> elemente) {
    }

    @Schema(name = "StartseitenKatalogelement")
    public record KatalogelementDto(@Schema(required = true) StartseitenElementId id,
                                    @Schema(required = true) LocalDate eingefuehrt) {
    }

    @Schema(name = "Startseite")
    public record StartseiteDto(@Schema(required = true) boolean angepasst,
                                @Schema(required = true, nullable = true) Instant geaendertAm,
                                @Schema(required = true) List<ElementDto> elemente,
                                @Schema(required = true) List<KatalogelementDto> katalog) {
    }

    private static final String CACHE_CONTROL = "no-store";
    private static final String ALLE_ROLLEN = "inhaber, mitarbeiter, treuhaender und geschaeftsstelle";

    private final StartseiteLesen lesen;
    private final StartseiteSpeichern speichern;
    private final StartseiteZuruecksetzen zuruecksetzen;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;

    public StartseiteResource(StartseiteLesen lesen, StartseiteSpeichern speichern,
                              StartseiteZuruecksetzen zuruecksetzen, MandantAufloesung mandant,
                              SecurityIdentity identitaet) {
        this.lesen = lesen;
        this.speichern = speichern;
        this.zuruecksetzen = zuruecksetzen;
        this.mandant = mandant;
        this.identitaet = identitaet;
    }

    @GET
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Persönliche Startseite lesen")
    @APIResponse(responseCode = "200", description = "Sichtbare Anpassung und Element-Katalog",
            headers = @Header(name = "ETag", description = "Starke Anpassungsversion; ohne Anpassung \"0\""),
            content = @Content(schema = @Schema(implementation = StartseiteDto.class)))
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "MANDANT_FEHLT oder NICHT_ERLAUBT")
    public Response lesen() {
        StartseiteLesen.Ergebnis ergebnis = lesen.lesen(benutzer(), mandant.pruefen());
        return privat(Response.ok(dto(ergebnis))).tag(new EntityTag(Integer.toString(ergebnis.version()))).build();
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Persönliche Startseite speichern",
            description = "Ersetzt den sichtbaren Zustand; SICHTBAR wird durch Weglassen ausgedrückt.")
    @APIResponse(responseCode = "200", description = "Gespeicherte Startseite",
            headers = @Header(name = "ETag", description = "Neue starke Anpassungsversion"),
            content = @Content(schema = @Schema(implementation = StartseiteDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "MANDANT_FEHLT oder NICHT_ERLAUBT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response speichern(@HeaderParam("If-Match") @Parameter(required = true) String ifMatch,
                              AenderungDto aenderung) {
        List<Startseitenanpassung.ElementStatus> elemente = elemente(aenderung);
        StartseiteLesen.Ergebnis ergebnis = speichern.speichern(benutzer(), mandant.pruefen(),
                Versionskopf.version(ifMatch), elemente);
        return privat(Response.ok(dto(ergebnis))).tag(new EntityTag(Integer.toString(ergebnis.version()))).build();
    }

    @DELETE
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Persönliche Startseite auf Standard zurücksetzen")
    @APIResponse(responseCode = "204", description = "Anpassung und Elementzustände gelöscht")
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "MANDANT_FEHLT oder NICHT_ERLAUBT")
    @APIResponse(responseCode = "412", description = "VERSION_KONFLIKT")
    @APIResponse(responseCode = "428", description = "VERSION_FEHLT")
    public Response zuruecksetzen(@HeaderParam("If-Match") @Parameter(required = true) String ifMatch) {
        mandant.pruefen();
        zuruecksetzen.zuruecksetzen(benutzer(), Versionskopf.version(ifMatch));
        return privat(Response.noContent()).build();
    }

    private static List<Startseitenanpassung.ElementStatus> elemente(AenderungDto aenderung) {
        if (aenderung == null || aenderung.elemente() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        try {
            return aenderung.elemente().stream().map(element -> {
                if (element == null || element.id() == null || element.zustand() == null) {
                    throw new IllegalArgumentException("Unvollständiges Startseitenelement");
                }
                return new Startseitenanpassung.ElementStatus(element.id().fachwert(), element.zustand().fachwert(),
                        element.position());
            }).toList();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private static StartseiteDto dto(StartseiteLesen.Ergebnis ergebnis) {
        List<ElementDto> elemente = ergebnis.elemente().stream()
                .map(element -> new ElementDto(StartseitenElementId.aus(element.element()),
                        ZustandDto.valueOf(element.zustand().name()), element.position()))
                .toList();
        List<KatalogelementDto> katalog = ergebnis.katalog().stream()
                .map(element -> new KatalogelementDto(StartseitenElementId.aus(element.id()), element.eingefuehrt()))
                .toList();
        return new StartseiteDto(ergebnis.angepasst(), ergebnis.geaendertAm(), elemente, katalog);
    }

    private Benutzer benutzer() {
        String id = identitaet.getPrincipal().getName();
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow();
        return new Benutzer(id, rolle);
    }

    private static Response.ResponseBuilder privat(Response.ResponseBuilder antwort) {
        return antwort.header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL);
    }
}
