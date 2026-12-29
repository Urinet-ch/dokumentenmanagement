package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.application.DublettenEntscheidung;
import ch.urinet.archiv.dokument.application.DublettenRepository;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dokument;
import ch.urinet.archiv.dokument.application.DublettenRepository.Dublette;
import ch.urinet.archiv.dokument.domain.DubletteAktion;
import ch.urinet.archiv.dokument.domain.DubletteStufe;
import ch.urinet.archiv.dokument.domain.DublettenVorschlag;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Sichtbare Dublettentreffer und deren menschliche Entscheidung (Spec 09, Requirement 11). */
@Path("/dubletten")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Dokumente")
@RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
@Transactional
public class DublettenResource {

    private static final String UNSICHTBAR = "Dublette eines Dokuments, das du nicht sehen darfst";

    private final DublettenEntscheidung entscheidung;
    private final DublettenRepository dubletten;
    private final Berechtigung berechtigung;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;

    public DublettenResource(DublettenEntscheidung entscheidung, DublettenRepository dubletten,
                             Berechtigung berechtigung, MandantAufloesung mandant,
                             SecurityIdentity identitaet) {
        this.entscheidung = entscheidung;
        this.dubletten = dubletten;
        this.berechtigung = berechtigung;
        this.mandant = mandant;
        this.identitaet = identitaet;
    }

    @Schema(name = "DubletteAntwort")
    public record DubletteDto(UUID id, UUID dokumentId, UUID kandidatId, UUID entscheidDokumentId,
                              UUID entscheidKandidatId, DubletteStufe stufe, String regel,
                              DubletteAktion vorschlag, String hinweis) {
    }

    @Schema(name = "DubletteEntscheid")
    public record EntscheidDto(@Schema(required = true) DubletteAktion aktion,
                               @Schema(maxLength = 1000) String grund) {
    }

