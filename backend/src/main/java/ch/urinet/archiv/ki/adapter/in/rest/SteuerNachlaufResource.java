package ch.urinet.archiv.ki.adapter.in.rest;

import ch.urinet.archiv.ki.application.SteuerNachlaufPort;
import ch.urinet.archiv.ki.application.SteuerNachlaufBudget;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.NichtDokumentbezogen;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.domain.SteuerBetragQuelle;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.application.SteuerKiNachlaufHandler;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import jakarta.annotation.security.RolesAllowed;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.math.BigDecimal;

/** Explizite Auswahl archivierter Dokumente für OD-9 B; nur ein Vorschlagsauftrag wird eingereiht. */
@Path("/steuer-nachlaeufe")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class SteuerNachlaufResource {

    private static final int MAX_DOKUMENTE = 19;

    private final SteuerNachlaufPort nachlauf;
    private final SteuerNachlaufBudget budget;
    private final AuftragService auftraege;
    private final MandantAufloesung mandant;
    private final SteuerVorschlagAblage ablage;
    private final SteuerMarkierungen markierungen;
    private final ZugriffProtokoll protokoll;
    private final SecurityIdentity identitaet;
    private final HttpServerRequest http;

    public SteuerNachlaufResource(SteuerNachlaufPort nachlauf, SteuerNachlaufBudget budget,
                                  AuftragService auftraege, MandantAufloesung mandant, SteuerVorschlagAblage ablage,
                                  SteuerMarkierungen markierungen, ZugriffProtokoll protokoll,
                                  SecurityIdentity identitaet, HttpServerRequest http) {
        this.nachlauf = nachlauf;
        this.budget = budget;
        this.auftraege = auftraege;
        this.mandant = mandant;
        this.ablage = ablage;
        this.markierungen = markierungen;
        this.protokoll = protokoll;
        this.identitaet = identitaet;
        this.http = http;
    }

    public record Anfrage(List<UUID> dokumente) {
    }

    public record Antwort(List<Long> auftraege) {
    }

    public record FortschrittAntwort(long auftragId, String status, int abgeschlossen, int gesamt,
                                     boolean fortsetzbar) {
    }

    public record Korrektur(Integer steuerjahr, String kategorieCode, BigDecimal betrag, String waehrung,
                            String begruendung) {
    }

    public record KorrekturAntwort(UUID markierungId) {
    }

    @GET
    @Path("/dokumente/{id}/vorschlaege")
    @Transactional
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @APIResponse(responseCode = "200", description = "Unvollständige Nachlaufvorschläge")
    @APIResponse(responseCode = "404", description = "Archiviertes Dokument nicht gefunden")
    public List<SteuerNachlaufPort.UnvollstaendigesErgebnis> vorschlaege(
            @jakarta.ws.rs.PathParam("id") UUID dokumentId) {
        mandant.pruefen();
        if (!ablage.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        if (dokumentId == null || nachlauf.archivierteDokumenteLaden(Set.of(dokumentId)).isEmpty()) {
            throw new NotFoundException();
        }
        return nachlauf.unvollstaendigeLaden(dokumentId);
    }

    @POST
    @Path("/dokumente/{id}/vorschlaege/{auftragId}/{position}/korrigieren")
    @Transactional
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_ANLEGEN, manuell = true)
    @APIResponse(responseCode = "201", description = "Unbestätigte Markierung aus der Korrektur angelegt",
            content = @Content(schema = @Schema(implementation = KorrekturAntwort.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "Steuerfunktion nicht freigeschaltet oder Recht fehlt")
    @APIResponse(responseCode = "404", description = "Nachlaufvorschlag nicht gefunden")
    @APIResponse(responseCode = "409", description = "Nachlaufvorschlag bereits korrigiert")
    @APIResponse(responseCode = "422", description = "Pflichtfeld oder Korrektur ungültig")
    public Response korrigieren(@jakarta.ws.rs.PathParam("id") UUID dokumentId,
                               @jakarta.ws.rs.PathParam("auftragId") long auftragId,
                               @jakarta.ws.rs.PathParam("position") int position, Korrektur korrektur) {
        mandant.pruefen();
        if (korrektur == null || korrektur.steuerjahr() == null || korrektur.kategorieCode() == null
                || korrektur.kategorieCode().isBlank() || korrektur.kategorieCode().length() > 100
                || korrektur.betrag() == null || korrektur.waehrung() == null
                || korrektur.begruendung() == null || korrektur.begruendung().isBlank()) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        switch (nachlauf.vorschlagVerriegeln(auftragId, dokumentId, position)) {
            case FEHLT -> throw new NotFoundException();
            case BEARBEITET -> throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
            case OFFEN -> { }
        }
        String benutzer = identitaet.getPrincipal().getName();
        var markierung = markierungen.anlegen(dokumentId, new SteuerMarkierungen.Angaben(korrektur.steuerjahr(),
                korrektur.kategorieCode().strip(), korrektur.betrag(), korrektur.waehrung(),
                SteuerBetragQuelle.MANUELL, false, korrektur.begruendung()), benutzer);
        nachlauf.korrekturSpeichern(auftragId, dokumentId, position, markierung.id());
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer),
                Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name),
                ProtokollAktion.STEUER_MARKIERUNG_ANLEGEN, Optional.of(dokumentId),
                IpAdresse.aus(http.getHeader("X-Real-Ip")), ProtokollDetails.steuerMarkierung(markierung.id())));
        return Response.status(Response.Status.CREATED).entity(new KorrekturAntwort(markierung.id())).build();
    }

    @POST
    @Transactional
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.STEUER_NACHLAUF_STARTEN)
    @APIResponse(responseCode = "202", description = "Nachlaufauftrag angenommen",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = Antwort.class)))
    @APIResponse(responseCode = "400", description = "Anfrage ungültig")
    @APIResponse(responseCode = "403", description = "Steuerfunktion nicht freigeschaltet")
    @APIResponse(responseCode = "404", description = "Dokument nicht gefunden")
    @APIResponse(responseCode = "409", description = "Steuer-Nachlauf bereits aktiv")
    @APIResponse(responseCode = "429", description = "Steuer-Nachlaufbudget erschöpft")
    public Response starten(Anfrage anfrage) {
        if (anfrage == null || anfrage.dokumente() == null || anfrage.dokumente().isEmpty()
                || anfrage.dokumente().size() > MAX_DOKUMENTE
                || anfrage.dokumente().stream().anyMatch(java.util.Objects::isNull)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        LinkedHashSet<UUID> ids = new LinkedHashSet<>(anfrage.dokumente());
        if (ids.size() != anfrage.dokumente().size()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        var archivierte = nachlauf.archivierteDokumenteLaden(ids);
        Set<UUID> geladeneIds = archivierte.stream()
                .map(SteuerNachlaufPort.ArchivierterBeleg::id)
                .collect(java.util.stream.Collectors.toSet());
        if (archivierte.size() != ids.size() || !geladeneIds.equals(ids)) {
            throw new NotFoundException();
        }
        if (!ablage.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        if (!budget.darfFortsetzen()) {
            throw new FachFehler(Fehlercode.BUDGET);
        }
        if (auftraege.offen(SteuerKiNachlaufHandler.TYP, Optional.empty(), true).isPresent()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        Map<String, Object> nutzlast = new java.util.LinkedHashMap<>();
        int nummer = 1;
        for (UUID id : ids) {
            nutzlast.put("dokument" + nummer++, id);
        }
        long auftragId = auftraege.einreihen(SteuerKiNachlaufHandler.TYP, new Nutzlast(nutzlast));
        return Response.accepted(new Antwort(List.of(auftragId))).build();
    }

    @GET
    @Path("/{auftragId}")
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @APIResponse(responseCode = "200", description = "Nachlaufstatus ohne Dokumentinhalte")
    @APIResponse(responseCode = "404", description = "Nachlauf nicht gefunden")
    public FortschrittAntwort fortschritt(@jakarta.ws.rs.PathParam("auftragId") long auftragId) {
        return nachlauf.fortschritt(auftragId, mandant.pruefen())
                .map(stand -> new FortschrittAntwort(auftragId, stand.status(), stand.abgeschlossen(),
                        stand.gesamt(), stand.fortsetzbar()))
                .orElseThrow(NotFoundException::new);
    }

    @POST
    @Path("/{auftragId}/fortsetzen")
    @Consumes(MediaType.WILDCARD)
    @Transactional
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = Aktion.A6)
    @NichtDokumentbezogen
    @Protokolliert(aktion = ProtokollAktion.STEUER_NACHLAUF_FORTSETZEN)
    @APIResponse(responseCode = "202", description = "Budget-Nachlauf wird fortgesetzt")
    @APIResponse(responseCode = "403", description = "Steuerfunktion nicht freigeschaltet")
    @APIResponse(responseCode = "404", description = "Nachlauf nicht gefunden")
    @APIResponse(responseCode = "409", description = "Nachlauf ist nicht wegen Budget erschöpft oder läuft bereits")
    @APIResponse(responseCode = "429", description = "Monatsbudget ist weiterhin erschöpft")
    public Response fortsetzen(@jakarta.ws.rs.PathParam("auftragId") long auftragId) {
        if (auftragId < 1) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        var mandantCode = mandant.pruefen();
        if (!nachlauf.fortschritt(auftragId, mandantCode).isPresent()) {
            throw new NotFoundException();
        }
        if (!ablage.steuerfunktionAktiv()) {
            throw new FachFehler(Fehlercode.NICHT_ERLAUBT);
        }
        if (!budget.darfFortsetzen()) {
            throw new FachFehler(Fehlercode.BUDGET);
        }
        if (auftraege.offen(SteuerKiNachlaufHandler.TYP, Optional.empty(), true).isPresent()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        if (!nachlauf.wiederaufnehmen(auftragId, mandantCode)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        return Response.accepted().build();
    }
}
