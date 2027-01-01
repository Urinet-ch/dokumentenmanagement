package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.ablage.domain.Ansicht;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.ablage.domain.DateiStrom;
import ch.urinet.archiv.ablage.domain.VorsignierteUrl;
import ch.urinet.archiv.dokument.application.Aenderung;
import ch.urinet.archiv.dokument.application.Bestaetigung;
import ch.urinet.archiv.dokument.application.DokumentAendern;
import ch.urinet.archiv.dokument.application.DokumentBestaetigen;
import ch.urinet.archiv.dokument.application.DokumentDatei;
import ch.urinet.archiv.dokument.application.DokumentKlassifikationenPort;
import ch.urinet.archiv.dokument.application.DokumentLesen;
import ch.urinet.archiv.dokument.application.DokumentVerwerfen;
import ch.urinet.archiv.dokument.application.DokumentWiederholen;
import ch.urinet.archiv.dokument.application.KiVorschlagNeuAnfordern;
import ch.urinet.archiv.dokument.application.Fassung;
import ch.urinet.archiv.dokument.application.Warnung;
import ch.urinet.archiv.dokument.domain.Dateityp;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentFinanz;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokument.domain.Scanqualitaet;
import ch.urinet.archiv.dokument.domain.DokumentVertrag;
import ch.urinet.archiv.dokument.domain.KiSicherheit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.SteuerVorschlagFilter;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.VorschlagAntwortFilter;
import ch.urinet.archiv.konfiguration.application.KlassifikationVerwaltung;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.Protokolliert;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.ErlaubtLesen;
import ch.urinet.archiv.sicherheit.application.LeseToken;
import ch.urinet.archiv.sicherheit.application.LeseTokenGrenzen;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuer.application.SteuerMarkierungen;
import ch.urinet.archiv.steuer.domain.SteuerMarkierung;
import ch.urinet.archiv.wissen.application.WissenLesen;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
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
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Dokument lesen und herunterladen (A2–A4, Req 1.4, 2.3, 2.21, 14.6); den Eingangskorb liest die
 * {@link EingangskorbResource}, die Suche die {@code SucheResource}. Sichtbarkeit
 * und Recht prüft der {@code ZugangFilter} vor dem Lesen (404 vor 403); die Abfragen filtern zusätzlich nach
 * Vertraulichkeit. Ändern (A6, mit A8 für Vertraulichkeit und {@code personBenutzer}), Bestätigen (A7), Verwerfen
 * (A9) und Wiederholen (A10) verlangen If-Match (fehlt → 428, veraltet → 412, Req 8.8, 10.4, 10.6).
 */
@Path("/dokumente")
@Tag(name = "Dokumente")
@Produces(MediaType.APPLICATION_JSON)
public class DokumentResource {

    private static final String SICHERHEIT = "sicherheit";
    private static final String GRUND = "grund";
    static final int KLASSIFIKATIONEN_MAX = 50;
    static final int KLASSIFIKATION_CODE_MAX = 40;
    static final int KLASSIFIKATION_WERTE_MAX = 500;
    static final int KLASSIFIKATION_WERT_MAX = 40;

    private final DokumentLesen lesen;
    private final DokumentDatei datei;
    private final DokumentAendern aendern;
    private final DokumentBestaetigen bestaetigen;
    private final DokumentVerwerfen verwerfen;
    private final DokumentWiederholen wiederholen;
    private final KiVorschlagNeuAnfordern kiVorschlagNeuAnfordern;
    private final MandantAufloesung aufloesung;
    private final Berechtigung berechtigung;
    private final SecurityIdentity identitaet;
    private final ObjectMapper json;
    private final DokumentKlassifikationenPort klassifikationen;
    private final KlassifikationVerwaltung klassifikationVerwaltung;
    private final WissenLesen wissenLesen;
    private final KonfigurationLesen konfiguration;
    private final SteuerMarkierungen steuerMarkierungen;
    private final ZugriffProtokoll protokoll;
    private final HttpServerRequest anfrage;
    private final LeseTokenGrenzen leseGrenzen;
    private final TransactionSynchronizationRegistry transaktionen;
    private final ZugangZustandCache zugang;

    public DokumentResource(DokumentLesen lesen, DokumentDatei datei, DokumentAendern aendern,
                            DokumentBestaetigen bestaetigen, DokumentVerwerfen verwerfen,
                            DokumentWiederholen wiederholen, KiVorschlagNeuAnfordern kiVorschlagNeuAnfordern,
                            MandantAufloesung aufloesung,
                            Berechtigung berechtigung, SecurityIdentity identitaet, ObjectMapper json,
                            DokumentKlassifikationenPort klassifikationen,
                            KlassifikationVerwaltung klassifikationVerwaltung, WissenLesen wissenLesen,
                            KonfigurationLesen konfiguration, SteuerMarkierungen steuerMarkierungen,
                            ZugriffProtokoll protokoll,
                            HttpServerRequest anfrage, LeseTokenGrenzen leseGrenzen,
                            TransactionSynchronizationRegistry transaktionen, ZugangZustandCache zugang) {
        this.lesen = lesen;
        this.datei = datei;
        this.aendern = aendern;
        this.bestaetigen = bestaetigen;
        this.verwerfen = verwerfen;
        this.wiederholen = wiederholen;
        this.kiVorschlagNeuAnfordern = kiVorschlagNeuAnfordern;
        this.aufloesung = aufloesung;
        this.berechtigung = berechtigung;
        this.identitaet = identitaet;
        this.json = json;
        this.klassifikationen = klassifikationen;
        this.klassifikationVerwaltung = klassifikationVerwaltung;
        this.wissenLesen = wissenLesen;
        this.konfiguration = konfiguration;
        this.steuerMarkierungen = steuerMarkierungen;
        this.protokoll = protokoll;
        this.anfrage = anfrage;
        this.leseGrenzen = leseGrenzen;
        this.transaktionen = transaktionen;
        this.zugang = zugang;
    }

    @Schema(name = "Warnung", description = "Hinweis, der die Bestätigung nicht verhindert (Req 8.10)")
    public record WarnungDto(
            @Schema(required = true, description = "Warntyp oder Code einer konfigurierten Dokumentregel") String code,
            @Schema(nullable = true, description = "Vorhandenes Dokument; fehlt, wenn es nicht sichtbar ist")
            UUID vorhandenId,
            @Schema(nullable = true, description = "Meldung der Dokumentregel") String meldung) {

        static WarnungDto aus(Warnung w) {
            return new WarnungDto(w.code(), w.vorhandenId(), w.meldung());
        }
    }