    @GET
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @AlleArchivRollen
    @Operation(summary = "Offene Dubletten eines sichtbaren Dokuments lesen",
            description = "Unsichtbare Gegenstücke werden ohne ID als allgemeiner Hinweis gemeldet (Spec 09, Req 11.4).")
    @APIResponse(responseCode = "200", description = "Sichtbare Dublettentreffer")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Dokument-ID fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    public List<DubletteDto> offene(@QueryParam("dokumentId") UUID dokumentId) {
        mandant.pruefen();
        Benutzer benutzer = DokumentResource.benutzer(identitaet);
        if (dokumentId == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        berechtigung.dokumentAktion(benutzer, Aktion.A5, dokumentId);
        List<Dublette> offene = entscheidung.offeneFuerDokument(dokumentId);
        Set<UUID> paarIds = new HashSet<>();
        offene.forEach(d -> {
            paarIds.add(d.dokumentId());
            paarIds.add(d.kandidatId());
        });
        Set<UUID> sichtbar = entscheidung.sichtbareIds(paarIds, benutzer);
        Set<UUID> kandidaten = new HashSet<>();
        Set<UUID> dokumenteLaden = new HashSet<>();
        offene.stream().filter(d -> sichtbar.contains(d.dokumentId()) && sichtbar.contains(d.kandidatId()))
                .forEach(d -> {
                    dokumenteLaden.add(d.dokumentId());
                    kandidaten.add(d.kandidatId());
                });
        Map<UUID, UUID> hauptfassungen = dubletten.hauptfassungsIds(kandidaten);
        dokumenteLaden.addAll(kandidaten);
        dokumenteLaden.addAll(hauptfassungen.values());
        Map<UUID, Dokument> dokumente = dubletten.dokumente(dokumenteLaden);
        return offene.stream().map(d -> dto(d, dokumentId, sichtbar, dokumente, hauptfassungen)).toList();
    }

    @GET
    @Path("/beziehungen")
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @AlleArchivRollen
    @Operation(summary = "Sichtbare Fassungen und Anhänge eines Dokuments lesen")
    @APIResponse(responseCode = "200", description = "Sichtbare Dokumentbeziehungen")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Dokument-ID fehlt")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    public List<DublettenRepository.Beziehung> beziehungen(@QueryParam("dokumentId") UUID dokumentId) {
        mandant.pruefen();
        if (dokumentId == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Benutzer benutzer = DokumentResource.benutzer(identitaet);
        berechtigung.dokumentAktion(benutzer, Aktion.A5, dokumentId);
        List<DublettenRepository.Beziehung> beziehungen = dubletten.beziehungen(dokumentId);
        Set<UUID> dokumentIds = new HashSet<>();
        beziehungen.forEach(b -> {
            dokumentIds.add(b.vonId());
            dokumentIds.add(b.zuId());
        });
        Set<UUID> sichtbareIds = entscheidung.sichtbareIds(dokumentIds, benutzer);
        List<DublettenRepository.Beziehung> sichtbar = beziehungen.stream()
                .filter(b -> sichtbareIds.contains(b.vonId()) && sichtbareIds.contains(b.zuId()))
                .toList();
        return erreichbareBeziehungen(dokumentId, sichtbar);
    }

    static List<DublettenRepository.Beziehung> erreichbareBeziehungen(
            UUID dokumentId, List<DublettenRepository.Beziehung> sichtbar) {
        Set<UUID> erreicht = new HashSet<>();
        erreicht.add(dokumentId);
        boolean erweitert;
        do {
            erweitert = false;
            for (DublettenRepository.Beziehung beziehung : sichtbar) {
                if (erreicht.contains(beziehung.vonId()) || erreicht.contains(beziehung.zuId())) {
                    erweitert |= erreicht.add(beziehung.vonId());
                    erweitert |= erreicht.add(beziehung.zuId());
                }
            }
        } while (erweitert);
        return sichtbar.stream().filter(b -> erreicht.contains(b.vonId()) && erreicht.contains(b.zuId())).toList();
    }

    @POST
    @Path("/{id}/entscheiden")
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @AlleArchivRollen
    @Consumes(MediaType.APPLICATION_JSON)
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Fachliche Dublette entscheiden",
            description = "A7 für Verknüpfung, Wechsel oder «kein Duplikat»; A9 für Verwerfen. Verknüpfungen "
                    + "erzeugen eine append-only Dokumentbeziehung und Metadatenversion (Spec 09, Req 11.6, 11.7).")
    @APIResponse(responseCode = "204", description = "Entscheid gespeichert")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "404", description = "NICHT_GEFUNDEN")
    @APIResponse(responseCode = "409", description = "Dublette bereits entschieden")
    public Response entscheiden(@PathParam("id") UUID id, EntscheidDto angaben) {
        mandant.pruefen();
        if (angaben == null || angaben.aktion() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Benutzer benutzer = DokumentResource.benutzer(identitaet);
        Dublette dublette = dubletten.dublette(id).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (!entscheidung.sichtbar(dublette.dokumentId(), benutzer)
                || !entscheidung.sichtbar(dublette.kandidatId(), benutzer)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        Aktion recht = angaben.aktion() == DubletteAktion.VERWERFEN ? Aktion.A9 : Aktion.A7;
        berechtigung.dokumentAktion(benutzer, recht, dublette.dokumentId());
        entscheidung.entscheiden(benutzer, id, angaben.aktion(), angaben.grund());
        return Response.noContent().build();
    }

    private DubletteDto dto(Dublette dublette, UUID angefragtesDokument, Set<UUID> sichtbar,
                            Map<UUID, Dokument> dokumente, Map<UUID, UUID> hauptfassungen) {
        UUID gegenId = dublette.dokumentId().equals(angefragtesDokument)
                ? dublette.kandidatId() : dublette.dokumentId();
        boolean paarSichtbar = sichtbar.contains(dublette.dokumentId()) && sichtbar.contains(dublette.kandidatId());
        if (!paarSichtbar) {
            return new DubletteDto(null, angefragtesDokument, null, null, null, dublette.stufe(), dublette.regel(),
                    null, UNSICHTBAR);
        }
        Dokument neu = dokumente.get(dublette.dokumentId());
        Dokument kandidat = dokumente.get(hauptfassungen.getOrDefault(dublette.kandidatId(), dublette.kandidatId()));
        if (neu == null || kandidat == null) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        DubletteAktion vorschlag = DublettenVorschlag.ausQuellen(neu.quelle(), kandidat.quelle());
        return new DubletteDto(dublette.id(), angefragtesDokument, gegenId, dublette.dokumentId(),
                dublette.kandidatId(), dublette.stufe(), dublette.regel(), vorschlag, null);
    }

}
