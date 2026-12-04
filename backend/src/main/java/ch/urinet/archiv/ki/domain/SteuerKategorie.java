package ch.urinet.archiv.ki.domain;

/** Mandantenspezifische Kategorie für KI-Vorschläge. */
public record SteuerKategorie(String code, String name, boolean aktiv, boolean gesperrt) {
}
