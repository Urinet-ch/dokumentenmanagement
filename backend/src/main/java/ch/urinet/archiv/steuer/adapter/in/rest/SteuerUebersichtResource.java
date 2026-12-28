package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerUebersicht;
import ch.urinet.archiv.steuer.application.SteuerUebersichtAbfrage;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Path("/steuer/uebersicht")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Steuerunterlagen")
@Transactional
public class SteuerUebersichtResource {
    private final SteuerUebersicht uebersicht;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final ZugriffProtokoll protokoll;

    public SteuerUebersichtResource(SteuerUebersicht uebersicht, MandantAufloesung mandant,
                                   SecurityIdentity identitaet, ZugriffProtokoll protokoll) {
        this.uebersicht = uebersicht;
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.protokoll = protokoll;
    }

    @GET
    @Path("/verfuegbar")
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A32, zusaetzlich = {Aktion.A2, Aktion.A3, Aktion.A4})
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @Operation(summary = "Verfügbarkeit der Steuerfunktion im eigenen Mandanten")
    @APIResponse(responseCode = "200", description = "Mandantenspezifischer Funktionsstand")
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "Steuerrecht fehlt")
    public VerfuegbarkeitDto verfuegbar() {
        mandant.pruefen();
        return new VerfuegbarkeitDto(uebersicht.verfuegbar());
    }

    public record VerfuegbarkeitDto(boolean aktiv) {
    }

    @GET
    @Path("/{jahr}")
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN, manuell = true)
    @Operation(summary = "Bestätigte Steuerwerte und SQL-Summen je Steuerjahr und Währung")
    @APIResponse(responseCode = "200", description = "Bestätigte Steuerwerte und Summen")
    @APIResponse(responseCode = "400", description = "Steuerjahr oder Seitennummer ungültig")
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "Steuerübersicht nicht freigegeben")
    public SeiteDto laden(@PathParam("jahr") int jahr,
                          @Parameter(description = "Seitennummer ab 0")
                          @QueryParam("seite") @DefaultValue("0") int seite,
                          @HeaderParam("X-Real-Ip") String ip) {
        mandant.pruefen();
        var stand = uebersicht.seite(jahr, seite);
        protokollieren(ProtokollAktion.ANZEIGEN, jahr, stand.zeilen().stream()
                .map(SteuerUebersichtAbfrage.Zeile::dokumentId).distinct().toList(), ip);
        return new SeiteDto(stand.zeilen().stream().map(ZeileDto::aus).toList(),
                stand.summen().stream().map(SummeDto::aus).toList(), stand.seite(), stand.weitere());
    }

    @PATCH
    @Path("/{jahr}/mehrfach")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed("inhaber")
    @ErfordertAktion(value = Aktion.A30, zusaetzlich = {
            Aktion.A6, Aktion.A32, Aktion.A2, Aktion.A3, Aktion.A4
    })
    @Protokolliert(aktion = ProtokollAktion.STEUER_MARKIERUNG_AENDERN, manuell = true)
    @Operation(summary = "Gemeinsame Steuerfelder über mehrere Dokumente atomar ändern")
    @APIResponse(responseCode = "204", description = "Änderungen gespeichert")
    @APIResponse(responseCode = "400", description = "Anfrage ungültig")
    @APIResponse(responseCode = "401", description = "Anmeldung erforderlich")
    @APIResponse(responseCode = "403", description = "Steuerfunktion nicht freigegeben")
    @APIResponse(responseCode = "404", description = "Eintrag nicht gefunden oder nicht sichtbar")
    @APIResponse(responseCode = "412", description = "Mindestens ein Stand ist veraltet")
    @APIResponse(responseCode = "422", description = "Begründung oder Kategorie ungültig")
    @APIResponse(responseCode = "428", description = "ETag fehlt")
    public Response gemeinsamAendern(@PathParam("jahr") int jahr, MehrfachDto dto,
                                     @HeaderParam("X-Real-Ip") String ip) {
        mandant.pruefen();
        if (dto == null || dto.markierungen() == null || dto.markierungen().isEmpty()
                || dto.markierungen().size() > 100 || dto.markierungen().stream().anyMatch(a -> a == null)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        var auswahl = dto.markierungen().stream().map(a -> new SteuerUebersicht.Auswahl(
                a.dokumentId(), a.markierungId(), Versionskopf.version(a.etag()))).toList();
        uebersicht.gemeinsamAendern(jahr, auswahl, dto.steuerjahr(), dto.kategorieCode(), dto.begruendung(),
                identitaet.getPrincipal().getName());
        for (SteuerUebersicht.Auswahl eintrag : auswahl) {
            protokoll.schreiben(new ZugriffEintrag(Optional.of(identitaet.getPrincipal().getName()),
                    Rolle.ausRealmRollen(identitaet.getRoles()).map(Rolle::name),
                    ProtokollAktion.STEUER_MARKIERUNG_AENDERN, Optional.of(eintrag.dokumentId()),
                    IpAdresse.aus(ip), new ProtokollDetails("Steuerjahr " + jahr, null, null, null, null,
                    null, null, null, null, null, null, null, eintrag.markierungId())));
        }
        return Response.noContent().build();
    }

    public record AuswahlDto(UUID dokumentId, UUID markierungId, String etag) {
    }

    public record MehrfachDto(List<AuswahlDto> markierungen, Integer steuerjahr, String kategorieCode,
                              @Schema(required = true, minLength = 1, maxLength = 1000) String begruendung) {
    }

    private void protokollieren(ProtokollAktion aktion, int jahr, List<UUID> dokumente, String ip) {
        String benutzer = identitaet.getPrincipal().getName();
        String rolle = Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow().name();
        ProtokollDetails details = new ProtokollDetails("Steuerjahr " + jahr, null, null);
        Optional<IpAdresse> adresse = IpAdresse.aus(ip);
        List<ZugriffEintrag> eintraege;
        if (dokumente.isEmpty()) {
            eintraege = List.of(new ZugriffEintrag(Optional.of(benutzer), Optional.of(rolle), aktion,
                    Optional.empty(), adresse, details));
        } else {
            eintraege = dokumente.stream().map(id -> new ZugriffEintrag(Optional.of(benutzer), Optional.of(rolle),
                    aktion, Optional.of(id), adresse, details)).toList();
        }
        protokoll.schreiben(eintraege);
    }

    public record ZeileDto(UUID markierungId, UUID dokumentId, int version, LocalDate datum, String partner,
                           String kategorieCode,
                           String kategorieName, String dokumentPfad, String betrag, String waehrung, String kategorieSumme,
                           String jahresSumme) {
        static ZeileDto aus(SteuerUebersichtAbfrage.Zeile zeile) {
            return new ZeileDto(zeile.markierungId(), zeile.dokumentId(), zeile.version(), zeile.datum(), zeile.partner(),
                    zeile.kategorieCode(), zeile.kategorieName(), "/dokument/" + zeile.dokumentId(),
                    zeile.betrag().toPlainString(), zeile.waehrung(),
                    zeile.kategorieSumme().toPlainString(), zeile.jahresSumme().toPlainString());
        }

    }

    public record SeiteDto(List<ZeileDto> zeilen, List<SummeDto> summen, int seite, boolean weitere) {
    }

    public record SummeDto(String kategorieCode, String kategorieName, String waehrung,
                           String kategorieSumme, String jahresSumme) {
        static SummeDto aus(SteuerUebersichtAbfrage.Summe summe) {
            return new SummeDto(summe.kategorieCode(), summe.kategorieName(), summe.waehrung(),
                    summe.kategorieSumme().toPlainString(), summe.jahresSumme().toPlainString());
        }
    }
}
