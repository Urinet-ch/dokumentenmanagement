package ch.urinet.archiv.sicherheit.application;

/** Driven Port: bildet das Token-Geheimnis nach Req 2.5 für Speicherung und Prüfung ab. */
public interface GeheimnisHasher {

    String hashen(String geheimnis);

    /** Vergleich in konstanter Zeit; ein unlesbarer Hash ergibt {@code false}. */
    boolean pruefen(String geheimnis, String hash);
}
