package ch.urinet.archiv.protokoll.application;

import ch.urinet.archiv.protokoll.domain.Jcs;
import ch.urinet.archiv.protokoll.domain.ProtokollHash;
import ch.urinet.archiv.protokoll.domain.Sha256;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Gemeinsame Spaltenauswahl und kanonische Darstellung von Protokollzeilen für Export und Manifestblätter. */
public final class ProtokollZeilenSerialisierung {

    /** Untere Grenze für eine Tabellenwurzel, auch nach zwischenzeitlich älteren Manifestformaten. */
    public static Instant manifestVon(String tabelle, Instant von, Map<String, Instant> manifestiertBis) {
        return altbestandTabellen().contains(tabelle) ? manifestiertBis.get(tabelle) : von;
    }

    public enum Wertart {
        ZEIT, GANZZAHL, TEXT, JSON
    }

    public record Spalte(String name, String ausdruck, Wertart wertart) {
    }

    private record Tabelle(List<Spalte> spalten, String quelle, String zeit, String id) {
    }

    private static final Map<String, Tabelle> TABELLEN = Map.ofEntries(
            Map.entry(ProtokollHash.ZUGRIFF_PROTOKOLL, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("benutzer", "benutzer", Wertart.TEXT),
                    spalte("rolle", "rolle", Wertart.TEXT),
                    spalte("aktion", "aktion", Wertart.TEXT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("ip", "ip::text as ip", Wertart.TEXT),
                    spalte("details", "details::text as details", Wertart.JSON)))),
            Map.entry(ProtokollHash.DOKUMENT_VERSION, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("version", "version", Wertart.GANZZAHL),
                    spalte("daten", "daten::text as daten", Wertart.JSON),
                    spalte("geaendert_von", "geaendert_von", Wertart.TEXT),
                    spalte("grund", "grund", Wertart.TEXT)))),
            Map.entry(ProtokollHash.WISSENSSEITE_VERSION, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("seite_id", "seite_id::text as seite_id", Wertart.TEXT),
                    spalte("version", "version", Wertart.GANZZAHL),
                    spalte("daten", "daten::text as daten", Wertart.JSON),
                    spalte("inhalt", "inhalt", Wertart.TEXT),
                    spalte("erzeugt_von", "erzeugt_von", Wertart.TEXT),
                    spalte("freigegeben_von", "freigegeben_von", Wertart.TEXT),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("grund", "grund", Wertart.TEXT),
                    spalte("entwurf_id", "entwurf_id::text as entwurf_id", Wertart.TEXT),
                    spalte("aenderung_id", "aenderung_id", Wertart.TEXT)))),
            Map.entry(ProtokollHash.WISSENS_LOG, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("aktion", "aktion", Wertart.TEXT),
                    spalte("akteur", "akteur", Wertart.TEXT),
                    spalte("seiten", "seiten::text as seiten", Wertart.TEXT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("entwurf_id", "entwurf_id::text as entwurf_id", Wertart.TEXT),
                    spalte("angaben", "angaben::text as angaben", Wertart.JSON)))),
            Map.entry(ProtokollHash.BENUTZER_VERZEICHNIS, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("benutzer", "benutzer", Wertart.TEXT),
                    spalte("name", "name", Wertart.TEXT),
                    spalte("rolle", "rolle", Wertart.TEXT),
                    spalte("gueltig_von", "gueltig_von", Wertart.ZEIT),
                    spalte("gueltig_bis", "gueltig_bis", Wertart.ZEIT),
                    spalte("anlass", "anlass", Wertart.TEXT),
                    spalte("erfasst_von", "erfasst_von", Wertart.TEXT)))),
            Map.entry(ProtokollHash.KONFIGURATION_VERSION, tabelle(List.of(
                    spalte("id", "version as id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("version", "version", Wertart.GANZZAHL),
                    spalte("wer", "wer", Wertart.TEXT),
                    spalte("grund", "grund", Wertart.TEXT),
                    spalte("quelle", "quelle", Wertart.TEXT),
                    spalte("inhalt", "inhalt::text as inhalt", Wertart.JSON),
                    spalte("sha256", "sha256", Wertart.TEXT)),
                    "konfiguration_version", "zeit", "version")),
            Map.entry(ProtokollHash.WISSENSSEITE_VERSION_DOKUMENT, tabelle(List.of(
                    spalte("id", "vd.manifest_zeile_id as id", Wertart.GANZZAHL),
                    spalte("seite_id", "vd.seite_id::text as seite_id", Wertart.TEXT),
                    spalte("version", "vd.version", Wertart.GANZZAHL),
                    spalte("dokument_id", "vd.dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("zeit", "v.zeit", Wertart.ZEIT)),
                    "wissensseite_version_dokument vd join wissensseite_version v "
                            + "on v.seite_id = vd.seite_id and v.version = vd.version",
                    "v.zeit", "vd.manifest_zeile_id")),
            Map.entry(ProtokollHash.STEUER_NACHLAUF_VORSCHLAG, tabelle(List.of(
                    spalte("id", "manifest_zeile_id as id", Wertart.GANZZAHL),
                    spalte("zeit", "erstellt_am as zeit", Wertart.ZEIT),
                    spalte("auftrag_id", "auftrag_id", Wertart.GANZZAHL),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("vorschlaege", "vorschlaege::text as vorschlaege", Wertart.JSON)),
                    "steuer_nachlauf_vorschlag", "erstellt_am", "manifest_zeile_id")),
            Map.entry(ProtokollHash.STEUER_NACHLAUF_KORREKTUR, tabelle(List.of(
                    spalte("id", "k.manifest_zeile_id as id", Wertart.GANZZAHL),
                    spalte("zeit", "k.manifest_zeitpunkt as zeit", Wertart.ZEIT),
                    spalte("auftrag_id", "k.auftrag_id", Wertart.GANZZAHL),
                    spalte("dokument_id", "k.dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("position", "k.position", Wertart.GANZZAHL),
                    spalte("markierung_id", "k.markierung_id::text as markierung_id", Wertart.TEXT)),
                    "steuer_nachlauf_korrektur k",
                    "k.manifest_zeitpunkt", "k.manifest_zeile_id")),
            Map.entry(ProtokollHash.DOKUMENT_BEZIEHUNG, tabelle(List.of(
                    spalte("id", "manifest_zeile_id as id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("beziehung_id", "id::text as beziehung_id", Wertart.TEXT),
                    spalte("von_id", "von_id::text as von_id", Wertart.TEXT),
                    spalte("zu_id", "zu_id::text as zu_id", Wertart.TEXT),
                    spalte("typ", "typ", Wertart.TEXT),
                    spalte("erstellt_von", "erstellt_von", Wertart.TEXT)),
                    "dokument_beziehung", "zeit", "manifest_zeile_id")),
            Map.entry(ProtokollHash.KI_PROBELAUF_ANNAHME, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("lauf_id", "lauf_id::text as lauf_id", Wertart.TEXT),
                    spalte("wer", "wer", Wertart.TEXT),
                    spalte("felder", "felder::text as felder", Wertart.JSON)))),
            Map.entry(ProtokollHash.PRUEFLAUF_ABWEICHUNG, tabelle(List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "festgestellt as zeit", Wertart.ZEIT),
                    spalte("lauf_id", "lauf_id::text as lauf_id", Wertart.TEXT),
                    spalte("art", "art", Wertart.TEXT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("s3_schluessel", "s3_schluessel", Wertart.TEXT),
                    spalte("s3_version", "s3_version", Wertart.TEXT)),
                    "prueflauf_abweichung", "festgestellt", "id")));
    private static final Set<String> ALT_BESTAND_TABELLEN;

    static {
        Set<String> altbestand = new TreeSet<>(TABELLEN.keySet());
        altbestand.removeAll(ProtokollHash.BESTEHENDE_TABELLEN);
        ALT_BESTAND_TABELLEN = Collections.unmodifiableSet(altbestand);
    }

    private static final Map<String, String> NICHT_DIREKT_IM_MANIFEST = Map.of(
            "manifest", "Der signierte Manifestinhalt ist der Nachweis; eine Selbstreferenz wäre zyklisch.",
            "manifest_zeitstempel", "Zeitstempel und Prüfdaten werden gegen ihre RFC-3161-Artefakte geprüft.",
            "protokoll_blatt", "Blätter werden gegen die im signierten Manifest verankerten Wurzeln geprüft.");
    private static final Set<String> GLOBALE_TABELLEN_AUSSERHALB = Set.of(
            "benutzername_sperre", "sicherung_export", "zugang_einstellung_verlauf");

    private ProtokollZeilenSerialisierung() {
    }

    public static List<Spalte> spalten(String tabelle) {
        return tabelle(tabelle).spalten();
    }

    public static Set<String> tabellen() {
        return Collections.unmodifiableSet(new TreeSet<>(TABELLEN.keySet()));
    }

    public static Set<String> altbestandTabellen() {
        return ALT_BESTAND_TABELLEN;
    }

    public static String auswahl(String tabelle) {
        return spalten(tabelle).stream().map(Spalte::ausdruck).collect(java.util.stream.Collectors.joining(", "));
    }

    public static String quelle(String schema, String tabelle) {
        String quelle = tabelle(tabelle).quelle();
        if (quelle == null) {
            quelle = tabelle;
        }
        return schema + "." + quelle.replace(" join ", " join " + schema + ".");
    }

    public static String zeit(String tabelle) {
        return tabelle(tabelle).zeit();
    }

    public static String id(String tabelle) {
        return tabelle(tabelle).id();
    }

    public static Map<String, String> nichtDirektImManifest() {
        return NICHT_DIREKT_IM_MANIFEST;
    }

    public static Set<String> globaleTabellenAusserhalb() {
        return GLOBALE_TABELLEN_AUSSERHALB;
    }

    public static String json(String tabelle, Map<String, ?> rohwerte) {
        return Jcs.kanonisch(zeile(tabelle, rohwerte));
    }

    public static String jsonMitZusatz(String tabelle, Map<String, ?> rohwerte, Map<String, ?> zusatzwerte) {
        LinkedHashMap<String, Object> zeile = new LinkedHashMap<>(zeile(tabelle, rohwerte));
        zusatzwerte.forEach((name, wert) -> zeile.put(name, wert == null ? null : wert.toString()));
        return Jcs.kanonisch(zeile);
    }

    public static String sha256(String tabelle, Map<String, ?> rohwerte) {
        return Sha256.hexVon(Jcs.utf8(zeile(tabelle, rohwerte)));
    }

    private static Map<String, Object> zeile(String tabelle, Map<String, ?> rohwerte) {
        LinkedHashMap<String, Object> zeile = new LinkedHashMap<>();
        for (Spalte spalte : spalten(tabelle)) {
            if (!rohwerte.containsKey(spalte.name())) {
                throw new IllegalArgumentException("Protokollspalte fehlt: " + spalte.name());
            }
            Object rohwert = rohwerte.get(spalte.name());
            Object wert = switch (spalte.wertart()) {
                case ZEIT -> zeit(rohwert);
                case GANZZAHL -> ganzzahl(rohwert);
                case TEXT -> rohwert == null ? null : rohwert.toString();
                case JSON -> rohwert;
            };
            zeile.put(spalte.name(), wert);
        }
        return Collections.unmodifiableMap(zeile);
    }

    private static Spalte spalte(String name, String ausdruck, Wertart wertart) {
        return new Spalte(name, ausdruck, wertart);
    }

    private static Tabelle tabelle(List<Spalte> spalten) {
        return new Tabelle(spalten, null, "zeit", "id");
    }

    private static Tabelle tabelle(List<Spalte> spalten, String quelle, String zeit, String id) {
        return new Tabelle(spalten, quelle, zeit, id);
    }

    private static Tabelle tabelle(String name) {
        Tabelle tabelle = TABELLEN.get(name);
        if (tabelle == null) {
            throw new IllegalArgumentException("Unbekannte Protokolltabelle");
        }
        return tabelle.quelle() == null
                ? new Tabelle(tabelle.spalten(), name, tabelle.zeit(), tabelle.id())
                : tabelle;
    }

    private static String zeit(Object wert) {
        return switch (wert) {
            case null -> null;
            case Instant instant -> instant.toString();
            case OffsetDateTime offset -> offset.toInstant().toString();
            case String text -> OffsetDateTime.parse(text).toInstant().toString();
            default -> throw new IllegalArgumentException("Protokollzeit ist ungültig");
        };
    }

    private static Long ganzzahl(Object wert) {
        return switch (wert) {
            case null -> null;
            case Number zahl -> zahl.longValue();
            case String text -> Long.valueOf(text);
            default -> throw new IllegalArgumentException("Protokollzahl ist ungültig");
        };
    }
}