    @Schema(name = "Bestaetigung", description = "Bestätigte Metadaten (A7, Req 8.2–8.5, 8.8, 8.9). Ersetzt die "
            + "Grundfelder sowie die Felder der Gruppen finanz und vertrag vollständig; fehlende Felder sind leer. "
            + "Zusatzfelder kommen aus dem gespeicherten Dokument.")
    public record BestaetigungDto(
            @Schema(required = true, description = "Code einer aktiven Dokumentart") String art,
            @Schema(nullable = true, maxLength = Bestaetigung.TITEL_MAX) String titel,
            @Schema(nullable = true) LocalDate datum,
            @Schema(nullable = true, description = "ID eines Kontakts des Mandanten") UUID partnerId,
            @Schema(nullable = true) String projekt,
            @Schema(nullable = true, maxItems = Bestaetigung.TAGS_MAX,
                    description = "Höchstens 100 Tags, je höchstens 100 Zeichen")
            List<String> tags,
            @Schema(nullable = true, type = SchemaType.OBJECT, maxProperties = KLASSIFIKATIONEN_MAX,
                    description = "Höchstens " + KLASSIFIKATIONEN_MAX + " Klassifikations-Codes mit höchstens "
                            + KLASSIFIKATION_CODE_MAX + " Zeichen, je höchstens " + KLASSIFIKATION_WERTE_MAX
                            + " Werte zu je " + KLASSIFIKATION_WERT_MAX + " Zeichen")
            Map<String, List<String>> klassifikationen,
            @Schema(nullable = true, type = SchemaType.OBJECT, description = "Ausdrückliche Probe-Bewertung je "
                    + "vorgeschlagenem Feld: UNVERAENDERT, KORRIGIERT oder NICHT_ANWENDBAR")
            Map<String, ch.urinet.archiv.ki.domain.KiProbelauf.Bewertung> probeBewertungen,
            @Schema(nullable = true, enumeration = {"NORMAL", "INTERN", "PERSONAL"},
                    description = "Fehlt sie, gilt die Standardvertraulichkeit der Art") String vertraulichkeit,
            @Schema(nullable = true) String personBenutzer,
            @Schema(nullable = true, minimum = "" + DokumentAendern.GESCHAEFTSJAHR_MIN,
                    maximum = "" + DokumentAendern.GESCHAEFTSJAHR_MAX,
                    description = "Fehlt es, schlägt das Archiv das Geschäftsjahr vor")
            Integer geschaeftsjahr,
            @Schema(nullable = true) String belegnummer,
            @Schema(nullable = true, enumeration = {"EINNAHME", "AUSGABE"}) String richtung,
            @Schema(nullable = true, minimum = Bestaetigung.BETRAG_MIN, maximum = Bestaetigung.BETRAG_MAX,
                    multipleOf = 0.01) BigDecimal betrag,
            @Schema(nullable = true, description = "ISO 4217, Standard CHF") String waehrung,
            @Schema(nullable = true) LocalDate faelligkeit,
            @Schema(nullable = true) String qrReferenz,
            @Schema(nullable = true) String konto,
            @Schema(nullable = true) LocalDate gueltigAb,
            @Schema(nullable = true) LocalDate gueltigBis,
            @Schema(nullable = true) String kuendigungsfrist,
            @Schema(nullable = true) LocalDate naechsteFrist,
            @Schema(description = "Ohne PDF/A bestätigen, wenn die PDF/A-Fassung fehlt (Req 5.9)") boolean ohnePdfa,
            @Schema(description = "Ablauf der Aufbewahrungsfrist ausdrücklich bestätigen (Req 9.8)")
            boolean fristAbgelaufenAkzeptiert,
            @Schema(nullable = true, maxItems = 100, description = "Ausdrücklich geprüfte KI-Steuervorschläge "
                    + "mit aktueller Version; nur mit A31 und A7")
            List<SteuerAuswahlDto> steuerMarkierungen,
            // nur, um das Feld zu erkennen und abzulehnen (Req 3.14); auch ein JSON-null kommt als NullNode an
            @Schema(hidden = true) JsonNode dateiname) {

        Bestaetigung bestaetigung() {
            DokumentBestaetigen.textlaengenPruefen(titel, null, tags);
            return new Bestaetigung(art, titel, datum, partnerId, projekt, tags, vertraulichkeit, personBenutzer,
                    geschaeftsjahr, belegnummer, richtung, betrag, waehrung, faelligkeit, qrReferenz, konto, gueltigAb,
                    gueltigBis, kuendigungsfrist, naechsteFrist, ohnePdfa, fristAbgelaufenAkzeptiert,
                    DokumentResource.klassifikationen(klassifikationen), probeBewertungen);
        }
    }

    @Schema(name = "SteuerAuswahl")
    public record SteuerAuswahlDto(@Schema(required = true, format = "uuid") UUID id,
                                  @Schema(required = true, minimum = "1") Integer version) {
    }

    @Schema(name = "DokumentAenderung", description = "Änderung der Metadaten (A6, Aufgabe 3.5). Nur die "
            + "angegebenen Felder ändern sich; null oder ein leerer Text leert ein Feld (tags: null → keine Tags). "
            + "Unbekannte Felder → 400. Finanz- und Vertragsfelder nur, wenn die Art die Gruppe hat.")
    public record DokumentAenderungDto(
            @Schema(nullable = true, description = "Code einer aktiven Dokumentart; bei ARCHIVIERT nicht leer")
            String art,
            @Schema(nullable = true) String titel,
            @Schema(nullable = true) LocalDate datum,
            @Schema(nullable = true, description = "ID eines Kontakts des Mandanten") UUID partnerId,
            @Schema(nullable = true) String projekt,
            @Schema(nullable = true) List<String> tags,
            @Schema(enumeration = {"NORMAL", "INTERN", "PERSONAL"}, description = "Nur mit Recht A8 (sonst 403 für "
                    + "die ganze Änderung); nicht leer") String vertraulichkeit,
            @Schema(nullable = true, description = "Nur mit Recht A8 (sonst 403 für die ganze Änderung)")
            String personBenutzer,
            @Schema(nullable = true, minimum = "" + DokumentAendern.GESCHAEFTSJAHR_MIN,
                    maximum = "" + DokumentAendern.GESCHAEFTSJAHR_MAX)
            Integer geschaeftsjahr,
            @Schema(nullable = true) String belegnummer,
            @Schema(nullable = true, enumeration = {"EINNAHME", "AUSGABE"}) String richtung,
            @Schema(nullable = true, minimum = Bestaetigung.BETRAG_MIN, maximum = Bestaetigung.BETRAG_MAX,
                    multipleOf = 0.01) BigDecimal betrag,
            @Schema(description = "ISO 4217; nicht leer") String waehrung,
            @Schema(nullable = true) LocalDate faelligkeit,
            @Schema(nullable = true) String qrReferenz,
            @Schema(nullable = true) String konto,
            @Schema(nullable = true) LocalDate gueltigAb,
            @Schema(nullable = true) LocalDate gueltigBis,
            @Schema(nullable = true) String kuendigungsfrist,
            @Schema(nullable = true) LocalDate naechsteFrist,
            @Schema(nullable = true, type = SchemaType.OBJECT, description = "Zusatzfelder nach dem Schema der Art; "
                    + "ersetzt die bisherigen vollständig") JsonNode zusatz,
            @Schema(nullable = true, type = SchemaType.OBJECT, maxProperties = KLASSIFIKATIONEN_MAX,
                    description = "Höchstens " + KLASSIFIKATIONEN_MAX + " Klassifikations-Codes mit höchstens "
                            + KLASSIFIKATION_CODE_MAX + " Zeichen, je höchstens " + KLASSIFIKATION_WERTE_MAX
                            + " Werte zu je " + KLASSIFIKATION_WERT_MAX
                            + " Zeichen; ersetzt die bisherigen vollständig") Map<String, List<String>> klassifikationen,
            @Schema(nullable = true, maxLength = DokumentAendern.GRUND_MAX,
                    description = "Grund der Änderung; bei ARCHIVIERT Pflicht (Req 10.1)") String grund) {
    }

    @Schema(name = "Verwerfen", description = "Grund des Verwerfens (Req 6.6)")
    public record VerwerfenDto(@Schema(required = true, maxLength = 1000) String grund) {
    }

