package ch.urinet.archiv.gemeinsam;

import ch.urinet.archiv.SzenarienShards;
import ch.urinet.archiv.sicherheit.EndpunktWaechterTest;
import io.cucumber.gherkin.GherkinParser;
import io.cucumber.messages.types.FeatureChild;
import io.cucumber.messages.types.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regel «nur Spec» ({@code .github/scripts/nur-spec.py}): Bei reinen Spec-Anpassungen läuft in ci.yml nur der Job
 * «Spec-Prüfungen», und der Deploy-Nachweis erbt den des Vorgängers (entschieden von Fabian am 13.11.2026). Nur
 * .md-Dateien unter .kiro/ oder docs/ zählen, bei Umbenennungen beide Pfade; im Zweifel voller Lauf.
 */
class NurSpecTest {

    private static final Path REPO = GemeinsamSchritte.REPO;
    private static final Path SKRIPT = REPO.resolve(".github/scripts/nur-spec.py");
    private static final Path ENDPOINT_INVENTAR = REPO.resolve("docs/sicherheit/endpunkt-inventar.md");
    private static final String NULL = "0".repeat(40);
    private static final Pattern REQUIREMENT_TAG = Pattern.compile("@req-\\d+\\.\\d+");
    private static final Set<String> RESSOURCEN_MIT_DOKUMENTDATEN = Set.of(
            "AenderungFeedResource", "ChatAuswertungResource", "ChatResource", "DokumentGeneratorResource",
            "DokumentResource", "DokumentUploadResource", "DokumentVorschauResource", "DublettenResource",
            "EingangskorbResource", "ExportResource", "LueckenberichtResource", "OeffentlicherChatResource",
            "OeffentlicherWissenschatResource", "PruefsummenResource",
            "StapelResource", "SteuerExportResource", "SteuerJahresfreigabeResource", "SteuerMappeResource",
            "SteuerMarkierungResource",
            "SteuerMappeStatusResource", "SteuerNachlaufResource", "SteuerUebersichtResource", "SucheResource",
            "VollstaendigkeitResource", "WebseitenLesenResource", "WissenEntwurfResource", "KlassifizierungResource",
            "WissenExportResource", "WissenImportResource", "WissenIngestResource", "WissenLintResource",
            "WissensquelleResource", "WissensquellenResource", "WissensseiteResource", "BelegnummerAliasResource");
    private static final Set<String> RESSOURCEN_OHNE_DOKUMENTDATEN = Set.of(
            "ApiTokenResource", "ArtKlassifikationResource", "BrandingResource", "FunktionenResource", "ImportResource",
            "KonfigurationVersionResource", "MailAbsenderResource", "MandantEinstellungenResource", "RollenResource",
            "StartseiteResource", "TrennblattResource", "WissenEinstellungenResource", "ZugangResource");
    private static final Set<String> RESSOURCEN_GEMISCHT = Set.of(
            "BenutzerResource", "DokumentartResource", "KlassifikationResource", "KontaktResource",
            "KonfigurationsdateiResource", "ProtokollResource", "QuellenResource", "RegelResource",
            "WebseitenErfassungResource");

    private record Endpunkt(String methode, String pfad) {
    }

