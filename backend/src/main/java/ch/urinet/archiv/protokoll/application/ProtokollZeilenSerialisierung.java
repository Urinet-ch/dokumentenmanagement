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

/** Gemeinsame Spaltenauswahl und kanonische Darstellung von Protokollzeilen für Export und Manifestblätter. */
public final class ProtokollZeilenSerialisierung {

    public enum Wertart {
        ZEIT, GANZZAHL, TEXT, JSON
    }

    public record Spalte(String name, String ausdruck, Wertart wertart) {
    }

    private static final Map<String, List<Spalte>> SPALTEN = Map.of(
            ProtokollHash.ZUGRIFF_PROTOKOLL, List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("benutzer", "benutzer", Wertart.TEXT),
                    spalte("rolle", "rolle", Wertart.TEXT),
                    spalte("aktion", "aktion", Wertart.TEXT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("ip", "ip::text as ip", Wertart.TEXT),
                    spalte("details", "details::text as details", Wertart.JSON)),
            ProtokollHash.DOKUMENT_VERSION, List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("version", "version", Wertart.GANZZAHL),
                    spalte("daten", "daten::text as daten", Wertart.JSON),
                    spalte("geaendert_von", "geaendert_von", Wertart.TEXT),
                    spalte("grund", "grund", Wertart.TEXT)),
            ProtokollHash.WISSENSSEITE_VERSION, List.of(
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
                    spalte("aenderung_id", "aenderung_id", Wertart.TEXT)),
            ProtokollHash.WISSENS_LOG, List.of(
                    spalte("id", "id", Wertart.GANZZAHL),
                    spalte("zeit", "zeit", Wertart.ZEIT),
                    spalte("aktion", "aktion", Wertart.TEXT),
                    spalte("akteur", "akteur", Wertart.TEXT),
                    spalte("seiten", "seiten::text as seiten", Wertart.TEXT),
                    spalte("dokument_id", "dokument_id::text as dokument_id", Wertart.TEXT),
                    spalte("entwurf_id", "entwurf_id::text as entwurf_id", Wertart.TEXT),
                    spalte("angaben", "angaben::text as angaben", Wertart.JSON)));

    private ProtokollZeilenSerialisierung() {
    }

    public static List<Spalte> spalten(String tabelle) {
        List<Spalte> spalten = SPALTEN.get(tabelle);
        if (spalten == null) {
            throw new IllegalArgumentException("Unbekannte Protokolltabelle");
        }
        return spalten;
    }

    public static Set<String> tabellen() {
        return SPALTEN.keySet();
    }

    public static String auswahl(String tabelle) {
        return spalten(tabelle).stream().map(Spalte::ausdruck).collect(java.util.stream.Collectors.joining(", "));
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