    @Schema(name = "DokumentVersion", description = "Gesicherte Fassung der Metadaten (Req 10.1): Nummer, "
            + "Konfigurationsversion, Zeit, Benutzer und Grund; die früheren Werte selbst liefert das Archiv nicht")
    public record VersionDto(
            @Schema(required = true, description = "Version des Dokuments, die diese Fassung gesichert hat") int version,
            @Schema(required = true, description = "Angewandte Konfigurationsversion") int konfigurationVersion,
            @Schema(required = true, description = "Zeitpunkt der Änderung (UTC)") Instant zeit,
            @Schema(required = true, description = "Benutzer-ID (Keycloak-sub), die geändert hat") String geaendertVon,
            @Schema(nullable = true, description = "Grund der Änderung") String grund) {

        static VersionDto aus(Fassung f) {
            return new VersionDto(f.version(), f.konfigurationVersion(), f.zeit(), f.geaendertVon(), f.grund());
        }
    }

    @Schema(name = "DokumentFinanz", description = "Gespeicherte Finanzangaben; die Bestätigung ersetzt sie ganz")
    public record FinanzDto(
            @Schema(nullable = true) String belegnummer,
            @Schema(nullable = true, enumeration = {"EINNAHME", "AUSGABE"}) String richtung,
            @Schema(nullable = true) BigDecimal betrag,
            @Schema(required = true, description = "ISO 4217") String waehrung,
            @Schema(nullable = true) LocalDate faelligkeit,
            @Schema(nullable = true) String qrReferenz,
            @Schema(nullable = true) String konto) {

        static FinanzDto aus(DokumentFinanz f) {
            return f == null ? null : new FinanzDto(f.belegnummer(), f.richtung(), f.betrag(), f.waehrung(),
                    f.faelligkeit(), f.qrReferenz(), f.konto());
        }
    }

    @Schema(name = "DokumentVertrag", description = "Gespeicherte Vertragsangaben; die Bestätigung ersetzt sie ganz")
    public record VertragDto(
            @Schema(nullable = true) LocalDate gueltigAb,
            @Schema(nullable = true) LocalDate gueltigBis,
            @Schema(nullable = true) String kuendigungsfrist,
            @Schema(nullable = true) LocalDate naechsteFrist) {

        static VertragDto aus(DokumentVertrag v) {
            return v == null ? null : new VertragDto(v.gueltigAb(), v.gueltigBis(), v.kuendigungsfrist(),
                    v.naechsteFrist());
        }
    }

    @Schema(name = "Dokument", description = "Metadaten eines sichtbaren Dokuments")
    public record DokumentDto(
            @Schema(required = true) UUID id,
            @Schema(nullable = true, description = "Code der Dokumentart; null, solange nicht erkannt") String art,
            @Schema(nullable = true) String titel,
            @Schema(nullable = true) LocalDate datum,
            @Schema(required = true) Instant eingang,
            @Schema(required = true, enumeration = {"SCAN", "UPLOAD", "GENERATOR", "DRIVE", "EMAIL", "ABANINJA",
                    "WEBSEITE"})
            String quelle,
            @Schema(required = true) List<String> tags,
            @Schema(required = true, enumeration = {"NORMAL", "INTERN", "PERSONAL"},
                    description = "Ohne bestätigte Art gilt PERSONAL (Req 2.21)") String vertraulichkeit,
            @Schema(required = true, enumeration = {"NEU", "VERARBEITUNG", "EINGANGSKORB", "ARCHIVIERUNG",
                    "ARCHIVIERUNG_FEHLER", "ARCHIVIERT", "FEHLER", "VERWORFEN"}) String status,
            @Schema(nullable = true) Instant bestaetigt,
            @Schema(nullable = true) Integer geschaeftsjahr,
            @Schema(nullable = true) LocalDate aufbewahrenBis,
            @Schema(nullable = true) LocalDate sperreBis,
            @Schema(required = true) boolean fristAbgelaufen,
            @Schema(nullable = true, type = SchemaType.OBJECT, description = "Zusatzfelder nach dem Schema der Art")
            JsonNode zusatz,
            @Schema(required = true, description = "Version für If-Match (auch als ETag)") int version,
            @Schema(required = true, description = "Belegnummer-Warnungen im Eingangskorb; fehlender Fristbezug "
                    + "auch nach Bestätigung oder Artwechsel (Spec 05, Req 4.4)")
            List<WarnungDto> warnungen,
            @Schema(nullable = true, description = "Grund des Fehlers bei FEHLER oder ARCHIVIERUNG_FEHLER (Req 8.7), "
                    + "oder KI_VORSCHLAG_UNVOLLSTAENDIG bei EINGANGSKORB (Req 7.13)")
            String fehler,
            @Schema(required = true, description = "PDF/A-Fassung fehlt (Req 5.9)") boolean pdfaFehlt,
            @Schema(nullable = true, description = "Seitenzahl; Vorschau je Seite unter /vorschau") Integer seiten,
            @Schema(nullable = true) UUID partnerId,
            @Schema(nullable = true) String partnerName,
            @Schema(nullable = true, type = SchemaType.OBJECT,
                    description = "Metadaten-Vorschlag der KI; nur im Eingangskorb, sonst null (Req 8.1)")
            JsonNode vorschlag,
            @Schema(nullable = true, description = "Zu bewertende Felder eines Probelaufvorschlags")
            List<String> probeFelder,
            @Schema(required = true, description = "Felder des Vorschlags unter der Schwelle archiv.ki.schwelle "
                    + "(«bitte prüfen»); nur im Eingangskorb, sonst leer (Req 7.6)")
            List<String> unsicher,
            @Schema(nullable = true) String projekt,
            @Schema(nullable = true, description = "Zugeordnete Person (Benutzer-ID) eines PERSONAL-Dokuments")
            String personBenutzer,
            @Schema(nullable = true, description = "Name der empfangenen Datei ohne Pfad, nur lesend; Herkunftsangabe, "
                    + "kein Titel (Req 3.9, 3.11, 14.9); null ohne Namen") String dateiname,
            @Schema(nullable = true) FinanzDto finanz,
            @Schema(nullable = true) VertragDto vertrag,
            @Schema(required = true, description = "Gesicherte Fassungen, neueste zuerst (Req 10.1); nur beim "
                    + "einzelnen Dokument (GET, PATCH und Bestätigen), im Eingangskorb leer") List<VersionDto> versionen,
            @Schema(required = true, description = "Werte nach Klassifikations-Code") Map<String, List<String>>
                    klassifikationen,
            @Schema(required = true, description = "Codes der Klassifikationen, an denen die nächste Speicherung nach "
                    + "der gültigen Konfiguration scheitern würde (Req 1.7); in Eingangskorb und Einzelabruf gleich. "
                    + "Unbestätigt: Werte, die es nicht mehr gibt, die inaktiv oder der Art nicht zugeordnet sind; "
                    + "fehlende Pflicht-Werte zählen erst bei der Bestätigung. Bestätigt: wie beim Ändern")
                    List<String> klassifikationenUngueltig,
            @Schema(nullable = true, description = "Sichtbare Wissensseiten mit diesem Dokument als Quelle; "
                    + "nur beim Einzelabruf") List<WissensseitenVerweisDto> wissensseiten,
            @Schema(nullable = true, description = "Stapel-Original, aus dem das Dokument stammt") UUID stapelId,
            @Schema(nullable = true, description = "Erste Seite im Stapel-Original") Integer stapelVon,
            @Schema(nullable = true, description = "Letzte Seite im Stapel-Original") Integer stapelBis,
            @Schema(required = true, description = "Scanqualitätsvermerke; nur im Eingangskorb")
            List<SeitenvermerkDto> seitenvermerke,
            @Schema(nullable = true, description = "Modell eines lokal vorbereiteten Vorschlags")
            String lokalesModell,
            @Schema(nullable = true, description = "Zeitpunkt der Bereitstellung für die lokale Klassifizierung")
            @JsonInclude(JsonInclude.Include.NON_NULL)
            Instant lokalBereitgestelltAm,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @Schema(enumeration = {"WARTET", "OHNE_ERGEBNIS", "ONLINE_ANGEFORDERT", "LOKAL_VORBEREITET"},
                    description = "Zustand der lokalen Klassifizierung; nur im Eingangskorb")
            Klassifizierungszustand lokalerKlassifizierungszustand) {
    }

