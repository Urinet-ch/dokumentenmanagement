package ch.urinet.archiv.vollstaendigkeit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.chat.VollstaendigkeitAbfrage;
import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.AlleArchivRollen;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBericht;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBegruenden;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

@Path("/vollstaendigkeit")
@Tag(name = "Vollständigkeit")
@Produces(MediaType.APPLICATION_JSON)
public class VollstaendigkeitResource {

    public static final String JAHR_BESCHREIBUNG = "Geschäftsjahr ab " + VollstaendigkeitAbfrage.JAHR_MIN
            + " bis zum aktuellen Kalenderjahr + 1";
    public static final String REGEL_MUSTER = "^[a-z][a-z0-9_]{0,62}$";
    public static final String SCHLUESSEL_MUSTER = "^[0-9a-f]{64}$";

    private final VollstaendigkeitBericht bericht;
    private final WerkzeugDaten daten;
    private final WerkzeugTransaktion transaktion;
    private final MandantAufloesung mandant;
    private final SecurityIdentity identitaet;
    private final Berechtigung berechtigung;
    private final VollstaendigkeitBegruenden begruenden;
    private final ZugriffProtokoll protokoll;

    public VollstaendigkeitResource(VollstaendigkeitBericht bericht, WerkzeugDaten daten,
                                    WerkzeugTransaktion transaktion, MandantAufloesung mandant,
                                    SecurityIdentity identitaet, Berechtigung berechtigung,
                                    VollstaendigkeitBegruenden begruenden, ZugriffProtokoll protokoll) {
        this.bericht = bericht;
        this.daten = daten;
        this.transaktion = transaktion;
        this.mandant = mandant;
        this.identitaet = identitaet;
        this.berechtigung = berechtigung;
        this.begruenden = begruenden;
        this.protokoll = protokoll;
    }

    public record BegruendungDto(String text) {
    }

    @GET
    @AlleArchivRollen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Operation(summary = "Vollständigkeitsbericht für ein Geschäftsjahr")
    @APIResponse(responseCode = "200", description = "Vollständigkeitsbericht")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT")
    public VollstaendigkeitBerichtDaten abrufen(
            @QueryParam("geschaeftsjahr") @Parameter(description = JAHR_BESCHREIBUNG,
                    schema = @Schema(type = SchemaType.INTEGER, format = "int32",
                            minimum = "" + VollstaendigkeitAbfrage.JAHR_MIN)) Integer jahr) {
        Rolle rolle = Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow();
        Benutzer benutzer = new Benutzer(identitaet.getPrincipal().getName(), rolle);
        var code = mandant.pruefen();
        Sichtregel sicht = Sichtregel.fuer(benutzer);
        if (!WerkzeugAuswahl.vollstaendigkeitErlaubt(sicht)) {
            Aktion fehlend = !sicht.normal() ? Aktion.A2 : !sicht.intern() ? Aktion.A3 : Aktion.A4;
            berechtigung.ohneZugang(Optional.of(benutzer.id()), Optional.of(rolle), Optional.of(fehlend));
        }
        jahrPruefen(jahr);
        return transaktion.neu(() -> {
            daten.nurLesend();
            return bericht.erstellen(code, jahr, sicht);
        });
    }

    @PUT
    @Path("/{regel}/{jahr}/luecken/{schluessel}")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A29)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.AENDERN, manuell = true)
    @Transactional
    @Operation(summary = "Lücke begründen")
    @APIResponse(responseCode = "204", description = "Begründung gespeichert")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT")
    public Response begruenden(
                               @PathParam("regel") @Parameter(schema = @Schema(type = SchemaType.STRING,
                                       pattern = REGEL_MUSTER)) String regel,
                               @PathParam("jahr") @Parameter(description = JAHR_BESCHREIBUNG,
                                       schema = @Schema(type = SchemaType.INTEGER, format = "int32",
                                               minimum = "" + VollstaendigkeitAbfrage.JAHR_MIN)) Integer jahr,
                               @PathParam("schluessel") @Parameter(schema = @Schema(type = SchemaType.STRING,
                                       pattern = SCHLUESSEL_MUSTER)) String schluessel, BegruendungDto dto,
                               @HeaderParam("X-Real-Ip") String ip) {
        eingabePruefen(regel, jahr, schluessel);
        Benutzer benutzer = benutzer();
        begruenden.anlegen(mandant.pruefen(), Sichtregel.fuer(benutzer), regel, jahr, schluessel,
                dto == null ? null : dto.text());
        protokollieren(benutzer, ip, schluessel, "Lücke begründet");
        return Response.noContent().build();
    }

    @DELETE
    @Path("/{regel}/{jahr}/luecken/{schluessel}")
    @ErfordertAktion(Aktion.A29)
    @RolesAllowed("inhaber")
    @Protokolliert(aktion = ProtokollAktion.AENDERN, manuell = true)
    @Transactional
    @Operation(summary = "Begründung zurückziehen")
    @APIResponse(responseCode = "204", description = "Begründung zurückgezogen")
    @APIResponse(responseCode = "403", description = "NICHT_ERLAUBT")
    public Response zurueckziehen(
            @PathParam("regel") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    pattern = REGEL_MUSTER)) String regel,
            @PathParam("jahr") @Parameter(description = JAHR_BESCHREIBUNG,
                    schema = @Schema(type = SchemaType.INTEGER, format = "int32",
                            minimum = "" + VollstaendigkeitAbfrage.JAHR_MIN)) Integer jahr,
            @PathParam("schluessel") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    pattern = SCHLUESSEL_MUSTER)) String schluessel, @HeaderParam("X-Real-Ip") String ip) {
        eingabePruefen(regel, jahr, schluessel);
        Benutzer benutzer = benutzer();
        mandant.pruefen();
        begruenden.zurueckziehen(regel, jahr, schluessel);
        protokollieren(benutzer, ip, schluessel, "Begründung zurückgezogen");
        return Response.noContent().build();
    }

    private Benutzer benutzer() {
        return new Benutzer(identitaet.getPrincipal().getName(), Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow());
    }

    private void protokollieren(Benutzer benutzer, String ip, String schluessel, String aktion) {
        protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer.id()), Optional.of(benutzer.rolle().name()),
                ProtokollAktion.AENDERN, Optional.empty(), IpAdresse.aus(ip),
                new ProtokollDetails(aktion, schluessel, null)));
    }

    private static void eingabePruefen(String regel, Integer jahr, String schluessel) {
        jahrPruefen(jahr);
        if (regel == null || !regel.matches(REGEL_MUSTER)
                || schluessel == null || !schluessel.matches(SCHLUESSEL_MUSTER)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }

    private static void jahrPruefen(Integer jahr) {
        if (jahr == null || jahr < VollstaendigkeitAbfrage.JAHR_MIN
                || jahr > LocalDate.now(ZoneId.of("Europe/Zurich")).getYear() + 1) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }
}