    private static final Map<Endpunkt, String> LAUFZEITTEST_NACH_ENDPUNKT = Map.ofEntries(
            Map.entry(new Endpunkt("PUT", "/api/v1/chat/laeufe/{laufId}/bewertung"),
                    "`chat/chat-steuer-bewertung.feature (@req-15.3, @req-15.4)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}/vorschau"),
                    "`dokument/eingangskorb.feature (@req-8.1, @req-10.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/eingangskorb"),
                    "`dokument/eingangskorb.feature (@req-8.1, @req-7.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensbasis/einstellungen"),
                    "`MandantEinstellungenResourceTest.wissenWirdVersioniertUndVonBeidenSchnittstellenVerwendet`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/wissensbasis/einstellungen"),
                    "`MandantEinstellungenResourceTest.wissenWirdVersioniertUndVonBeidenSchnittstellenVerwendet`"),
            Map.entry(new Endpunkt("POST", "/public/v1/chat"),
                    "`integration/oeffentlicher-chat.feature (@req-6.1)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/wissen/chat"),
                    "`wissen/oeffentlicher-wissenschat.feature (@req-21.6, @req-21.8)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/dokumentarten"),
                    "`sicherheit/mandanten-isolation.feature (@req-1.4, @req-9.1)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/eingangskorb"),
                    "`integration/webseiten-erfassung.feature (@req-10.8)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/dokumente/{id}/datei"),
                    "`integration/webseiten-erfassung.feature (@req-10.8)`"),
            Map.entry(new Endpunkt("PATCH", "/public/v1/erfassung/dokumente/{id}"),
                    "`integration/webseiten-pflege.feature (@req-10.5, @req-10.9)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/erfassung/dokumente/{id}/bestaetigen"),
                    "`integration/webseiten-pflege.feature (@req-10.5)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/erfassung/dokumente/{id}/veroeffentlichen"),
                    "`integration/webseiten-pflege.feature (@req-10.6, @req-10.9)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/erfassung/dokumente/{id}/zurueckziehen"),
                    "`integration/webseiten-pflege.feature (@req-10.6, @req-10.9)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/erfassung/dokumente/{id}/wiederholen"),
                    "`integration/webseiten-pflege.feature (@req-10.8)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/konfiguration"),
                    "`konfiguration/mandantenisolation.feature (@req-9.3)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/konfiguration"),
                    "`konfiguration/konfigurationsdatei.feature (@req-6.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/konfiguration/pruefen"),
                    "`konfiguration/konfigurationsdatei.feature (@req-6.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/konfiguration/vergleichen"),
                    "`konfiguration/konfigurationsdatei.feature (@req-6.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/konfiguration/ki-texte"),
                    "`konfiguration/mandantenisolation.feature (@req-9.3)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/konfiguration/ki-texte"),
                    "`konfiguration/konfigurationsdatei.feature (@req-7.1, @req-7.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/konfiguration/versionen"),
                    "`konfiguration/mandantenisolation.feature (@req-9.3)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/konfiguration/versionen/{nummer}"),
                    "`konfiguration/mandantenisolation.feature (@req-9.3)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/mandant/funktionen"),
                    "`konfiguration/suche-funktionen.feature (@req-8.8)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/protokoll"),
                    "`protokoll/protokoll-einsicht.feature (@req-2.19, @req-10.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/protokoll/benutzer"),
                    "`protokoll/protokoll-einsicht.feature (@req-2.19); "
                            + "protokoll/protokoll-einsicht.feature (@req-10.10)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/protokoll/auskunft"),
                    "`protokoll/protokoll-einsicht.feature (@req-2.19, @req-10.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/protokoll/benutzer/{benutzer}/austritt"),
                    "`protokoll/protokoll-einsicht.feature (@req-2.19); "
                            + "protokoll/protokoll-einsicht.feature (@req-10.10)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/stapel"),
                    "`produktivimport/stapel-web.feature (@req-5.7, @req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/stapel/{id}"),
                    "`produktivimport/stapel-web.feature (@req-5.7, @req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/stapel/{id}/seiten/{nummer}/vorschau"),
                    "`produktivimport/stapel-web.feature (@req-5.7, @req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer/uebersicht/{jahr}"),
                    "`steuerunterlagen/markierungen.feature (@req-4.1, @req-8.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer/uebersicht/verfuegbar"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuerjahre/{jahr}/export/csv"),
                    "`steuerunterlagen/markierungen.feature (@req-5.1, @req-8.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuerjahre/{jahr}/export/xlsx"),
                    "`steuerunterlagen/markierungen.feature (@req-5.1, @req-8.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensbasis/lint"),
                    "`wissen/lint.feature (@req-10.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensentwuerfe"),
                    "`wissen/sichtbarkeit-rechte.feature (@req-11.5, @req-18.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensentwuerfe/{id}"),
                    "`wissen/manueller-entwurf.feature (@req-6.3, @req-12.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe"),
                    "`wissen/manueller-entwurf.feature (@req-6.2, @req-12.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/analyse"),
                    "`wissen/chat-analyse.feature (@req-12.4)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/import"),
                    "`wissen/import.feature (@req-19.17)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/{entwurfId}/abschnitte/{nr}/wiederholen"),
                    "`wissen/ingest.feature (@req-5.3, @req-5.8)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/{entwurfId}/aenderungen/{nr}/annehmen"),
                    "`wissen/manueller-entwurf.feature (@req-6.3, @req-6.4)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/{entwurfId}/aenderungen/{nr}/neu-erzeugen"),
                    "`wissen/manueller-entwurf.feature (@req-6.6)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/{entwurfId}/aenderungen/{nr}/verwerfen"),
                    "`wissen/import.feature (@req-19.17)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensseiten/{id}/quelle-geprueft"),
                    "`wissen/quelldokumente.feature (@req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/aenderungen"),
                    "`integration/webseiten-feed.feature (@req-14.1)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/aenderungen"),
                    "`integration/webseiten-feed.feature (@req-14.2)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/dokumente/{id}/datei"),
                    "`integration/webseiten-lesen.feature (@req-5.4)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/filter"),
                    "`integration/webseiten-lesen.feature (@req-5.8)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/suche"),
                    "`integration/webseiten-lesen.feature (@req-5.1)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/umleitung"),
                    "`integration/webseiten-lesen.feature (@req-5.3, @req-5.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/branding"),
                    "`verwaltung/einstellungen-rest.feature (@req-2.12)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/belegnummer-aliase"),
                    "`produktivimport/dubletten.feature (@req-11.3)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/dokumente/belegnummer-aliase"),
                    "`produktivimport/dubletten.feature (@req-11.3, @alias-put-fremdmandant)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/dokumente/belegnummer-aliase/{art}/{alias}"),
                    "`produktivimport/dubletten.feature (@req-11.3)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dubletten"),
                    "`produktivimport/dubletten.feature (@req-11.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dubletten/beziehungen"),
                    "`produktivimport/dubletten.feature (@req-11.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/rollen"),
                    "`VerwaltungCacheHttpTest.rollenListeZeigtNurMandantenrollenMitRechtenAusDerMatrix`"),
            Map.entry(new Endpunkt("GET", "/api/v1/einstellungen/mail-absender"),
                    "`integration/mail-absender-einstellungen.feature (@req-16.6)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/einstellungen/mail-absender"),
                    "`integration/mail-absender-einstellungen.feature (@req-16.6)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/einstellungen/mail-absender"),
                    "`integration/mail-absender-einstellungen.feature (@req-16.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/ich/startseite"),
                    "`startseite/startseite.feature (@req-5.4)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/ich/startseite"),
                    "`startseite/startseite.feature (@req-6.1)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/ich/startseite"),
                    "`startseite/startseite.feature (@req-4.4)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/importe"),
                    "`importe/uebernahme.feature (@req-13.8)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/importe/crm"),
                    "`importe/csv-import.feature (@req-13.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/importe/crm/zuordnung"),
                    "`importe/csv-import.feature (@req-13.2)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/importe/crm/zuordnung"),
                    "`importe/csv-import.feature (@req-13.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/importe/{id}"),
                    "`importe/uebernahme.feature (@req-13.7)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/importe/{id}/uebernehmen"),
                    "`importe/uebernahme.feature (@req-13.7)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/mandant/einstellungen"),
                    "`verwaltung/einstellungen-rest.feature (@req-2.1)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/mandant/einstellungen"),
                    "`verwaltung/einstellungen-rest.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/mandant/einstellungen/vorschau"),
                    "`verwaltung/einstellungen-rest.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/mandant/einstellungen/zuruecksetzen"),
                    "`verwaltung/einstellungen-rest.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/regeln"),
                    "`konfiguration/regeln.feature (@req-7.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/regeln"),
                    "`konfiguration/regeln.feature (@req-5.6)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/regeln/{code}"),
                    "`konfiguration/regeln.feature (@req-5.6)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/regeln/{code}"),
                    "`konfiguration/regeln.feature (@req-7.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/steuer-nachlaeufe"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer-nachlaeufe/dokumente/{id}/vorschlaege"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("POST",
                    "/api/v1/steuer-nachlaeufe/dokumente/{id}/vorschlaege/{auftragId}/{position}/korrigieren"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer-nachlaeufe/{auftragId}"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("POST", "/api/v1/steuer-nachlaeufe/{auftragId}/fortsetzen"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}/steuer-markierungen/{markierungId}"),
                    "`SteuerNachlaufIsolationTest.vorschlaegeUndNachlaufSindMandantengetrenntUndNurFuerBerechtigte`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}/steuer-markierungen"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}/steuer-markierungen/{markierungId}/historie"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensbasis/embeddings"),
                    "`wissen/suche.feature (@req-9.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/berichte/luecken"),
                    "`RegelnSchritte (@req-5.4)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/chat/auswertung"),
                    "`chat/chat-auswertung.feature (@req-15.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/chat/auswertung/export"),
                    "`chat/chat-auswertung.feature (@req-15.5, @req-15.6); "
                            + "chat/chat-steuer-bewertung.feature (@req-15.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumentarten"),
                    "`dokumentart/verwaltung.feature (@req-9.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumentarten"),
                    "`dokumentart/verwaltung.feature (@req-9.1)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/dokumentarten/{code}"),
                    "`dokumentart/verwaltung.feature (@req-9.1)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/dokumentarten/{code}"),
                    "`dokumentart/verwaltung.feature (@req-9.1, @req-9.4)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumente/{id}/datei"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/steuer-markierungen"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/dokumente/{id}/steuer-markierungen/mehrfach"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/dokumente/{id}/steuer-markierungen/{markierungId}"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/steuer-markierungen/{markierungId}/ablehnen"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/steuer-markierungen/{markierungId}/bestaetigen"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/wissen-ingest"),
                    "`wissen/ingest.feature (@req-5.2, @req-5.7)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/pruefsummen"),
                    "`QuellenSchritte (@req-10.6)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/dokumente/{id}/wissensquelle"),
                    "`wissen/markierung.feature (@req-20.3)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/kontakte"),
                    "`kontakt/kontakte.feature (@req-2.6, @req-1.2); "
                            + "kontakt/kontakte-pflegen.feature (@req-17.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/klassifikationen/{code}/werte"),
                    "`konfiguration/klassifikationen.feature (@req-3.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/kontakte"),
                    "`kontakt/kontakte.feature (@req-2.18); kontakt/kontakte-pflegen.feature (@req-2.18)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/klassifikationen"),
                    "`konfiguration/klassifikationen.feature (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/klassifikationen"),
                    "`konfiguration/klassifikationen.feature (@req-1.2)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/klassifikationen/{code}"),
                    "`konfiguration/klassifikationen.feature (@req-1.3)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/klassifikationen/{code}"),
                    "`konfiguration/klassifikationen.feature (@req-3.3)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/klassifikationen/{code}/werte/{wert}"),
                    "`konfiguration/klassifikationen.feature (@req-1.3, @req-3.3)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/klassifikationen/{code}/werte/{wert}"),
                    "`konfiguration/klassifikationen.feature (@req-3.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumentarten/{art}/klassifikationen"),
                    "`konfiguration/klassifikationen.feature (@req-3.4)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/dokumentarten/{art}/klassifikationen"),
                    "`MandantenIsolationTest.konfigurationsRessourcenSindWieUnbekannteIDsIsoliert`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
                    "`konfiguration/klassifikationen.feature (@req-1.3)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/dokumentarten/{art}/klassifikationen/{code}"),
                    "`konfiguration/klassifikationen.feature (@req-3.3, @req-1.7)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/kontakte/liste"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.3, @req-17.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/kontakte/treffer"),
                    "`sicherheit/lesezugriff/kontakte.feature (@req-3.7)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/kontakte/{kontaktId}"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.3, @req-17.5)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/kontakte/{kontaktId}"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.6, @req-17.10)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/kontakte/{kontaktId}/aktiv"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.6, @req-17.10, @req-17.15)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/kontakte/{kontaktId}/inaktiv"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.6, @req-17.10, @req-17.11)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/kontakte/{kontaktId}/verweise"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.3, @req-17.6)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/kontakte/{kontaktId}/zusammenfuehren"),
                    "`kontakt/kontakte-pflegen.feature (@req-17.6, @req-17.7, @req-17.10)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/quellen"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/quellen/{code}/laeufe"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/vollstaendigkeit"),
                    "`VollstaendigkeitResourceTest.rechtePersistenzUndProtokollierung`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/vollstaendigkeit/{regel}/{jahr}/luecken/{schluessel}"),
                    "`VollstaendigkeitResourceTest.rechtePersistenzUndProtokollierung`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/vollstaendigkeit/{regel}/{jahr}/luecken/{schluessel}"),
                    "`VollstaendigkeitResourceTest.rechtePersistenzUndProtokollierung`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissen/quellen"),
                    "`DokumentJahresfreigabeEndpunktSchritte (@req-2.32)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/wissensquelle"),
                    "`wissen/markierung.feature (@req-20.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensbasis/exporte"),
                    "`wissen/adapter/out/okf/OkfExportDatenTest`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensbasis/exporte/{id}"),
                    "`wissen/adapter/out/okf/OkfExportDatenTest`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensentwuerfe/{id}/neu-pruefen"),
                    "`WissenImportSchritte (@req-19.29)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}/versionen"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}/versionen/{nummer}"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}/diff"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}/eingehend"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensseiten/{id}/webseitenfreigabe"),
                    "`konfiguration/MandantenIsolationTest.wissensseitenBleibenBeimMandantenAusDerAnmeldung`"),
            Map.entry(new Endpunkt("POST", "/api/v1/wissensseiten/{id}/webseitenfreigabe"),
                    "`konfiguration/MandantenIsolationTest.wissensseitenBleibenBeimMandantenAusDerAnmeldung`"),
            Map.entry(new Endpunkt("POST", "/api/v1/steuerjahre/{jahr}/mappen"),
                    "`steuerunterlagen/mappe.feature (@req-6.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuerjahre/{jahr}/mappen/{id}"),
                    "`steuerunterlagen/mappe.feature (@req-6.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuerjahre/{jahr}/mappen/{id}/download"),
                    "`steuerunterlagen/mappe.feature (@req-6.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer-mappen/{id}"),
                    "`steuerunterlagen/mappe.feature (@req-6.5)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/steuer/uebersicht/{jahr}/mehrfach"),
                    "`steuerunterlagen/markierungen.feature (@req-8.5, @req-9.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/exporte"),
                    "`export/jahresexport.feature (@req-7.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/exporte"),
                    "`export/jahresexport.feature (@req-7.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/exporte/{id}"),
                    "`export/jahresexport.feature (@req-7.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/exporte/{id}/datei"),
                    "`export/jahresexport.feature (@req-7.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/wissensbasis/log"),
                    "`WissenLesenSchritte (@req-3.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/api-tokens"),
                    "`sicherheit/api-tokens.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/klassifizierung/abholen"),
                    "`ZugangFilterScopeTest.klassifizierungsEndpunktErlaubtNurDenEigenenScope`, "
                            + "`KlassifizierungZugangHttpTest.antwortenFuerZugangswegeUndPfadschreibweisen`"),
            Map.entry(new Endpunkt("POST", "/api/v1/eingangskorb/{id}/lokale-klassifizierung-zuruecksetzen"),
                    "`produktivimport/klassifizierung-sperre.feature (@req-18.20)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/klassifizierung/{sperre}/seiten/{nr}"),
                    "`PanacheKlassifizierungTest.abholungIstMandantengebundenLiefertQrWerteUndNieDasOriginal`, "
                            + "`KlassifizierungVerwaltenTest.abgelaufeneOderFremdeSperreWirdNichtZurueckgeschrieben`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/klassifizierung/{sperre}/vorschlag"),
                    "`KlassifizierungVerwaltenTest.abweichendePromptOderSchemaversionWirdVorSperrenpruefungAbgelehnt`, "
                            + "`KlassifizierungVerwaltenTest.ungueltigeVorschlagsdateiAntwortet422OhneSpeichern`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/klassifizierung/{sperre}"),
                    "`PanacheKlassifizierungTest.abgelaufeneSperreWirdNeuErteiltAberNieVerlaengert`, "
                            + "`ZugangFilterScopeTest.klassifizierungsEndpunktErlaubtNurDenEigenenScope`"),
            Map.entry(new Endpunkt("GET", "/api/v1/verwaltung/zugang"),
                    "`sicherheit/zugang/schalter.feature (@req-6.1, @req-6.2)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/verwaltung/zugang"),
                    "`sicherheit/zugang/schalter.feature (@req-6.1, @req-6.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/api-tokens"),
                    "`sicherheit/api-tokens.feature (@req-2.5, @req-2.20)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/api-tokens/{tokenId}"),
                    "`sicherheit/api-tokens.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/api-tokens/{tokenId}/gueltig-bis"),
                    "`sicherheit/api-tokens.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/api-tokens/{tokenId}/gueltig-bis"),
                    "`sicherheit/api-tokens.feature (@req-2.5)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/benutzer"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/benutzer/antraege"),
                    "`VerwaltungIsolationTest.fremdeAntraegeUndProtokolleBleibenImEigenenMandanten`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/antraege/{antragId}/ablehnen"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.11, @req-4.11)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/antraege/{antragId}/bestaetigen"),
                    "`verwaltung/benutzer-verwalten.feature (@req-4.11)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/antraege/{antragId}/zurueckziehen"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.11)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/benutzer/{benutzerId}"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.1)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/benutzer/{benutzerId}"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.18)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/deaktivieren"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.9)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/einladung"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.6)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/entsperren"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.8)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/benutzer/{benutzerId}/google-verknuepfung"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.15)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/loeschen"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.11)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/benutzer/{benutzerId}/loeschvorschau"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.11)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/reaktivieren"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.9)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/benutzer/{benutzerId}/rechte"),
                    "`verwaltung/benutzer-verwalten.feature (@req-4.12)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/benutzer/{benutzerId}/rolle"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.18, @req-4.5)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/sperren"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.8)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/benutzer/{benutzerId}/zugang-zuruecksetzen"),
                    "`verwaltung/benutzer-verwalten.feature (@req-3.13, @req-3.19)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente"),
                    "`dokument/upload.feature (@req-3.1, @req-3.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/generator"),
                    "`dokument/generator.feature (@req-11.1)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/dokumente/{id}"),
                    "`dokument/aendern.feature (@req-10.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/bestaetigen"),
                    "`dokument/bestaetigen.feature (@req-8.2)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/verwerfen"),
                    "`dokument/verwerfen.feature (@req-6.6)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/wiederholen"),
                    "`dokument/wiederholen.feature (@req-6.13)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dokumente/{id}/ki-vorschlag"),
                    "`dokument/wiederholen.feature (@req-8.15)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/quellen"),
                    "`produktivimport/quellen.feature (@req-10.1)`"),
            Map.entry(new Endpunkt("PATCH", "/api/v1/quellen/{code}"),
                    "`produktivimport/quellen.feature (@req-10.1)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/quellen/{code}/geheimnis"),
                    "`produktivimport/quellen.feature (@req-10.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/quellen/{code}/laeufe"),
                    "`produktivimport/quellen.feature (@req-10.3, @req-10.4)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/quellen/laeufe/{laufId}/abschliessen"),
                    "`produktivimport/quellen.feature (@req-10.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/stapel/{id}/als-ein-dokument"),
                    "`produktivimport/stapel-web.feature (@req-15.2, @req-3.9)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/stapel/{id}/neu-analysieren"),
                    "`produktivimport/stapel-web.feature (@req-15.2, @req-3.9)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/trennblaetter"),
                    "`produktivimport/trennblaetter.feature (@req-6.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/dubletten/{id}/entscheiden"),
                    "`produktivimport/dubletten.feature (@req-11.6)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/steuer/jahresfreigaben"),
                    "`steuerunterlagen/jahresfreigabe-rest.feature (@req-8.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/steuer/jahresfreigaben"),
                    "`steuerunterlagen/jahresfreigabe-rest.feature (@req-8.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/steuer/jahresfreigaben/{jahr}/{treuhaenderId}/widerrufen"),
                    "`steuerunterlagen/jahresfreigabe-rest.feature (@req-8.3)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/chat"),
                    "`chat/agent.feature (@req-3.7, @req-4.2, @req-5.3)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/chat/gespraeche"),
                    "`wissen/wissenschat.feature (@req-21.1)`"),
            Map.entry(new Endpunkt("POST", "/api/v1/chat/gespraeche"),
                    "`wissen/wissenschat.feature (@req-21.1)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/chat/gespraeche/{id}"),
                    "`wissen/wissenschat.feature (@req-21.1)`"),
            Map.entry(new Endpunkt("DELETE", "/api/v1/chat/nachrichten/{id}/bewertung"),
                    "`chat/chat-bewertungen.feature (@req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/api/v1/chat/nachrichten/{id}/bewertung"),
                    "`chat/chat-bewertungen.feature (@req-15.2)`"),
            Map.entry(new Endpunkt("PUT", "/api/v1/chat/nachrichten/{id}/bewertung"),
                    "`chat/chat-bewertungen.feature (@req-15.2)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/dokumente"),
                    "`integration/webseiten-lesen.feature (@req-5.1, @req-5.3)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/dokumente/{id}"),
                    "`integration/webseiten-lesen.feature (@req-5.1, @req-5.3)`"),
            Map.entry(new Endpunkt("POST", "/public/v1/erfassung/dokumente"),
                    "`integration/webseiten-erfassung.feature (@req-3.1, @req-10.1)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/dokumente"),
                    "`integration/webseiten-erfassung.feature (@req-10.13)`"),
            Map.entry(new Endpunkt("GET", "/public/v1/erfassung/dokumente/{id}"),
                    "`integration/webseiten-erfassung.feature (@req-3.1)`"),
            Map.entry(new Endpunkt("PUT", "/public/v1/erfassung/bearbeiter/{kennung}"),
                    "`integration/webseiten-erfassung.feature (@req-10.12)`"));

    @TempDir
    Path tmp;

    @Test
    void anleitungenVerwendenDieSecretDateienFuerMandantenkommandos() throws IOException {
        for (String datei : List.of("README.md", "docs/betrieb/wechsel-stufe-b.md",
                "docs/betrieb/privater-mandant-go.md", "docs/betrieb/mandantenabbau.md")) {
            String anleitung = Files.readString(REPO.resolve(datei));
            assertThat(anleitung).as(datei)
                    .contains("-Darchiv.secrets.pflicht=archiv_db_app,s3_app_zugang_id,s3_app_zugang_geheimnis",
                            "-Darchiv.kommando.api-token-aktiv=false",
                            "-v \"<secret-verzeichnis>/s3_app_zugang_id:/run/secrets/s3_app_zugang_id:ro\"",
                            "-v \"<secret-verzeichnis>/s3_app_zugang_geheimnis:/run/secrets/s3_app_zugang_geheimnis:ro\"");
        }
    }

    @Test
    void specUndDocsAlsMarkdownSindNurSpec() throws Exception {
        assertThat(pfade(".kiro/specs/01-archiv-kern/design.md", ".kiro/steering/tech.md", "docs/adr/adr-001.md",
                "docs/umsetzungsplan.md")).isEqualTo("true");
        assertThat(pfade("docs/Grüne Übersicht mit Leerzeichen.md", ".kiro/specs/02 Abgleich/Ä ö ü – Notiz.md"))
                .isEqualTo("true");
    }

    @Test
    void allesAndereVerlangtDenVollenLauf() throws Exception {
        for (String pfad : List.of("README.md", "AGENTS.md", "CLAUDE.md", "backend/README.md", ".github/x.md",
                "tools/README.md", "docs/manifest-schluessel.pub.pem", "docs/adr/bild.png", ".kiro/settings/mcp.json",
                "docs/x.MD", "docs/x.md.txt", "docsx/a.md", "kiro/a.md", "x/docs/a.md", "docs/../backend/a.md",
                "docs/./a.md", "docs//a.md", "docs/a\nb.md", ".github/workflows/ci.yml",
                "backend/src/main/java/ch/urinet/archiv/A.java", "docs/Grün mit Leerzeichen.txt")) {
            assertThat(pfade("docs/a.md", pfad)).as(pfad).isEqualTo("false");
        }
    }

    @Test
    void leereListeIstNichtNurSpec() throws Exception {
        assertThat(pfade()).isEqualTo("false");
    }

    @Test
    void ohnePrUndPushNieNurSpec() throws Exception {
        assertThat(lauf(null, "workflow_dispatch").ausgabe()).isEqualTo("false");
        assertThat(lauf(null).ausgabe()).isEqualTo("false");
    }

    @Test
    void pushNurMitSpecAenderung() throws Exception {
        Path repo = repo();
        String vorher = commit(repo, "docs/a.md", "x", "backend/A.java", "class A {}");
        String nachher = commit(repo, "docs/a.md", "y", ".kiro/specs/01 Kern/Grüne Übersicht.md", "neu");
        assertThat(regel(repo, "push", vorher, nachher)).isEqualTo("true");
    }

    @Test
    void umbenennungAusDemCodeOderInDenCodeIstNichtNurSpec() throws Exception {
        Path repo = repo();
        String basis = commit(repo, "backend/Notiz.md", "gleicher Inhalt", "docs/b.md", "zweiter Inhalt");
        verschieben(repo, "backend/Notiz.md", "docs/Notiz.md");
        String ausCode = commit(repo);
        assertThat(regel(repo, "push", basis, ausCode)).as("aus dem Code").isEqualTo("false");
        verschieben(repo, "docs/b.md", "backend/b.md");
        String inCode = commit(repo);
        assertThat(regel(repo, "push", ausCode, inCode)).as("in den Code").isEqualTo("false");
        verschieben(repo, "docs/Notiz.md", "docs/adr/Notiz.md");
        assertThat(regel(repo, "push", inCode, commit(repo))).as("innerhalb docs/").isEqualTo("true");
    }

    @Test
    void loeschungZaehlt() throws Exception {
        Path repo = repo();
        String basis = commit(repo, "docs/a.md", "x", "backend/A.java", "class A {}");
        Files.delete(repo.resolve("backend/A.java"));
        String ohneCode = commit(repo);
        assertThat(regel(repo, "push", basis, ohneCode)).isEqualTo("false");
        Files.delete(repo.resolve("docs/a.md"));
        Files.writeString(repo.resolve("docs/b.md"), "y");
        assertThat(regel(repo, "push", ohneCode, commit(repo))).isEqualTo("true");
    }

    @Test
    void pemUnterDocsIstNichtNurSpec() throws Exception {
        Path repo = repo();
        String basis = commit(repo, "docs/a.md", "x");
        assertThat(regel(repo, "push", basis, commit(repo, "docs/manifest-schluessel.pub.pem", "schluessel")))
                .isEqualTo("false");
    }

    @Test
    void neuerBranchUnbekannterOderUeberschriebenerVorgaengerNieNurSpec() throws Exception {
        Path repo = repo();
        String a = commit(repo, "docs/a.md", "x");
        String b = commit(repo, "docs/a.md", "y");
        assertThat(regel(repo, "push", NULL, b)).as("neuer Branch").isEqualTo("false");
        assertThat(regel(repo, "push", "", b)).as("ohne before").isEqualTo("false");
        assertThat(regel(repo, "push", "f".repeat(40), b)).as("unbekannt").isEqualTo("false");
        assertThat(regel(repo, "push", b, a)).as("kein Vorfahr (überschrieben)").isEqualTo("false");
        assertThat(regel(repo, "push", a, a)).as("keine Änderung").isEqualTo("false");
        assertThat(regel(repo, "push", a, b)).isEqualTo("true");
    }

    @Test
    void prVergleichtAbDerAbzweigung() throws Exception {
        Path repo = repo();
        String basis = commit(repo, "docs/a.md", "x", "backend/A.java", "class A {}");
        git(repo, "checkout", "-q", "-b", "pr");
        String kopf = commit(repo, "docs/a.md", "y");
        git(repo, "checkout", "-q", "main");
        // main bewegt sich mit Code weiter; der PR selbst ändert nur Spec
        String mainNeu = commit(repo, "backend/A.java", "class A { int x; }");
        assertThat(regel(repo, "pr", mainNeu, kopf)).isEqualTo("true");
        assertThat(regel(repo, "pr", basis, kopf)).isEqualTo("true");
        git(repo, "checkout", "-q", "pr");
        String kopfMitCode = commit(repo, "backend/B.java", "class B {}");
        assertThat(regel(repo, "pr", mainNeu, kopfMitCode)).isEqualTo("false");
    }

    /** Die Positivliste gilt nur, solange kein Build-Schritt eine .md-Datei aus .kiro/ oder docs/ übernimmt. */
    @Test
    void keinBuildUebernimmtMarkdownAusSpecOderDocs() throws IOException {
        String pom = Files.readString(REPO.resolve("backend/pom.xml"), StandardCharsets.UTF_8);
        Matcher ressource = Pattern.compile("<resource>(.*?)</resource>", Pattern.DOTALL).matcher(pom);
        int ausDocs = 0;
        while (ressource.find()) {
            String block = ressource.group(1);
            if (!block.contains("docs") && !block.contains(".kiro")) {
                continue;
            }
            ausDocs++;
            List<String> includes = Pattern.compile("<include>([^<]*)</include>").matcher(block).results()
                    .map(m -> m.group(1).trim()).toList();
            assertThat(includes).as("Ressource aus docs/ oder .kiro/ nur mit festen Dateien").isNotEmpty()
                    .allSatisfy(i -> assertThat(i).doesNotContain("*").doesNotEndWith(".md"));
        }
        assertThat(ausDocs).as("Ressource mit dem Manifest-Schlüssel aus docs/").isEqualTo(1);
        for (String datei : List.of("tools/drive_import/pom.xml", "frontend/angular.json", "frontend/package.json",
                "backend/src/main/docker/Dockerfile.jvm", "deploy/infomaniak/db/Dockerfile",
                "deploy/infomaniak/keycloak/Dockerfile", "deploy/infomaniak/sftp/pom.xml",
                "deploy/infomaniak/sftp/Dockerfile", "backend/src/main/resources/application.properties")) {
            assertThat(Files.readString(REPO.resolve(datei), StandardCharsets.UTF_8)).as(datei)
                    .doesNotContain(".kiro", "../docs");
        }
    }

    /** ci.yml und Deploy-Nachweis erkennen den Lauf an denselben Job-Namen; jede Spec-Testklasse gibt es. */
    @Test
    void ciNenntDieJobsUndSpecTestsAusDerRegel() throws IOException {
        String regel = Files.readString(SKRIPT, StandardCharsets.UTF_8);
        String ci = Files.readString(REPO.resolve(".github/workflows/ci.yml"), StandardCharsets.UTF_8);
        for (String konstante : List.of("SPEC_JOB", "ART_JOB")) {
            Matcher m = Pattern.compile("^" + konstante + " = \"([^\"]+)\"$", Pattern.MULTILINE).matcher(regel);
            assertThat(m.find()).as(konstante).isTrue();
            assertThat(ci).as(konstante).contains("    name: " + m.group(1) + "\n");
        }
        Matcher tests = Pattern.compile("SPEC_TESTS: (\\S+)").matcher(ci);
        assertThat(tests.find()).isTrue();
        List<String> vorhanden;
        try (Stream<Path> dateien = Files.walk(REPO.resolve("backend/src/test/java"))) {
            vorhanden = dateien.map(p -> p.getFileName().toString().replace(".java", "")).toList();
        }
        assertThat(Arrays.asList(tests.group(1).split(","))).isNotEmpty().allSatisfy(t -> assertThat(vorhanden).contains(t));
    }

    /**
     * Regel 3 des Deploy-Nachweises braucht den Lauf auf dem Push nach main; die Spec-Prüfungen laufen in jedem Lauf
     * (sonst wären sie im vollen Lauf übersprungen und kein voller Lauf mehr «jeder Job erfolgreich»); die Regel kommt
     * aus dem Basis-Stand, nicht aus dem geprüften Commit (Review 13.11.2026).
     */
    @Test
    void ciLaeuftAufPushUndSpecPruefungenImmer() throws IOException {
        String ci = Files.readString(REPO.resolve(".github/workflows/ci.yml"), StandardCharsets.UTF_8);
        assertThat(ci).contains("\n  push:\n    branches: [main]\n");
        String bedingung = "    if: github.event_name != 'pull_request' "
                + "|| github.event.action == 'ready_for_review' || !github.event.pull_request.draft\n";
        Matcher art = Pattern.compile("\n  art:\n(.*?)\n  [a-z]+:\n", Pattern.DOTALL).matcher(ci);
        assertThat(art.find()).isTrue();
        assertThat(art.group(1)).contains(bedingung);
        Matcher spec = Pattern.compile("\n  spec:\n(.*?)\n  [a-z]+:\n", Pattern.DOTALL).matcher(ci);
        assertThat(spec.find()).isTrue();
        assertThat(spec.group(1)).contains(bedingung)
                .doesNotContain("needs:", "outputs.nur-spec");
        assertThat(ci).contains("git show \"$stand:.github/scripts/nur-spec.py\"")
                .doesNotContain("python3 .github/scripts/nur-spec.py");
    }

    /** Hilfsklassen, die Specs lesen: Nutzer ohne Eintrag in SPEC_TESTS nur mit Grund. */
    private static final java.util.Map<String, String> NUTZER_AUSSERHALB = java.util.Map.of(
            // Cucumber-Schritt und KonfigurationSeedTest nutzen die Tabelle; der alte Name bleibt als CI-Kompatibilität
            // in SPEC_TESTS und erbt die Prüfungen aus KonfigurationSeedTest.
            "DokumentartSchritte", "DokumentartSeedTest",
            "KonfigurationSeedTest", "DokumentartSeedTest",
            // Cucumber-Schritt «Abdeckung @req»; ReqAbdeckungTest.repositoryIstAbgedeckt prüft dasselbe ohne Start
            "GemeinsamSchritte", "ReqAbdeckungTest");

    /**
     * Testklassen, die unter docs/ nur Nicht-Markdown lesen: Eine Änderung daran ist nie «nur Spec», der volle Lauf führt
     * sie aus; darum brauchen sie keinen Eintrag in SPEC_TESTS (Spec 03, Aufgabe 11.6). Ihre Quelle nennt keine .md-Datei.
     */
    private static final java.util.Map<String, String> OHNE_MARKDOWN = java.util.Map.of(
            "FehlerInjektionTest", "docs/schnittstelle/public-v1.yaml (Vertrag der Webseiten-Schnittstelle)",
            "PublicVertragTest", "docs/schnittstelle/public-v1.yaml (Vertrag der Webseiten-Schnittstelle)",
            "RestEingabeGrenzenTest", "docs/schnittstelle/public-v1.yaml (Vertrag der Webseiten-Schnittstelle)");

    /**
     * Jede Testklasse mit einem Pfad nach .kiro/ oder docs/ steht in SPEC_TESTS; ist sie keine Testklasse (Hilfstyp wie
     * StammdatenTabelle, ReqAbdeckung), dann jeder ihrer Nutzer, ausser er steht mit Gegenstück in NUTZER_AUSSERHALB.
     * Für eine Testklasse zählt nur ein Gegenstück, das alle ihre Prüfungen erbt: Ein Teil davon genügt nicht.
     * Sonst liefe ein neuer Spec-Test bei reinen Spec-Anpassungen nie (Review 13.11.2026).
     */
    @Test
    void specTestsSindVollstaendig() throws IOException {
        String ci = Files.readString(REPO.resolve(".github/workflows/ci.yml"), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("SPEC_TESTS: (\\S+)").matcher(ci);
        assertThat(m.find()).isTrue();
        List<String> specTests = Arrays.asList(m.group(1).split(","));
        Pattern pfad = Pattern.compile("\"(?:\\.\\./)*(?:\\.kiro|docs)(?:/|\")");
        java.util.Map<String, String> quellen = new java.util.TreeMap<>();
        try (Stream<Path> dateien = Files.walk(REPO.resolve("backend/src/test/java"))) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                quellen.put(datei.getFileName().toString().replace(".java", ""),
                        Files.readString(datei, StandardCharsets.UTF_8));
            }
        }
        List<String> leser = quellen.entrySet().stream().filter(e -> pfad.matcher(e.getValue()).find())
                .map(java.util.Map.Entry::getKey).toList();
        assertThat(leser).as("Klassen mit Pfad nach .kiro/ oder docs/").contains("StammdatenTabelle", "ReqAbdeckung",
                "FehlercodeSpecTest", "RechtematrixSpecTest");
        for (String klasse : leser) {
            if (specTests.contains(klasse)) {
                continue;
            }
            if (OHNE_MARKDOWN.containsKey(klasse)) {
                assertThat(quellen.get(klasse)).as(klasse + " liest nur " + OHNE_MARKDOWN.get(klasse))
                        .doesNotContain(".md\"", ".kiro");
                continue;
            }
            assertThat(klasse).as(klasse + " liest .kiro/ oder docs/, ist aber nicht in SPEC_TESTS").doesNotEndWith("Test");
            Pattern verweis = Pattern.compile("\\b" + klasse + "\\b");
            List<String> nutzer = quellen.entrySet().stream()
                    .filter(e -> !e.getKey().equals(klasse) && verweis.matcher(e.getValue()).find())
                    .map(java.util.Map.Entry::getKey).toList();
            assertThat(nutzer).as("Nutzer von " + klasse).isNotEmpty().allSatisfy(n -> assertThat(
                    specTests.contains(n) || specTests.contains(NUTZER_AUSSERHALB.get(n)))
                    .as(n + " nutzt " + klasse + ", ist aber nicht in SPEC_TESTS").isTrue());
            assertThat(nutzer.stream().filter(n -> n.endsWith("Test") && !specTests.contains(n)).toList())
                    .as("Testklassen mit " + klasse + " ausserhalb von SPEC_TESTS").allSatisfy(n ->
                            assertThat(quellen.get(NUTZER_AUSSERHALB.get(n))).contains("extends " + n + " "));
        }
    }

    /** Auch die Prüfskripte, die docs/ gegen den Code halten, laufen bei reinen Dokument-PRs. */
    @Test
    void dokumentPruefskripteLaufenImmer() throws IOException {
        String ci = Files.readString(REPO.resolve(".github/workflows/ci.yml"), StandardCharsets.UTF_8);
        Matcher job = Pattern.compile("\n  pruefwerkzeuge:\n(.*?)\n  [a-z-]+:\n", Pattern.DOTALL).matcher(ci);
        assertThat(job.find()).isTrue();
        assertThat(job.group(1)).contains("python3 tools/pruefe_betriebsverweise.py",
                        "python3 tools/pruefe_regressionstest_zuordnung.py", "python3 tools/pruefe_kennzahlen_doku.py",
                        "bash deploy/backup/test/restore-uebung-lokal-test.sh")
                .doesNotContain("outputs.nur-spec", "    if:", "continue-on-error");
    }

    @Test
    void endpunktInventarStimmtMitRessourcenUeberein() throws IOException {
        List<EndpunktWaechterTest.InventarEndpunkt> endpunkte = EndpunktWaechterTest.inventarEndpunkte();
        assertThat(endpunkte).as("REST-Endpunkte unter /api/v1 und /public/v<n>").isNotEmpty();
        assertThat(endpunkte.stream().map(e -> e.methode() + " " + e.pfad()).distinct())
                .as("doppelte REST-Endpunkte").hasSameSizeAs(endpunkte);
        assertThat(RESSOURCEN_MIT_DOKUMENTDATEN).doesNotContainAnyElementsOf(RESSOURCEN_OHNE_DOKUMENTDATEN);
        assertThat(RESSOURCEN_GEMISCHT).doesNotContainAnyElementsOf(RESSOURCEN_MIT_DOKUMENTDATEN)
                .doesNotContainAnyElementsOf(RESSOURCEN_OHNE_DOKUMENTDATEN);
        Set<String> bekannteRessourcen = Stream.of(RESSOURCEN_MIT_DOKUMENTDATEN, RESSOURCEN_OHNE_DOKUMENTDATEN,
                        RESSOURCEN_GEMISCHT).flatMap(Set::stream).collect(java.util.stream.Collectors.toSet());
        assertThat(endpunkte.stream().map(EndpunktWaechterTest.InventarEndpunkt::ressource).distinct().toList())
                .as("jede Ressource braucht eine explizite Vertraulichkeitszuordnung")
                .containsExactlyInAnyOrderElementsOf(bekannteRessourcen);
        for (String ressource : RESSOURCEN_GEMISCHT) {
            assertThat(endpunkte.stream().filter(e -> e.ressource().equals(ressource))
                    .map(e -> bearbeitetDokumentdaten(ressource, new Endpunkt(e.methode(), e.pfad())))
                    .distinct().toList()).as(ressource + " hat Operationen beider Kategorien")
                    .containsExactlyInAnyOrder(true, false);
        }

        String erwartet = endpunktInventar(endpunkte);
        if (Boolean.getBoolean("archiv.endpunkt-inventar.generieren")) {
            Files.createDirectories(ENDPOINT_INVENTAR.getParent());
            Files.writeString(ENDPOINT_INVENTAR, erwartet, StandardCharsets.UTF_8);
            return;
        }
        String abgelegt = Files.readString(ENDPOINT_INVENTAR, StandardCharsets.UTF_8);
        assertThat(inventarKopf(abgelegt)).as("Inventarkopf weicht ab").isEqualTo(inventarKopf(erwartet));
        List<String> abgelegteZeilen = inventarZeilen(abgelegt);
        assertThat(abgelegteZeilen.stream().map(NurSpecTest::inventarSortierschluessel).toList())
                .as("Die Inventarzeilen müssen nach Pfad und Methode sortiert sein").isSorted();
        String diff = inventarDiff(abgelegteZeilen, inventarZeilen(erwartet));
        assertThat(diff).as("Inventar weicht ab; nur abweichende Zeilen:\n%s", diff).isEmpty();
    }

    @Test
    void endpunktInventarWeistUnzugeordneteNachweiseAlsLueckeAus() {
        assertThat(EndpunktWaechterTest.class.getDeclaredMethods())
                .anyMatch(m -> m.getName().equals("jederEndpunktFragtDieRegelAb")
                        && m.isAnnotationPresent(Test.class));
        assertThat(EndpunktWaechterTest.inventarEndpunkte()).allSatisfy(e -> {
            assertThat(e.rechte()).as(e.methode() + " " + e.pfad() + " Rechteprüfung").isNotBlank();
            assertThat(e.mandantenbezug()).as(e.methode() + " " + e.pfad() + " Mandantenbezug").isNotBlank();
        });
        Set<Endpunkt> endpunkte = EndpunktWaechterTest.inventarEndpunkte().stream()
                .map(e -> new Endpunkt(e.methode(), e.pfad())).collect(java.util.stream.Collectors.toSet());
        assertThat(endpunkte).containsAll(LAUFZEITTEST_NACH_ENDPUNKT.keySet());
        EndpunktWaechterTest.inventarEndpunkte().forEach(e -> {
            Endpunkt endpunkt = new Endpunkt(e.methode(), e.pfad());
            String test = laufzeittest(endpunkt);
            String vertraulichkeit = vertraulichkeit(e.ressource(), endpunkt, test);
            assertThat(test == null).as(endpunkt.methode() + " " + endpunkt.pfad())
                    .isEqualTo(!LAUFZEITTEST_NACH_ENDPUNKT.containsKey(endpunkt));
            boolean dokumentdaten = bearbeitetDokumentdaten(e.ressource(), endpunkt);
            assertThat(vertraulichkeit.startsWith("`geprüft in "))
                    .as(endpunkt.methode() + " " + endpunkt.pfad()).isEqualTo(dokumentdaten && test != null);
            assertThat(vertraulichkeit.equals("`Lücke: kein Laufzeittest`"))
                    .as(endpunkt.methode() + " " + endpunkt.pfad()).isEqualTo(dokumentdaten && test == null);
            assertThat(vertraulichkeit.equals("`keine Dokumentinhalte`"))
                    .as(endpunkt.methode() + " " + endpunkt.pfad()).isEqualTo(!dokumentdaten);
        });
    }

    @Test
    void allgemeinerAuthentifizierungstestIstKeinOperationsnachweis() {
        Endpunkt markierungen = new Endpunkt("GET", "/api/v1/dokumente/{id}/nicht-zugeordneter-testpfad");

        assertThat(laufzeittest(markierungen)).isNull();
        assertThat(vertraulichkeit("SteuerMarkierungResource", markierungen, null))
                .isEqualTo("`Lücke: kein Laufzeittest`");
    }

    @Test
    void zugeordneteLaufzeitnachweiseExistierenUndSindMarkiert() throws IOException {
        Path featureVerzeichnis = REPO.resolve("backend/src/test/resources/features");
        Path testVerzeichnis = REPO.resolve("backend/src/test/java");
        Map<String, List<Path>> testklassen;
        try (Stream<Path> dateien = Files.walk(testVerzeichnis)) {
            testklassen = dateien.filter(p -> p.toString().endsWith(".java"))
                    .collect(java.util.stream.Collectors.groupingBy(
                            p -> p.getFileName().toString().replace(".java", ""),
                            java.util.stream.Collectors.mapping(testVerzeichnis::relativize,
                                    java.util.stream.Collectors.toList())));
        }
        Map<Path, Set<String>> featureTags = new LinkedHashMap<>();
        try (Stream<Path> dateien = Files.walk(featureVerzeichnis)) {
            for (Path datei : dateien.filter(p -> p.toString().endsWith(".feature")).toList()) {
                if (!istAttrappeFeature(Files.readString(datei, StandardCharsets.UTF_8))) {
                    featureTags.put(featureVerzeichnis.relativize(datei), featureAnforderungstags(datei));
                }
            }
        }
        LAUFZEITTEST_NACH_ENDPUNKT.values().stream().flatMap(test -> testEintraege(test).stream())
                .forEach(eintrag -> {
                    String pfad = testPfad(eintrag);
                    Set<String> anforderungen = anforderungstags(eintrag);
                    if (pfad.endsWith(".feature") || pfad.contains(".feature/")) {
                        Set<String> tags = featureTags.get(Path.of(pfad));
                        assertThat(tags).as("Feature " + pfad + " (keine Attrappe)").isNotNull();
                        assertThat(anforderungen).as("Anforderungstags in " + pfad).isNotEmpty();
                        assertThat(tags).as("Anforderungstags in " + pfad).containsAll(anforderungen);
                    } else {
                        String[] referenz = pfad.substring(pfad.lastIndexOf('/') + 1).split("\\.", 2);
                        List<Path> klassen = testklassen.get(referenz[0]);
                        assertThat(klassen).as("Testklasse " + referenz[0]).isNotNull().hasSize(1);
                        if (referenz.length == 2) {
                            assertThat(testmethodeExistiert(klassen.getFirst(), referenz[1]))
                                    .as("Testmethode " + pfad).isTrue();
                        }
                        if (!anforderungen.isEmpty()) {
                            assertThat(featureTags.values().stream().anyMatch(tags -> tags.containsAll(anforderungen)))
                                    .as("Feature mit den zugeordneten Anforderungstags für " + pfad).isTrue();
                        }
                    }
                });
    }

    @Test
    void laufzeitnachweisPrueftMethodenUndEchteFeatureTags(@TempDir Path temp) throws IOException {
        Path feature = temp.resolve("gegenprobe.feature");
        Files.writeString(feature, """
                # language: de
                @req-1.1
                Funktionalität: Gegenprobe mit @req-1.2 im Titel
                  Beschreibung mit @req-1.3.

                  @req-1.4 @req-1.40
                  Szenario: Ein Szenario
                    Angenommen ein Schritt mit @req-1.5
                    \"\"\"
                    @req-1.6
                    Szenario: nur Text
                    \"\"\"
                  @req-1.7
                  Szenariogrundriss: Ein Grundriss
                    Angenommen ein Wert <wert>
                    Beispiele:
                      | wert |
                      | eins |
                """, StandardCharsets.UTF_8);
        assertThat(featureAnforderungstags(feature)).containsExactlyInAnyOrder(
                "@req-1.1", "@req-1.4", "@req-1.40", "@req-1.7");
        Path klasse = Path.of("ch/urinet/archiv/gemeinsam/NurSpecTest.java");
        assertThat(testmethodeExistiert(klasse, "laufzeitnachweisPrueftMethodenUndEchteFeatureTags")).isTrue();
        assertThat(testmethodeExistiert(klasse, "laufzeitnachweisMitTippfehler")).isFalse();
        assertThat(testmethodeExistiert(Path.of("ch/urinet/archiv/konfiguration/MandantenIsolationTest.java"),
                "konfigurationsRessourcenSindWieUnbekannteIDsIsoliert")).isTrue();
    }

    private static boolean testmethodeExistiert(Path klasse, String methode) {
        String klassenname = klasse.toString().replace('/', '.').replaceAll("\\.java$", "");
        try {
            for (Class<?> typ = Class.forName(klassenname, false, NurSpecTest.class.getClassLoader());
                    typ != null && typ != Object.class; typ = typ.getSuperclass()) {
                if (Arrays.stream(typ.getDeclaredMethods()).anyMatch(m -> m.getName().equals(methode))) {
                    return true;
                }
            }
            return false;
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Testklasse nicht ladbar: " + klassenname, e);
        }
    }

    private static Set<String> featureAnforderungstags(Path datei) throws IOException {
        GherkinParser parser = GherkinParser.builder().includeSource(false).includeGherkinDocument(true)
                .includePickles(false).build();
        Set<String> tags = new LinkedHashSet<>();
        try (var nachrichten = parser.parse(datei)) {
            nachrichten.forEach(nachricht -> {
                assertThat(nachricht.getParseError()).as("Gherkin-Fehler in " + datei).isEmpty();
                nachricht.getGherkinDocument().flatMap(d -> d.getFeature()).ifPresent(feature -> {
                    feature.getTags().stream().map(Tag::getName).filter(t -> REQUIREMENT_TAG.matcher(t).matches())
                            .forEach(tags::add);
                    for (FeatureChild kind : feature.getChildren()) {
                        kind.getScenario().ifPresent(s -> s.getTags().stream().map(Tag::getName)
                                .filter(t -> REQUIREMENT_TAG.matcher(t).matches()).forEach(tags::add));
                        kind.getRule().ifPresent(r -> r.getChildren().forEach(k ->
                                k.getScenario().ifPresent(s -> s.getTags().stream().map(Tag::getName)
                                        .filter(t -> REQUIREMENT_TAG.matcher(t).matches()).forEach(tags::add))));
                    }
                });
            });
        }
        return tags;
    }

    @Test
    void mehrereLaufzeitnachweiseWerdenEinzelnAusgewiesen() {
        Endpunkt export = new Endpunkt("POST", "/api/v1/chat/auswertung/export");
        String test = LAUFZEITTEST_NACH_ENDPUNKT.get(export);
        assertThat(testPfade(test)).containsExactly("chat/chat-auswertung.feature",
                "chat/chat-steuer-bewertung.feature");
        assertThat(vertraulichkeit("ChatAuswertungResource", export, test))
                .isEqualTo("`geprüft in chat/chat-auswertung.feature, chat/chat-steuer-bewertung.feature`");
        Endpunkt austritt = new Endpunkt("POST", "/api/v1/protokoll/benutzer/{benutzer}/austritt");
        assertThat(testPfade(LAUFZEITTEST_NACH_ENDPUNKT.get(austritt)))
                .containsExactly("protokoll/protokoll-einsicht.feature");
        assertThat(testPfade("`ErsterTest.ersteMethode`, `ZweiterTest.zweiteMethode`"))
                .containsExactly("ErsterTest.ersteMethode", "ZweiterTest.zweiteMethode");
    }

    private static String endpunktInventar(List<EndpunktWaechterTest.InventarEndpunkt> endpunkte) {
        StringBuilder markdown = new StringBuilder("""
                # Inventar der REST-Endpunkte

                Aus Produktions-JAX-RS-Ressourcen generiert. Der Wächter prüft statische Rechte-Markierungen, nicht die
                Laufzeitdurchsetzung. «Test» nennt zugeordnete Laufzeitnachweise für die konkrete Operation; `Lücke`
                bedeutet, dass dafür kein solcher Nachweis zugeordnet ist. Die Lücken werden in B3 (Aufgabe 43.3)
                geprüft. «geprüft in» bezeichnet zugeordnete Laufzeittests, nicht zwingend einen Nachweis der
                Vertraulichkeit: In 43.3 jede solche Zeile und den Inhalt der Tests einzeln daraufhin prüfen.
                Der Sammeltest `MandantenIsolationTest.alleInventarEndpunkteBeachtenDieAuthentifizierungsmarkierung`
                prüft unangemeldete Aufrufe und belegt nur die Authentifizierungsmarkierung, nicht Rollen,
                Mandantentrennung oder Vertraulichkeit je Endpunkt; er wird deshalb nicht als Nachweis einer konkreten
                Operation zugeordnet.
                `zugeordneteLaufzeitnachweiseExistierenUndSindMarkiert` prüft vorhandene Testklassen und benannte Methoden
                sowie Anforderungstags an Features oder Szenarien, nicht ausgeführte Aufrufe, Ergebnisse oder die
                inhaltliche Eignung als Nachweis. Mehrere Tags einer Referenz können auf verschiedenen Szenarien stehen
                und bedeuten nicht, dass ein Szenario
                alle Tags trägt; die Zuordnung und den tatsächlichen Nachweis jeweils einzeln prüfen.
                Zur Aktualisierung diesen Test mit `-Darchiv.endpunkt-inventar.generieren=true` starten.

                | Pfad | Methode | Ressource | Rechteprüfung | Mandantenbezug | Vertraulichkeit | Test |
                | --- | --- | --- | --- | --- | --- | --- |
                """);
        for (EndpunktWaechterTest.InventarEndpunkt e : endpunkte) {
            Endpunkt endpunkt = new Endpunkt(e.methode(), e.pfad());
            String test = laufzeittest(endpunkt);
            if (!RESSOURCEN_MIT_DOKUMENTDATEN.contains(e.ressource())
                    && !RESSOURCEN_OHNE_DOKUMENTDATEN.contains(e.ressource())
                    && !RESSOURCEN_GEMISCHT.contains(e.ressource())) {
                throw new IllegalStateException("Keine Vertraulichkeitszuordnung für " + e.ressource());
            }
            String vertraulichkeit = vertraulichkeit(e.ressource(), endpunkt, test);
            markdown.append("| `").append(e.pfad()).append("` | `").append(e.methode()).append("` | `")
                    .append(e.ressource()).append("` | ").append(e.rechte()).append(" | ")
                    .append(e.mandantenbezug()).append(" | ").append(vertraulichkeit)
                    .append(" | ").append(test == null ? "`Lücke`" : test)
                    .append(" |")
                    .append(System.lineSeparator());
        }
        return markdown.toString();
    }

    private static String laufzeittest(Endpunkt endpunkt) {
        return LAUFZEITTEST_NACH_ENDPUNKT.get(endpunkt);
    }

    /** Liest sowohl gemeinsam als auch einzeln in Backticks eingefasste Nachweise. */
    private static List<String> testEintraege(String test) {
        return Arrays.stream(test.substring(1, test.length() - 1).split("; |`, `")).toList();
    }

    private static String testPfad(String eintrag) {
        return eintrag.split(" \\(", 2)[0];
    }

    private static Set<String> anforderungstags(String eintrag) {
        Set<String> tags = new LinkedHashSet<>();
        Matcher matcher = REQUIREMENT_TAG.matcher(eintrag);
        while (matcher.find()) {
            tags.add(matcher.group());
        }
        return tags;
    }

    private static boolean istAttrappeFeature(String inhalt) {
        return inhalt.lines().map(String::trim).filter(zeile -> zeile.startsWith("@"))
                .anyMatch(zeile -> Arrays.asList(zeile.split("\\s+")).contains("@attrappe"));
    }

    private static String vertraulichkeit(String ressource, Endpunkt endpunkt, String test) {
        boolean dokumentdaten = bearbeitetDokumentdaten(ressource, endpunkt);
        if (!dokumentdaten) {
            return "`keine Dokumentinhalte`";
        }
        if (test == null) {
            return "`Lücke: kein Laufzeittest`";
        }
        return "`geprüft in " + String.join(", ", testPfade(test)) + "`";
    }

    private static List<String> testPfade(String test) {
        return testEintraege(test).stream().map(NurSpecTest::testPfad).distinct().toList();
    }

    private static boolean bearbeitetDokumentdaten(String ressource, Endpunkt endpunkt) {
        return switch (ressource) {
            case "KontaktResource" -> endpunkt.pfad().endsWith("/verweise")
                    || endpunkt.pfad().endsWith("/zusammenfuehren");
            case "BenutzerResource" -> endpunkt.methode().equals("GET")
                    && endpunkt.pfad().endsWith("/loeschvorschau");
            case "DokumentartResource" -> endpunkt.methode().equals("DELETE");
            case "KlassifikationResource" -> endpunkt.methode().equals("DELETE");
            case "ProtokollResource" -> endpunkt.methode().equals("GET")
                    && endpunkt.pfad().equals("/api/v1/protokoll");
            case "QuellenResource" -> endpunkt.methode().equals("GET");
            case "KonfigurationsdateiResource" -> endpunkt.methode().equals("POST")
                    || (endpunkt.methode().equals("PUT") && endpunkt.pfad().equals("/api/v1/konfiguration"));
            case "RegelResource" -> Set.of("POST", "PATCH").contains(endpunkt.methode());
            case "WebseitenErfassungResource" -> !endpunkt.pfad().endsWith("/dokumentarten")
                    && !endpunkt.pfad().contains("/bearbeiter/");
            default -> {
                if (RESSOURCEN_GEMISCHT.contains(ressource)) {
                    throw new IllegalStateException("Gemischte Ressource ohne Zuordnung: " + ressource);
                }
                yield RESSOURCEN_MIT_DOKUMENTDATEN.contains(ressource);
            }
        };
    }

    private static String inventarKopf(String inventar) {
        int ersteZeile = inventar.indexOf("| `");
        return ersteZeile < 0 ? inventar : inventar.substring(0, ersteZeile);
    }

    private static List<String> inventarZeilen(String inventar) {
        return inventar.lines().filter(zeile -> zeile.startsWith("| `")).toList();
    }

    private static String inventarSortierschluessel(String zeile) {
        Matcher spalten = Pattern.compile("^\\| `([^`]*)` \\| `([^`]*)` \\|").matcher(zeile);
        assertThat(spalten.find()).as("Endpunktzeile: %s", zeile).isTrue();
        return spalten.group(1) + "\t" + spalten.group(2);
    }

    private static String inventarDiff(List<String> abgelegt, List<String> erwartet) {
        List<String> nochErwartet = new ArrayList<>(erwartet);
        List<String> entfernte = new ArrayList<>();
        for (String zeile : abgelegt) {
            if (!nochErwartet.remove(zeile)) {
                entfernte.add("- " + zeile);
            }
        }
        List<String> hinzugefuegte = nochErwartet.stream().map(zeile -> "+ " + zeile).toList();
        return java.util.stream.Stream.concat(entfernte.stream(), hinzugefuegte.stream())
                .collect(java.util.stream.Collectors.joining(System.lineSeparator()));
    }

    @Test
    void browserWorkflowVerwendetDieGeprueftenShardAusdruecke() throws IOException {
        String workflow = Files.readString(
                REPO.resolve(".github/workflows/ci.yml"), StandardCharsets.UTF_8);
        assertThat(workflow).contains("run: npx cucumber-js --tags \"$CUCUMBER_TAGS\"",
                "tags: '" + SzenarienShards.BROWSER_SHARD_1 + "'",
                "tags: '" + SzenarienShards.BROWSER_SHARD_2 + "'");
    }

    private record Ergebnis(int code, String ausgabe) {
    }

    private String pfade(String... pfade) throws Exception {
        Ergebnis e = lauf(String.join("\0", pfade), "pfade");
        assertThat(e.code()).isZero();
        return e.ausgabe();
    }

    private Ergebnis lauf(String stdin, String... argumente) throws Exception {
        return ausfuehren(tmp, stdin, befehl(argumente));
    }

    private static String regel(Path repo, String art, String basis, String kopf) throws Exception {
        Ergebnis e = ausfuehren(repo, null, befehl(art, basis, kopf));
        assertThat(e.code()).isZero();
        return e.ausgabe();
    }

    private static List<String> befehl(String... argumente) {
        List<String> befehl = new ArrayList<>(List.of("python3", SKRIPT.toString()));
        befehl.addAll(Arrays.asList(argumente));
        return befehl;
    }

    private static Ergebnis ausfuehren(Path verzeichnis, String stdin, List<String> befehl) throws Exception {
        Process p = new ProcessBuilder(befehl).directory(verzeichnis.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var ein = p.getOutputStream()) {
            if (stdin != null) {
                ein.write(stdin.getBytes(StandardCharsets.UTF_8));
            }
        }
        String ausgabe = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
        return new Ergebnis(p.exitValue(), ausgabe);
    }

    private Path repo() throws Exception {
        Path repo = Files.createDirectories(tmp.resolve("repo"));
        git(repo, "init", "-q", "-b", "main");
        return repo;
    }

    /** Schreibt Pfad/Inhalt-Paare, committet alles und liefert den SHA. */
    private static String commit(Path repo, String... pfadUndInhalt) throws Exception {
        for (int i = 0; i < pfadUndInhalt.length; i += 2) {
            Path datei = repo.resolve(pfadUndInhalt[i]);
            Files.createDirectories(datei.getParent());
            Files.writeString(datei, pfadUndInhalt[i + 1], StandardCharsets.UTF_8);
        }
        git(repo, "add", "-A");
        git(repo, "-c", "user.name=Test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false",
                "commit", "-q", "--allow-empty", "-m", "Test");
        return git(repo, "rev-parse", "HEAD");
    }

    private static void verschieben(Path repo, String von, String nach) throws Exception {
        Files.createDirectories(repo.resolve(nach).getParent());
        git(repo, "mv", von, nach);
    }

    private static String git(Path repo, String... argumente) throws Exception {
        List<String> befehl = new ArrayList<>(List.of("git"));
        befehl.addAll(Arrays.asList(argumente));
        Ergebnis e = ausfuehren(repo, null, befehl);
        assertThat(e.code()).as(String.join(" ", befehl)).isZero();
        return e.ausgabe();
    }
}