    @Schema(name = "DokumentSeitenvermerk")
    public record SeitenvermerkDto(
            @Schema(required = true, description = "Seitennummer im Dokument, ab 1") int seite,
            @Schema(required = true, enumeration = {"AUFLOESUNG", "WENIG_ZEICHEN"}) String grund,
            @Schema(required = true, description = "Gemessene dpi oder Anzahl erkannter Zeichen") BigDecimal wert) {
    }

    @Schema(name = "DokumentWissensseitenVerweis")
    public record WissensseitenVerweisDto(UUID id, String pfad, String titel) {
    }

    @GET
    @Path("/{id}")
    @ErfordertAktion(Aktion.A2)
    @ErlaubtLesen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle", ApiTokenScope.ROLLE_LESEN})
    @Protokolliert(aktion = ProtokollAktion.ANZEIGEN)
    @Operation(summary = "Metadaten eines Dokuments lesen",
            description = "Unsichtbare und fremde Dokumente → 404 NICHT_GEFUNDEN (Req 1.4, 2.3). Ein Lese-Token "
                    + "(Spec 15) liest mit der Sicht der Rolle inhaber; verworfene Dokumente → 404, ohne Verweise auf "
                    + "Wissensseiten (Wissensbasis ausgeschlossen).")
    @APIResponse(responseCode = "200", description = "Dokument",
            headers = @Header(name = "ETag", description = "Version des Dokuments für If-Match"),
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = DokumentDto.class)))
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: Grenze des Lese-Tokens erreicht",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public Response dokument(@PathParam("id") UUID id) {
        aufloesung.pruefen();
        Benutzer benutzer = leseBenutzer();
        DokumentLesen.Ansicht ansicht = lesen.ansicht(benutzer, id);
        Dokument dokument = ansicht.dokument();
        Map<String, List<String>> klassifikationswerte = klassifikationen.laden(id);
        // Lese-Token: Wissensbasis ausgeschlossen (Spec 15, OD-10, Req 10.1)
        List<WissensseitenVerweisDto> wissensseiten = leseToken() ? List.of()
                : wissenLesen.seitenFuerDokument(benutzer, id).stream()
                .map(s -> new WissensseitenVerweisDto(s.id(), s.pfad(), s.titel())).toList();
        return Response.ok(dto(dokument, benutzer, json, ansicht.warnungen(), lesen.schwelle(), ansicht.fassungen(),
                klassifikationswerte, klassifikationVerwaltung.markierteDokumentKlassifikationen(dokument.art(),
                        klassifikationswerte, dokument.bestaetigt() != null), wissensseiten))
                .tag(new EntityTag(Integer.toString(dokument.version()))).build();
    }

    @PATCH
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A6)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.AENDERN)
    @Operation(summary = "Metadaten eines Dokuments ändern",
            description = "Nur in EINGANGSKORB, FEHLER und ARCHIVIERT (sonst 409 STATUS_KONFLIKT). Vertraulichkeit "
                    + "oder personBenutzer ohne Recht A8 → 403 für die ganze Änderung. Bei ARCHIVIERT ist grund "
                    + "Pflicht (422 PFLICHTFELD_FEHLT), die vorherige Fassung geht nach dokument_version, kein "
                    + "Pflichtfeld der Art darf neu fehlen, und eine Änderung von datum, art, geschaeftsjahr oder "
                    + "gueltigBis berechnet die Aufbewahrungsfrist neu: Frist und Sperre werden nur verlängert, ein "
                    + "früheres Ergebnis bei gesperrten Dokumenten als SPERRE_KONFLIKT protokolliert (Req 9.7, 10.1). "
                    + "Ungültige Zusatzfelder → 422 ZUSATZ_UNGUELTIG; Partner unbekannt → 422 PARTNER_UNBEKANNT; "
                    + "Belegnummer einer eigenen Art schon vergeben → 409 BELEGNUMMER_VERGEBEN.")
    @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON,
            schema = @Schema(implementation = DokumentAenderungDto.class)))
    @APIResponse(responseCode = "200", description = "Geändertes Dokument",
            headers = @Header(name = "ETag", description = "Neue Version des Dokuments"),
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = DokumentDto.class)))
    @APIResponse(responseCode = "409", description = "Sperrkonflikt oder Statuskonflikt (STATUS_KONFLIKT)")
    @APIResponse(responseCode = "412", description = "If-Match passt nicht zur aktuellen Version (VERSION_KONFLIKT)")
    @APIResponse(responseCode = "428", description = "If-Match fehlt (VERSION_FEHLT)")
    public Response aendern(@PathParam("id") UUID id,
                            @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch,
                            String inhalt) {
        aufloesung.pruefen();
        Benutzer benutzer = benutzer(identitaet);
        if (betrifftA8(inhalt)) {
            berechtigung.dokumentAktion(benutzer, Aktion.A8, id);
        }
        int version = version(ifMatch);
        aendern.aendern(benutzer, id, version, () -> {
            JsonNode knoten = knoten(inhalt);
            veroeffentlichungPruefen(benutzer, id, knoten);
            return aenderung(knoten);
        });
        DokumentLesen.Ansicht ansicht = lesen.ansicht(benutzer, id);
        Dokument dokument = ansicht.dokument();
        Map<String, List<String>> klassifikationswerte = klassifikationen.laden(id);
        return Response.ok(dto(dokument, benutzer, json, ansicht.warnungen(), lesen.schwelle(), ansicht.fassungen(),
                klassifikationswerte, klassifikationVerwaltung.markierteDokumentKlassifikationen(dokument.art(),
                        klassifikationswerte, dokument.bestaetigt() != null)))
                .tag(new EntityTag(Integer.toString(dokument.version()))).build();
    }

    private void veroeffentlichungPruefen(Benutzer benutzer, UUID id, JsonNode aenderung) {
        JsonNode veroeffentlicht = aenderung.path("zusatz").path("veroeffentlicht");
        if (!veroeffentlicht.isBoolean() || !veroeffentlicht.booleanValue()) {
            return;
        }
        Dokument dokument = lesen.ansicht(benutzer, id).dokument();
        if (dokument.status() != DokumentStatus.ARCHIVIERT || !dokument.bestaetigtesDokument()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
    }

    @POST
    @Path("/{id}/bestaetigen")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(value = Aktion.A8, zusaetzlich = Aktion.A7)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.BESTAETIGEN)
    @Transactional
    @Operation(summary = "Dokument bestätigen und archivieren",
            description = "Nur aus EINGANGSKORB (sonst 409 STATUS_KONFLIKT). Pflichtfelder der Art fehlen → 422 "
                    + "PFLICHTFELD_FEHLT mit felder; Partner unbekannt → 422 PARTNER_UNBEKANNT; Belegnummer einer "
                    + "eigenen Art schon vergeben → 409 BELEGNUMMER_VERGEBEN; Aufbewahrungsfrist abgelaufen ohne "
                    + "fristAbgelaufenAkzeptiert → 409 FRIST_ABGELAUFEN. Ein Feld dateiname → 400 ANFRAGE_UNGUELTIG "
                    + "(Req 3.14). Danach ARCHIVIERUNG und Auftrag ARCHIVIEREN.")
    @APIResponse(responseCode = "202", description = "Bestätigt, Archivierung eingereiht; Körper ist das Dokument "
            + "nach der Bestätigung (Req 14.9)",
            headers = @Header(name = "ETag", description = "Neue Version des Dokuments"),
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = DokumentDto.class)))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "Sperrkonflikt oder Statuskonflikt (STATUS_KONFLIKT)")
    @APIResponse(responseCode = "412", description = "If-Match passt nicht zur aktuellen Version (VERSION_KONFLIKT)")
    @APIResponse(responseCode = "428", description = "If-Match fehlt (VERSION_FEHLT)")
    public Response bestaetigen(@PathParam("id") UUID id,
                                @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch,
                                BestaetigungDto angaben) {
        aufloesung.pruefen();
        int version = version(ifMatch);
        if (angaben == null || angaben.dateiname() != null) {
            // dateiname ist nicht änderbar (Req 3.14), auch nicht als null
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Benutzer benutzer = benutzer(identitaet);
        List<SteuerAuswahlDto> auswahl = angaben.steuerMarkierungen() == null
                ? List.of() : angaben.steuerMarkierungen();
        if (auswahl.size() > 100 || auswahl.stream().anyMatch(a -> a == null || a.id() == null
                || a.version() == null || a.version() < 1)
                || auswahl.stream().map(SteuerAuswahlDto::id).distinct().count() != auswahl.size()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (!auswahl.isEmpty()) {
            berechtigung.dokumentAktion(benutzer, Aktion.A31, id);
        }
        bestaetigen.bestaetigen(benutzer, id, version, angaben.bestaetigung());
        for (SteuerAuswahlDto eintrag : auswahl) {
            SteuerMarkierung bisher = steuerMarkierungen.aktuell(id, eintrag.id());
            if (bisher.version() != eintrag.version()) {
                throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
            }
            SteuerMarkierung markierung = steuerMarkierungen.bestaetigen(id, eintrag.id(), eintrag.version(),
                    benutzer.id());
            protokoll.schreiben(new ZugriffEintrag(Optional.of(benutzer.id()), Optional.of(benutzer.rolle().name()),
                    ProtokollAktion.STEUER_MARKIERUNG_BESTAETIGEN, Optional.of(id),
                    IpAdresse.aus(anfrage.getHeader("X-Real-Ip")), ProtokollDetails.steuerMarkierung(markierung.id())));
        }
        DokumentLesen.Ansicht ansicht = lesen.ansicht(benutzer, id);
        Dokument dokument = ansicht.dokument();
        Map<String, List<String>> klassifikationswerte = klassifikationen.laden(id);
        return Response.accepted(dto(dokument, benutzer, json, ansicht.warnungen(), lesen.schwelle(), ansicht.fassungen(),
                klassifikationswerte, klassifikationVerwaltung.markierteDokumentKlassifikationen(dokument.art(),
                        klassifikationswerte, dokument.bestaetigt() != null)))
                .tag(new EntityTag(Integer.toString(dokument.version()))).build();
    }

    @POST
    @Path("/{id}/verwerfen")
    @Consumes(MediaType.APPLICATION_JSON)
    @ErfordertAktion(Aktion.A9)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.VERWERFEN)
    @Operation(summary = "Dokument verwerfen",
            description = "Nur aus EINGANGSKORB und FEHLER (sonst 409 STATUS_KONFLIKT, nichts wird gelöscht). Löscht "
                    + "alle Dateien unter eingang/ und protokolliert je Datei SHA-256 und Grund (Req 6.6, 6.7).")
    @APIResponse(responseCode = "204", description = "Verworfen")
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG")
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: Dokument kann im aktuellen Status nicht verworfen werden")
    @APIResponse(responseCode = "412", description = "If-Match passt nicht zur aktuellen Version (VERSION_KONFLIKT)")
    @APIResponse(responseCode = "428", description = "If-Match fehlt (VERSION_FEHLT)")
    public Response verwerfen(@PathParam("id") UUID id,
                              @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch,
                              VerwerfenDto angaben) {
        aufloesung.pruefen();
        int version = version(ifMatch);
        verwerfen.verwerfen(benutzer(identitaet), id, version, angaben == null ? null : angaben.grund());
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/wiederholen")
    @ErfordertAktion(Aktion.A10)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.WIEDERHOLEN)
    @Operation(summary = "Verarbeitung oder Archivierung wiederholen",
            description = "FEHLER → NEU (neue Verarbeitung), ARCHIVIERUNG_FEHLER → ARCHIVIERUNG (neue Archivierung, "
                    + "Metadaten unverändert); sonst 409 STATUS_KONFLIKT (Req 6.8, 6.13).")
    @APIResponse(responseCode = "202", description = "Neuer Auftrag eingereiht",
            headers = @Header(name = "ETag", description = "Neue Version des Dokuments"))
    @APIResponse(responseCode = "409", description = "STATUS_KONFLIKT: Dokument kann im aktuellen Status nicht wiederholt werden")
    @APIResponse(responseCode = "412", description = "If-Match passt nicht zur aktuellen Version (VERSION_KONFLIKT)")
    @APIResponse(responseCode = "428", description = "If-Match fehlt (VERSION_FEHLT)")
    public Response wiederholen(@PathParam("id") UUID id,
                                @HeaderParam(HttpHeaders.IF_MATCH) @Parameter(required = true) String ifMatch) {
        aufloesung.pruefen();
        int neu = wiederholen.wiederholen(benutzer(identitaet), id, version(ifMatch));
        return Response.accepted().tag(new EntityTag(Integer.toString(neu))).build();
    }

    @POST
    @Path("/{id}/ki-vorschlag")
    @ErfordertAktion(Aktion.A10)
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle"})
    @Protokolliert(aktion = ProtokollAktion.WIEDERHOLEN)
    @Operation(summary = "Online-Vorschlag anfordern",
            description = "Im Eingangskorb ohne, mit unvollständigem oder mit lokal vorbereitetem Vorschlag und bei "
                    + "freigegebener KI; reiht einen Auftrag für Infomaniak ein und ändert keine Dokumentfelder.")
    @APIResponse(responseCode = "202", description = "Online-Vorschlag eingereiht",
            headers = @Header(name = "ETag", description = "Unveränderte Version des Dokuments"))
    @APIResponse(responseCode = "409", description = "Statuskonflikt oder KI nicht freigegeben")
    @APIResponse(responseCode = "412", description = "If-Match passt nicht zur aktuellen Version (VERSION_KONFLIKT)")
    @APIResponse(responseCode = "428", description = "If-Match fehlt (VERSION_FEHLT)")
    public Response kiVorschlagNeuAnfordern(@PathParam("id") UUID id,
                                            @HeaderParam(HttpHeaders.IF_MATCH)
                                            @Parameter(required = true) String ifMatch) {
        aufloesung.pruefen();
        int aktuelleVersion = version(ifMatch);
        kiVorschlagNeuAnfordern.anfordern(benutzer(identitaet), id, aktuelleVersion);
        return Response.accepted().tag(new EntityTag(Integer.toString(aktuelleVersion))).build();
    }

    /**
     * Fehlt If-Match → 428; alles, was kein starkes ETag {@code "<version>"} ist (auch {@code *}, {@code W/"…"} oder
     * eine Zahl ohne Anführungszeichen), passt nie → 412.
     */
    static int version(String ifMatch) {
        return ch.urinet.archiv.gemeinsam.adapter.in.rest.Versionskopf.version(ifMatch);
    }

    @GET
    @Path("/{id}/datei")
    // JSON bleibt für die PWA verfügbar; Originale können weitere gespeicherte Medientypen tragen.
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_OCTET_STREAM, "application/pdf", "image/jpeg",
            "image/png", "image/tiff", MediaType.WILDCARD})
    @ErfordertAktion(Aktion.A2)
    @ErlaubtLesen
    @RolesAllowed({"inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle", ApiTokenScope.ROLLE_LESEN})
    @Protokolliert(aktion = ProtokollAktion.HERUNTERLADEN)
    @Operation(summary = "Datei eines Dokuments herunterladen",
            description = "Im Modus «nur Tailnet» erhalten Benutzer die gespeicherte Version nach Sichtprüfung als "
                    + "geschützten API-Stream. Bei deaktiviertem Modus erhalten Treuhänder im Privatmandanten den "
                    + "Stream; für andere Rollen gilt unverändert die vorsignierte URL für höchstens "
                    + "5 Minuten (Req 14.6). Verlangt die Anfrage ausdrücklich «Accept: application/json» (PWA), "
                    + "kommt diese Adresse als JSON mit 200. "
                    + "variante pdfa (Standard, ohne nr), original oder arbeitsfassung (nr ab 1, Standard 1). "
                    + "ansicht download (Standard, Content-Disposition attachment mit sicherem Dateinamen) oder "
                    + "vorschau (inline mit dem Typ der Datei, für die Anzeige in der Seite; nur für PDF und Bilder, "
                    + "sonst attachment). "
                    + "Unsichtbare, verworfene oder fehlende Dateien → 404 NICHT_GEFUNDEN. Ein Lese-Token (Spec 15) "
                    + "erhält immer den geschützten Stream, nie eine vorsignierte Adresse, und nur variante pdfa oder "
                    + "original mit ansicht download; arbeitsfassung und vorschau → 400 ANFRAGE_UNGUELTIG. Der Stream "
                    + "für ein Lese-Token trägt den gespeicherten Typ der Datei; fehlt dieser, gilt der anzeigbare Typ "
                    + "der Endung oder application/octet-stream. «Accept: application/octet-stream», "
                    + "der Typ der Datei oder */* sind dafür gleichwertig.")
    @APIResponse(responseCode = "200", description = "Geschützter Stream oder URL als JSON",
            content = {@Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(implementation = DownloadAdresseDto.class)),
                    @Content(mediaType = MediaType.APPLICATION_OCTET_STREAM), @Content(mediaType = MediaType.WILDCARD)})
    @APIResponse(responseCode = "302", description = "Weiterleitung auf die vorsignierte URL",
            headers = @Header(name = "Location", description = "vorsignierte URL, nur für GET"))
    @APIResponse(responseCode = "400", description = "ANFRAGE_UNGUELTIG: Variante, Ansicht oder Dateinummer ungültig")
    @APIResponse(responseCode = "429", description = "ZU_VIELE_ANFRAGEN: Anfrage- oder Streamgrenze des Lese-Tokens erreicht",
            headers = @Header(name = "Retry-After", description = "Sekunden bis zum nächsten Versuch"))
    public Response datei(@PathParam("id") UUID id, @Context HttpHeaders kopf,
                          @QueryParam("variante") @Parameter(schema = @Schema(type = SchemaType.STRING,
                                  enumeration = {"pdfa", "original", "arbeitsfassung"}, defaultValue = "pdfa"))
                          String variante,
                          @QueryParam("ansicht") @Parameter(schema = @Schema(type = SchemaType.STRING,
                                  enumeration = {"download", "vorschau"}, defaultValue = "download")) String ansicht,
                          @QueryParam("nr") @Parameter(description = "Nummer der Datei (nur original und "
                                  + "arbeitsfassung)", schema = @Schema(type = SchemaType.INTEGER, format = "int32",
                                  minimum = "1", maximum = "9999")) String nr,
                          @Context HttpServerRequest http) {
        MandantCode mandant = aufloesung.pruefen();
        DateiRolle rolle = rolle(variante);
        int nummer = nummer(rolle, nr);
        Benutzer akteur = leseBenutzer();
        Ansicht darstellung = ansicht(ansicht);
        boolean leseToken = leseToken();
        if (leseToken && (rolle == DateiRolle.ARBEITSFASSUNG || darstellung != Ansicht.DOWNLOAD)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        // Lese-Token immer als Stream (Spec 15, OD-5, Req 3.5): Token, Ablauf, Widerruf und Sicht sind in dieser
        // Anfrage geprüft; eine vorsignierte Adresse bliebe nach einem Widerruf gültig.
        if (leseToken) {
            return leseTokenStream(akteur, mandant, id, rolle, nummer, darstellung, http);
        }
        if (zugang.nurTailnet() || (akteur.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT)) {
            return geschuetzterDateiStream(akteur, mandant, id, rolle, nummer, darstellung);
        }
        VorsignierteUrl url = datei.herunterladen(akteur, mandant, id, rolle, nummer, darstellung);
        Response.ResponseBuilder antwort = alsJson(kopf)
                ? Response.ok(new DownloadAdresseDto(url.url().toString(), url.gueltigBis()))
                : Response.status(Response.Status.FOUND).location(url.url());
        return antwort.header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    private Response geschuetzterDateiStream(Benutzer akteur, MandantCode mandant, UUID id, DateiRolle rolle,
                                              int nummer, Ansicht darstellung) {
        DokumentDatei.DateiDownload download = datei.streamen(akteur, mandant, id, rolle, nummer, darstellung);
        DateiStrom strom = download.strom();
        boolean inline = darstellung == Ansicht.VORSCHAU
                && Ansicht.anzeigbarerTyp(download.schluessel()).isPresent();
        String typ = Ansicht.anzeigbarerTyp(download.schluessel()).orElse(MediaType.APPLICATION_OCTET_STREAM);
        StreamingOutput ausgabe = ziel -> {
            try (strom) {
                strom.inhalt().transferTo(ziel);
            }
        };
        return Response.ok(ausgabe, typ)
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header(HttpHeaders.CONTENT_LENGTH, strom.laenge())
                .header("Content-Disposition", (inline ? "inline" : "attachment") + "; filename=\""
                        + Ansicht.dateiname(download.schluessel()) + "\"")
                .build();
    }

    /**
     * Datei an ein Lese-Token (Spec 15, Req 3.5, 7.2): erst ein Stream-Platz des Tokens (sonst 429 {@code LAEUFT} vor
     * dem Öffnen; der Protokolleintrag dieser Anfrage wird mit der Transaktion zurückgerollt), dann Sichtprüfung und
     * Datei, gesendet in Blöcken von 64 KiB ({@code StreamLauf}, ADR-010). Platz und Speicherverbindung werden nach dem
     * Senden, beim Abbruch des Clients oder nach Leerlauf bzw. Zeitlimit frei.
     */
    private Response leseTokenStream(Benutzer akteur, MandantCode mandant, UUID id, DateiRolle rolle, int nummer,
                                     Ansicht darstellung, HttpServerRequest http) {
        LeseTokenGrenzen.Gestartet<DokumentDatei.DateiDownload> stream = leseGrenzen.streamen(
                identitaet.getPrincipal().getName(),
                () -> datei.streamen(akteur, mandant, id, rolle, nummer, darstellung),
                DokumentDatei.DateiDownload::strom, () -> {
                    if (!http.response().ended()) {
                        http.response().close();
                    }
                });
        try {
            // Scheitert danach der Commit mit dem Protokolleintrag (500), beginnt senden() nie: dann sofort freigeben
            if (transaktionen.getTransactionStatus() == Status.STATUS_ACTIVE) {
                transaktionen.registerInterposedSynchronization(LeseTokenGrenzen.freigabeOhneCommit(stream.lauf()));
            }
            StreamingOutput ausgabe = stream.lauf()::senden;
            String typ = Dateityp.fuerAuslieferung(stream.geoeffnet().mime());
            return Response.ok(ausgabe, typ)
                    .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                    .header(HttpHeaders.CONTENT_LENGTH, stream.lauf().laenge())
                    .header("Content-Disposition", "attachment; filename=\""
                            + Ansicht.dateiname(stream.geoeffnet().schluessel()) + "\"")
                    .build();
        } catch (RuntimeException e) {
            // ohne senden() gäbe erst der Leerlauf Platz und Speicherverbindung frei
            stream.lauf().abbrechen();
            throw e;
        }
    }

    @Schema(name = "DownloadAdresse", description = "Vorsignierte URL für genau eine Versions-ID (Req 14.6)")
    public record DownloadAdresseDto(
            @Schema(required = true, description = "nur für GET, bis gueltigBis ein Zugangsschlüssel") String url,
            @Schema(required = true) Instant gueltigBis) {

        @Override
        public String toString() {
            return "DownloadAdresseDto[url=***, gueltigBis=" + gueltigBis + "]";
        }
    }

    /**
     * Nur ein ausdrücklich genanntes application/json schaltet auf JSON um; ohne Accept-Kopf oder mit Platzhaltern
     * (curl, Python-Client, Browser-Navigation) bleibt die Weiterleitung. {@code q=0} heisst «nicht annehmbar»
     * (RFC 9110, 12.4.2), ein ungültiger q-Wert zählt ebenso.
     */
    static boolean alsJson(HttpHeaders kopf) {
        return kopf.getAcceptableMediaTypes().stream()
                .anyMatch(t -> !t.isWildcardType() && !t.isWildcardSubtype()
                        && t.isCompatible(MediaType.APPLICATION_JSON_TYPE) && qWert(t) > 0);
    }

    private static double qWert(MediaType typ) {
        String q = typ.getParameters().get("q");
        if (q == null) {
            return 1;
        }
        try {
            return Double.parseDouble(q.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Ansicht ansicht(String ansicht) {
        return switch (ansicht == null || ansicht.isEmpty() ? "download" : ansicht) {
            case "download" -> Ansicht.DOWNLOAD;
            case "vorschau" -> Ansicht.VORSCHAU;
            default -> throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        };
    }

    private static DateiRolle rolle(String variante) {
        return switch (variante == null || variante.isEmpty() ? "pdfa" : variante) {
            case "pdfa" -> DateiRolle.PDFA;
            case "original" -> DateiRolle.ORIGINAL;
            case "arbeitsfassung" -> DateiRolle.ARBEITSFASSUNG;
            default -> throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        };
    }

    private static int nummer(DateiRolle rolle, String nr) {
        boolean ohne = nr == null || nr.isEmpty();
        if (rolle == DateiRolle.PDFA) {
            if (!ohne) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            return 0;
        }
        if (ohne) {
            return 1;
        }
        try {
            int nummer = Integer.parseInt(nr);
            if (nummer >= 1 && nummer <= 9999) {
                return nummer;
            }
        } catch (NumberFormatException e) {
            // unten als ungültig gemeldet
        }
        throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
    }

    /**
     * Beträge als BigDecimal, nie über double (Regel 9); streng wie der Prüfer der Zusatzwerte: doppelte Schlüssel
     * sind ungültig, statt dass der letzte still gewinnt (Review PR #95).
     */
    private ObjectReader leser() {
        return json.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    }

    /** Ein JSON-Objekt mit mindestens einem bekannten Feld; sonst 400. */
    /**
     * A8 gehört als Recht vor {@code If-Match} (design.md «Berechtigung», 403 vor 428/412). Ein unlesbarer Körper
     * braucht kein A8; er scheitert erst im Anwendungsfall nach 404, 428/412 und 409 mit 400 (Review PR #67, S1).
     */
    private boolean betrifftA8(String inhalt) {
        if (inhalt == null || inhalt.isBlank()) {
            return false;
        }
        try {
            JsonNode k = leser().readTree(inhalt);
            return k != null && k.isObject() && Aenderung.NUR_A8.stream().anyMatch(k::has);
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    private JsonNode knoten(String inhalt) {
        JsonNode knoten;
        try {
            knoten = inhalt == null || inhalt.isBlank() ? null : leser().readTree(inhalt);
        } catch (JsonProcessingException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (knoten == null || !knoten.isObject() || knoten.isEmpty()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        for (var namen = knoten.fieldNames(); namen.hasNext(); ) {
            String name = namen.next();
            if (!Aenderung.FELDER.contains(name) && !GRUND.equals(name)) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
        }
        return knoten;
    }

    private Aenderung aenderung(JsonNode knoten) {
        DokumentAenderungDto d;
        try {
            d = leser().treeToValue(knoten, DokumentAenderungDto.class);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Set<String> gesetzt = new HashSet<>();
        knoten.fieldNames().forEachRemaining(gesetzt::add);
        gesetzt.remove(GRUND);
        JsonNode zusatz = d.zusatz() == null || d.zusatz().isNull() ? null : d.zusatz();
        if (zusatz != null && !zusatz.isObject()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Set<String> zusatzFelder = new HashSet<>();
        if (zusatz != null) {
            zusatz.fields().forEachRemaining(e -> {
                JsonNode w = e.getValue();
                if (!(w.isNull() || w.isTextual() && w.asText().isEmpty() || w.isContainerNode() && w.isEmpty())) {
                    zusatzFelder.add(e.getKey());
                }
            });
        }
        if (gesetzt.contains(Aenderung.KLASSIFIKATIONEN) && d.klassifikationen() == null) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        String grund = d.grund();
        if (grund != null && grund.length() > DokumentAendern.GRUND_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return new Aenderung(gesetzt, text(d.art()), text(d.titel()), d.datum(), d.partnerId(), text(d.projekt()),
                d.tags(), text(d.vertraulichkeit()), text(d.personBenutzer()), d.geschaeftsjahr(),
                text(d.belegnummer()), text(d.richtung()), d.betrag(), text(d.waehrung()), d.faelligkeit(),
                text(d.qrReferenz()), text(d.konto()), d.gueltigAb(), d.gueltigBis(), text(d.kuendigungsfrist()),
                d.naechsteFrist(), ZusatzJson.text(zusatz), zusatzFelder, grund,
                klassifikationen(d.klassifikationen()));
    }

    /** Ein leerer Text leert das Feld wie {@code null}. */
    private static String text(String wert) {
        return wert == null || wert.isBlank() ? null : wert;
    }

    /** Leser an einem {@link ErlaubtLesen}-Endpunkt: Lese-Token mit Inhaber-Sicht, sonst die Archiv-Rolle. */
    private Benutzer leseBenutzer() {
        return LeseToken.benutzer(identitaet.getPrincipal().getName(),
                identitaet.getAttribute(TokenIdentitaet.SCOPE), identitaet.getRoles());
    }

    private boolean leseToken() {
        return LeseToken.ist(identitaet.getAttribute(TokenIdentitaet.SCOPE));
    }

    /** Der ZugangFilter hat Rolle und Benutzer-ID schon geprüft (sonst 403). */
    static Benutzer benutzer(SecurityIdentity identitaet) {
        return new Benutzer(identitaet.getPrincipal().getName(),
                Rolle.ausRealmRollen(identitaet.getRoles()).orElseThrow());
    }

    static DokumentDto dto(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                           List<Fassung> fassungen, Map<String, List<String>> klassifikationen,
                           List<String> klassifikationenUngueltig) {
        return dto(d, benutzer, json, warnungen, schwelle, fassungen, klassifikationen, klassifikationenUngueltig, null);
    }

    private static DokumentDto dto(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                           List<Fassung> fassungen, Map<String, List<String>> klassifikationen,
                           List<String> klassifikationenUngueltig, List<WissensseitenVerweisDto> wissensseiten) {
        return dto(d, benutzer, json, warnungen, schwelle, fassungen, klassifikationen, klassifikationenUngueltig,
                wissensseiten, List.of(), null);
    }

    static DokumentDto dtoImEingangskorb(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                                         Map<String, List<String>> klassifikationen,
                                         List<String> klassifikationenUngueltig,
                                         List<Scanqualitaet.Vermerk> seitenvermerke) {
        return dtoImEingangskorb(d, benutzer, json, warnungen, schwelle, klassifikationen,
                klassifikationenUngueltig, seitenvermerke, null);
    }

    static DokumentDto dtoImEingangskorb(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                                         Map<String, List<String>> klassifikationen,
                                         List<String> klassifikationenUngueltig,
                                         List<Scanqualitaet.Vermerk> seitenvermerke, List<String> probeFelder) {
        return dtoImEingangskorb(d, benutzer, json, warnungen, schwelle, klassifikationen,
                klassifikationenUngueltig, seitenvermerke, probeFelder, null);
    }

    static DokumentDto dtoImEingangskorb(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen,
                                         BigDecimal schwelle, Map<String, List<String>> klassifikationen,
                                         List<String> klassifikationenUngueltig,
                                         List<Scanqualitaet.Vermerk> seitenvermerke, List<String> probeFelder,
                                         Klassifizierungszustand lokalerKlassifizierungszustand) {
        return dto(d, benutzer, json, warnungen, schwelle, List.of(), klassifikationen, klassifikationenUngueltig,
                null, seitenvermerke, probeFelder, lokalerKlassifizierungszustand, true);
    }

    private static DokumentDto dto(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                           List<Fassung> fassungen, Map<String, List<String>> klassifikationen,
                           List<String> klassifikationenUngueltig, List<WissensseitenVerweisDto> wissensseiten,
                           List<Scanqualitaet.Vermerk> seitenvermerke, List<String> probeFelder) {
        return dto(d, benutzer, json, warnungen, schwelle, fassungen, klassifikationen, klassifikationenUngueltig,
                wissensseiten, seitenvermerke, probeFelder, null, false);
    }

    private static DokumentDto dto(Dokument d, Benutzer benutzer, ObjectMapper json, List<Warnung> warnungen, BigDecimal schwelle,
                           List<Fassung> fassungen, Map<String, List<String>> klassifikationen,
                           List<String> klassifikationenUngueltig, List<WissensseitenVerweisDto> wissensseiten,
                           List<Scanqualitaet.Vermerk> seitenvermerke, List<String> probeFelder,
                           Klassifizierungszustand lokalerKlassifizierungszustand, boolean eingangskorbAntwort) {
        boolean eingangskorb = DokumentStatus.EINGANGSKORB_STATUS.contains(d.status());
        JsonNode vorschlag = eingangskorb
                ? VorschlagAntwortFilter.ohneQrCode(lesenJson(d, d.kiVorschlag(), "ki_vorschlag", json)) : null;
        JsonNode sicherheit = eingangskorb ? lesenJson(d, d.kiSicherheit(), "ki_sicherheit", json) : null;
        if (!Rechtematrix.ergebnis(benutzer.rolle(), Aktion.A31).zugaenglich()
                || !Rechtematrix.ergebnis(benutzer.rolle(), Aktion.A7).zugaenglich()) {
            vorschlag = SteuerVorschlagFilter.ohneSteuerdaten(vorschlag);
            sicherheit = SteuerVorschlagFilter.ohneSteuerdaten(sicherheit);
        }
        List<String> unsicher = eingangskorb
                ? unsicher(vorschlag, sicherheit, schwelle)
                : List.of();
        return new DokumentDto(d.id(), d.art(), d.titel(), d.datum(), d.eingang(), d.quelle(), d.tags(),
                d.wirksameVertraulichkeit(), d.status().name(), d.bestaetigt(), d.geschaeftsjahr(), d.aufbewahrenBis(),
                d.sperreBis(), d.fristAbgelaufen(), lesenJson(d, d.zusatz(), "zusatz", json), d.version(),
                warnungen.stream().map(WarnungDto::aus).toList(), d.fehler(), d.pdfaFehlt(), d.seiten(),
                d.partnerId(), d.partnerName(), vorschlag, probeFelder, unsicher, d.projekt(), d.personBenutzer(), d.dateiname(),
                FinanzDto.aus(d.finanz()), VertragDto.aus(d.vertrag()),
                fassungen.stream().map(VersionDto::aus).toList(), klassifikationen, klassifikationenUngueltig,
                wissensseiten, d.stapelId(), d.stapelVon(), d.stapelBis(), seitenvermerke.stream()
                        .map(v -> new SeitenvermerkDto(v.seite(), v.grund().name(), v.wert())).toList(),
                d.lokalesModell(), eingangskorbAntwort ? d.lokalBereitgestelltAm() : null,
                lokalerKlassifizierungszustand);
    }

    static Map<String, List<String>> klassifikationen(Map<String, List<String>> eingabe) {
        if (eingabe == null) {
            return Map.of();
        }
        if (eingabe.size() > KLASSIFIKATIONEN_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Map<String, List<String>> kopie = new HashMap<>();
        eingabe.forEach((code, werte) -> {
            if (code == null || code.length() > KLASSIFIKATION_CODE_MAX || werte == null
                    || werte.size() > KLASSIFIKATION_WERTE_MAX
                    || werte.stream().anyMatch(wert -> wert == null || wert.length() > KLASSIFIKATION_WERT_MAX)) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            kopie.put(code, List.copyOf(werte));
        });
        return Map.copyOf(kopie);
    }

    // Vorgeschlagen ist jedes Feld mit Wert; die Sicherheit steht in ki_sicherheit, sonst im Vorschlag selbst
    static List<String> unsicher(JsonNode vorschlag, JsonNode sicherheit, BigDecimal schwelle) {
        if (vorschlag == null && sicherheit == null) {
            return List.of();
        }
        Set<String> vorgeschlagen = new HashSet<>();
        if (vorschlag != null && vorschlag.isObject()) {
            vorschlag.properties().forEach(feld -> {
                if (!Set.of(SICHERHEIT, "herkunft", "bittePruefen", "qr", "qrCode").contains(feld.getKey())
                        && !feld.getValue().isNull()) {
                    vorgeschlagen.add(feld.getKey());
                }
            });
        }
        JsonNode quelle = sicherheit != null ? sicherheit : vorschlag == null ? null : vorschlag.get(SICHERHEIT);
        Map<String, BigDecimal> werte = new HashMap<>();
        if (quelle != null && quelle.isObject()) {
            quelle.properties().forEach(feld -> werte.put(feld.getKey(),
                    feld.getValue().isNumber() ? feld.getValue().decimalValue() : null));
        }
        TreeSet<String> unsicher = new TreeSet<>(KiSicherheit.unsicher(vorgeschlagen, werte, schwelle));
        JsonNode explizitZuPruefen = vorschlag == null ? null : vorschlag.get("bittePruefen");
        if (explizitZuPruefen != null && explizitZuPruefen.isArray()) {
            explizitZuPruefen.elements().forEachRemaining(feld -> {
                if (feld.isTextual() && vorgeschlagen.contains(feld.textValue())) {
                    unsicher.add(feld.textValue());
                }
            });
        }
        return List.copyOf(unsicher);
    }

    static JsonNode lesenJson(Dokument d, String wert, String spalte, ObjectMapper json) {
        if (wert == null) {
            return null;
        }
        try {
            return json.readTree(wert);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(spalte + " des Dokuments " + d.id() + " ist kein JSON", e);
        }
    }
}
