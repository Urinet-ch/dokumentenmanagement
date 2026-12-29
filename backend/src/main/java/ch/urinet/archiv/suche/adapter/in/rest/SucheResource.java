package ch.urinet.archiv.suche.adapter.in.rest;

import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.application.SuchProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.application.LeseToken;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.application.TailnetIdentitaet;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.suche.application.DokumentSuche;
import ch.urinet.archiv.suche.application.HybridSuche;
import ch.urinet.archiv.suche.application.Suchfacetten;
import ch.urinet.archiv.suche.application.SuchfacettenPort;
import ch.urinet.archiv.suche.domain.AuszugTeil;
import ch.urinet.archiv.suche.domain.Fundstelle;
import ch.urinet.archiv.suche.domain.Hybridergebnis;
import ch.urinet.archiv.suche.domain.Hybridtreffer;
import ch.urinet.archiv.suche.domain.Richtung;
import ch.urinet.archiv.suche.domain.Sortierung;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Volltextsuche mit Filtern über die sichtbaren Dokumente (A2–A4, Req 14.1–14.5, 14.7; Aufgabe 4.5). Die Parameter
 * kommen als Text und werden hier gelesen, damit jede ungültige Angabe 400 {@code ANFRAGE_UNGUELTIG} ergibt (nicht 404
 * aus der Umwandlung von JAX-RS). Die Suche wird nicht protokolliert (design.md «Protokoll und Manifest»); der
 * Suchbegriff erscheint weder in Fehlerantworten noch im Log (Req 16.7).
 * <p>
 * Modus (Spec 02, Req 2.7, Aufgabe 6.4): ohne {@code modus} oder mit {@code volltext} die Volltextsuche unverändert;
 * mit {@code hybrid} die {@link HybridSuche} mit Pflicht {@code q}, ohne {@code sortierung=DATUM}, {@code seite} und
 * {@code groesse}, höchstens {@value HybridSuche#PWA} Treffer ohne Blättern; {@code gesamt} ist dann die Zahl der
 * gelieferten Treffer. Klassifikationsfilter und Facetten gelten in beiden Modi; nur {@code fundstelle}, {@code modus}
 * und {@code degradiert} sind im Modus {@code volltext} nicht gesetzt.
 * <p>
 * Lese-Token (Spec 15, Req 3.1, 4.2, 4.3): dieselbe Suche in beiden Modi mit der Sicht der Rolle {@code inhaber}; ein
 * Filter auf {@code status=VERWORFEN} ergibt ein leeres Ergebnis, weil verworfene Dokumente für das Token nicht
 * vorhanden sind (ohne Aufruf der Modelle und ohne Facetten). Anders als die Suche eines Benutzers steht jede Suche
 * eines Lese-Tokens im Zugriffsprotokoll ({@code SUCHEN}, Req 6.2, OD-7: Modus, Seite, Trefferzahl und optional
 * Tailnet-Login, nie Suchbegriff oder Filterwerte), synchron vor der Antwort; ohne Eintrag keine Treffer ({@link SuchProtokoll}). Die
 * Grenzen je Lese-Token (Req 7.1) prüft der {@code LeseTokenGrenzenFilter} vor dieser Methode.
 */
@Path("/dokumente")
@Tag(name = "Dokumente")
@Produces(MediaType.APPLICATION_JSON)
public class SucheResource {

    private static final List<String> STATUS = Arrays.stream(DokumentStatus.values()).map(Enum::name).toList();

    static final String VOLLTEXT = "volltext";
    static final String HYBRID = "hybrid";
    /** IP für das Protokoll wie im {@code ZugriffProtokollInterceptor} (Traefik setzt sie). */
    static final String REAL_IP = "X-Real-Ip";

    private final DokumentSuche suche;
    private final HybridSuche hybrid;
    private final Suchfacetten facetten;
    private final MandantAufloesung aufloesung;
    private final SecurityIdentity identitaet;
    private final SuchProtokoll suchProtokoll;
    private final Instance<HttpServerRequest> anfrage;

    public SucheResource(DokumentSuche suche, HybridSuche hybrid, Suchfacetten facetten,
                         MandantAufloesung aufloesung, SecurityIdentity identitaet, SuchProtokoll suchProtokoll,
                         Instance<HttpServerRequest> anfrage) {
        this.suche = suche;
        this.hybrid = hybrid;
        this.facetten = facetten;
        this.aufloesung = aufloesung;
        this.identitaet = identitaet;
        this.suchProtokoll = suchProtokoll;
        this.anfrage = anfrage;
    }

    @Schema(name = "Fundstelle", description = "Bester Abschnitt des Dokuments aus dem Vektor-Teil der Hybridsuche "
            + "(Spec 02, Req 2.2; Spec 03, Req 5.7)")
    public record FundstelleDto(@Schema(required = true, description = "Nummer des Abschnitts, ab 1") int abschnitt,
                                @Schema(nullable = true, description = "erste Seite; null ohne Seitentrenner")
                                Integer seiteVon,
                                @Schema(nullable = true, description = "letzte Seite; null ohne Seitentrenner")
                                Integer seiteBis) {
    }

    @Schema(name = "AuszugTeil", description = "Stück der Textstelle; treffer = hervorgehobener Suchbegriff (Req 14.4)")
    public record AuszugTeilDto(@Schema(required = true) String text, @Schema(required = true) boolean treffer) {
    }

    @Schema(name = "Suchtreffer", description = "Sichtbares Dokument in der Trefferliste")
    public record SuchtrefferDto(
            @Schema(required = true) UUID id,
            @Schema(nullable = true) String art,
            @Schema(nullable = true) String titel,
            @Schema(nullable = true) LocalDate datum,
            @Schema(required = true) Instant eingang,
            @Schema(required = true, enumeration = {"NEU", "VERARBEITUNG", "EINGANGSKORB", "ARCHIVIERUNG",
                    "ARCHIVIERUNG_FEHLER", "ARCHIVIERT", "FEHLER", "VERWORFEN"}) String status,
            @Schema(required = true, enumeration = {"NORMAL", "INTERN", "PERSONAL"},
                    description = "Ohne bestätigte Art gilt PERSONAL (Req 2.21)") String vertraulichkeit,
            @Schema(required = true) List<String> tags,
            @Schema(nullable = true) Integer geschaeftsjahr,
            @Schema(nullable = true) UUID partnerId,
            @Schema(nullable = true) String partnerName,
            @Schema(nullable = true) String belegnummer,
            @Schema(nullable = true, description = "Betrag; Währung in waehrung") BigDecimal betrag,
            @Schema(nullable = true) String waehrung,
            @Schema(nullable = true, enumeration = {"EINNAHME", "AUSGABE"}) String richtung,
            @Schema(required = true, description = "Textstelle mit Treffern; leer ohne Suchbegriff")
            List<AuszugTeilDto> auszug,
            @Schema(nullable = true, description = "Name der empfangenen Datei ohne Pfad, nur lesend; "
                    + "Herkunftsangabe, kein Titel (Req 14.9); null ohne Namen") String dateiname,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Schema(nullable = true, description = "Nur im Modus hybrid: bester Abschnitt aus dem Vektor-Teil; fehlt "
                    + "bei Treffern nur aus dem Volltext und im Rückfall") FundstelleDto fundstelle) {
    }

    @Schema(name = "Suchergebnis")
    public record SuchergebnisDto(@Schema(required = true) List<SuchtrefferDto> treffer,
                                  @Schema(required = true) List<KlassifikationsfacetteDto> facetten,
                                  @Schema(required = true, description = "Modus volltext: Zahl aller sichtbaren "
                                          + "Treffer. Modus hybrid: Zahl der gelieferten Treffer (höchstens 30), keine "
                                          + "Gesamtzahl") long gesamt,
                                  @Schema(required = true) int seite,
                                  @Schema(required = true) int groesse,
                                  @JsonInclude(JsonInclude.Include.NON_NULL)
                                  @Schema(enumeration = {VOLLTEXT, HYBRID}, description = "Nur im Modus hybrid "
                                          + "gesetzt") String modus,
                                  @JsonInclude(JsonInclude.Include.NON_NULL)
                                  @Schema(description = "Nur im Modus hybrid: true, wenn nur im Volltext gesucht "
                                          + "wurde (Rückfall, Spec 02, Req 2.3)") Boolean degradiert) {
    }

    @Schema(name = "Klassifikationsfacette")
    public record KlassifikationsfacetteDto(@Schema(required = true) String code,
                                              @Schema(required = true) String name,
                                              @Schema(required = true) List<KlassifikationswertDto> werte) {
    }

    @Schema(name = "KlassifikationswertFacette")
    public record KlassifikationswertDto(@Schema(required = true) String code,
                                          @Schema(required = true) String name,
                                          @Schema(required = true, description = "Anzahl sichtbarer Dokumente; "
                                                  + "im Modus hybrid nur unter den gelieferten Treffern")
                                          long anzahl) {
    }

    @GET
    @ErfordertAktion(Aktion.A2)
    @ErlaubtLesen(suche = true)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle", ApiTokenScope.ROLLE_LESEN})
    @Operation(summary = "Dokumente suchen",
            description = "Volltext (deutsche Stammformen; Titel, Partner, Tags, OCR-Text) mit Filtern; alle Filter "
                    + "mit «und», mehrere tag müssen alle stehen. Eine exakte Belegnummer als q steht zuerst. Nur "
                    + "sichtbare Dokumente, auch in gesamt (Req 2.3). Ohne status keine verworfenen Dokumente. "
                    + "Mit modus=hybrid Volltext und semantische Suche mit Reranker (Spec 02, Req 2.2, 2.7): q Pflicht, "
                    + "ohne sortierung=DATUM, seite und groesse; höchstens 30 Treffer ohne Blättern, degradiert bei "
                    + "Rückfall auf den Volltext. Klassifikationsfilter als wiederholbare Parameter "
                    + "klassifikation.<code>=<wert>; Antwort enthält sichtbarkeitsgeprüfte Facetten. "
                    + "Ungültige Parameter → 400 ANFRAGE_UNGUELTIG. Ein Lese-Token (Spec 15) sucht mit der Sicht der "
                    + "Rolle inhaber; status=VERWORFEN ergibt für das Token keine Treffer.")
    @APIResponse(responseCode = "200", description = "Suchergebnis",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = SuchergebnisDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Suchfilter oder Pagingwert ungültig")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: Grenze des Lese-Tokens erreicht",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public SuchergebnisDto suchen(
            @QueryParam("q") @Parameter(description = "Suchbegriff (Websuche-Syntax: \"Wortfolge\", -ohne, or), "
                    + "höchstens 200 Zeichen") String q,
            @QueryParam("art") @Parameter(description = "Code der Dokumentart") String art,
            @QueryParam("partner") @Parameter(description = "ID des Partners",
                    schema = @Schema(type = SchemaType.STRING, format = "uuid")) String partner,
            @QueryParam("datumVon") @Parameter(description = "Belegdatum ab",
                    schema = @Schema(type = SchemaType.STRING, format = "date")) String datumVon,
            @QueryParam("datumBis") @Parameter(description = "Belegdatum bis",
                    schema = @Schema(type = SchemaType.STRING, format = "date")) String datumBis,
            @QueryParam("betragVon") @Parameter(description = "Dezimalzahl mit Punkt, ohne Währungsumrechnung")
            String betragVon,
            @QueryParam("betragBis") @Parameter(description = "Dezimalzahl mit Punkt, ohne Währungsumrechnung")
            String betragBis,
            @QueryParam("richtung") @Parameter(schema = @Schema(type = SchemaType.STRING,
                    enumeration = {"EINNAHME", "AUSGABE"})) String richtung,
            @QueryParam("tag") @Parameter(description = "Tag; mehrfach möglich (höchstens 10), alle müssen stehen")
            List<String> tag,
            @QueryParam("status") @Parameter(schema = @Schema(type = SchemaType.STRING, enumeration = {"NEU",
                    "VERARBEITUNG", "EINGANGSKORB", "ARCHIVIERUNG", "ARCHIVIERUNG_FEHLER", "ARCHIVIERT", "FEHLER",
                    "VERWORFEN"})) String status,
            @QueryParam("geschaeftsjahr") @Parameter(schema = @Schema(type = SchemaType.INTEGER, format = "int32"))
            String geschaeftsjahr,
            @QueryParam("belegnummer") @Parameter(description = "exakte Belegnummer") String belegnummer,
            @QueryParam("sortierung") @Parameter(description = "Standard RELEVANZ mit q, sonst DATUM",
                    schema = @Schema(type = SchemaType.STRING, enumeration = {"RELEVANZ", "DATUM"})) String sortierung,
            @QueryParam("seite") @Parameter(description = "ab 0", schema = @Schema(type = SchemaType.INTEGER,
                    format = "int32", defaultValue = "0")) String seite,
            @QueryParam("groesse") @Parameter(description = "1–100", schema = @Schema(type = SchemaType.INTEGER,
                    format = "int32", defaultValue = "20")) String groesse,
            @QueryParam("modus") @Parameter(description = "Standard volltext; hybrid nur mit q, ohne sortierung=DATUM, "
                    + "seite und groesse (Spec 02, Req 2.7)", schema = @Schema(type = SchemaType.STRING,
                    enumeration = {VOLLTEXT, HYBRID})) String modus,
            @HeaderParam(REAL_IP) @Parameter(hidden = true) String ip,
            @Context UriInfo uriInfo) {
        SuchergebnisDto ergebnis = ausfuehren(q, art, partner, datumVon, datumBis, betragVon, betragBis, richtung, tag,
                status, geschaeftsjahr, belegnummer, sortierung, seite, groesse, modus, uriInfo);
        if (leseToken()) {
            suchProtokoll.suchen(identitaet.getPrincipal().getName(), IpAdresse.aus(ip), new ProtokollDetails.Suche(
                    ergebnis.modus() == null ? VOLLTEXT : HYBRID, ergebnis.seite(), ergebnis.treffer().size()),
                    anfrage.isResolvable() ? TailnetIdentitaet.loginAusAnfrage(() -> anfrage.get().headers()::getAll)
                            : java.util.Optional.empty());
        }
        return ergebnis;
    }

    private SuchergebnisDto ausfuehren(String q, String art, String partner, String datumVon, String datumBis,
                                       String betragVon, String betragBis, String richtung, List<String> tag,
                                       String status, String geschaeftsjahr, String belegnummer, String sortierung,
                                       String seite, String groesse, String modus, UriInfo uriInfo) {
        aufloesung.pruefen();
        if (status != null && !STATUS.contains(status)) {
            throw ungueltig();
        }
        if (modus != null && !VOLLTEXT.equals(modus) && !HYBRID.equals(modus)) {
            throw ungueltig();
        }
        boolean mitHybrid = HYBRID.equals(modus);
        if (mitHybrid && (seite != null || groesse != null)) {
            throw ungueltig();
        }
        Suchanfrage anfrage = new Suchanfrage(q, leer(art), lesen(partner, UUID::fromString),
                lesen(datumVon, LocalDate::parse), lesen(datumBis, LocalDate::parse),
                lesen(betragVon, BigDecimal::new), lesen(betragBis, BigDecimal::new),
                lesen(richtung, Richtung::valueOf), tag, leer(status), lesen(geschaeftsjahr, Integer::valueOf),
                leer(belegnummer), lesen(sortierung, Sortierung::valueOf),
                zahl(seite, 0), zahl(groesse, Suchanfrage.GROESSE_STANDARD), null, null,
                klassifikationen(uriInfo));
        facetten.pruefen(anfrage);
        boolean verworfenFuerToken = leseToken()
                && DokumentStatus.VERWORFEN.name().equals(anfrage.status());
        if (mitHybrid) {
            if (anfrage.begriff() == null || anfrage.sortierung() == Sortierung.DATUM) {
                throw ungueltig();
            }
            if (verworfenFuerToken) {
                return new SuchergebnisDto(List.of(), List.of(), 0, 0, HybridSuche.PWA, HYBRID, false);
            }
            Hybridergebnis ergebnis = hybrid.suchen(benutzer(), anfrage);
            List<SuchtrefferDto> treffer = ergebnis.treffer().stream().map(SucheResource::dto).toList();
            return new SuchergebnisDto(treffer, facettenDto(facetten.suchen(benutzer(), anfrage, ergebnis)),
                    treffer.size(), 0, HybridSuche.PWA, HYBRID, ergebnis.degradiert());
        }
        if (verworfenFuerToken) {
            return new SuchergebnisDto(List.of(), List.of(), 0, anfrage.seite(), anfrage.groesse(), null, null);
        }
        Suchergebnis ergebnis = suche.suchen(benutzer(), anfrage);
        return new SuchergebnisDto(ergebnis.treffer().stream().map(t -> dto(t, null)).toList(),
                facettenDto(facetten.suchen(benutzer(), anfrage)), ergebnis.gesamt(), anfrage.seite(),
                anfrage.groesse(), null, null);
    }

    private static List<KlassifikationsfacetteDto> facettenDto(List<SuchfacettenPort.Facette> facetten) {
        return facetten.stream().map(f -> new KlassifikationsfacetteDto(f.code(), f.name(),
                f.werte().stream().map(w -> new KlassifikationswertDto(w.code(), w.name(), w.anzahl())).toList()))
                .toList();
    }

    private static Map<String, List<String>> klassifikationen(UriInfo uriInfo) {
        Map<String, List<String>> werte = new LinkedHashMap<>();
        uriInfo.getQueryParameters().forEach((name, liste) -> {
            if (name.startsWith("klassifikation.")) {
                werte.put(name.substring("klassifikation.".length()), List.copyOf(liste));
            }
        });
        return werte;
    }

    private boolean leseToken() {
        return LeseToken.ist(identitaet.getAttribute(TokenIdentitaet.SCOPE));
    }

    /** Der ZugangFilter hat Rolle bzw. Lese-Token und Benutzer-ID schon geprüft (sonst 403). */
    private Benutzer benutzer() {
        return LeseToken.benutzer(identitaet.getPrincipal().getName(),
                identitaet.getAttribute(TokenIdentitaet.SCOPE), identitaet.getRoles());
    }

    private static SuchtrefferDto dto(Hybridtreffer h) {
        Fundstelle f = h.fundstelle();
        return dto(h.treffer(), f == null ? null : new FundstelleDto(f.abschnitt(), f.seiteVon(), f.seiteBis()));
    }

    private static SuchtrefferDto dto(Suchtreffer t, FundstelleDto fundstelle) {
        return new SuchtrefferDto(t.id(), t.art(), t.titel(), t.datum(), t.eingang(), t.status(), t.vertraulichkeit(),
                t.tags(), t.geschaeftsjahr(), t.partnerId(), t.partnerName(), t.belegnummer(), t.betrag(),
                t.waehrung(), t.richtung(), t.auszug().stream().map(SucheResource::dto).toList(), t.dateiname(),
                fundstelle);
    }

    private static AuszugTeilDto dto(AuszugTeil teil) {
        return new AuszugTeilDto(teil.text(), teil.treffer());
    }

    private static String leer(String wert) {
        return wert == null || wert.isEmpty() ? null : wert;
    }

    private static <T> T lesen(String wert, Function<String, T> umwandlung) {
        if (leer(wert) == null) {
            return null;
        }
        try {
            return umwandlung.apply(wert);
        } catch (RuntimeException e) {
            throw ungueltig();
        }
    }

    private static int zahl(String wert, int standard) {
        Integer zahl = lesen(wert, Integer::valueOf);
        return zahl == null ? standard : zahl;
    }

    private static FachFehler ungueltig() {
        return new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
    }
}
