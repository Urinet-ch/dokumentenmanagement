package ch.urinet.archiv.sicherheit.application;

/** Driven Port: bildet das Token-Geheimnis nach Req 2.5 für Speicherung und Prüfung ab. */
public interface GeheimnisHasher {

    String hashen(String geheimnis);

    /** Vergleich in konstanter Zeit; ein unlesbarer Hash ergibt {@code false}. */
    boolean pruefen(String geheimnis, String hash);

    /** Ob ein erfolgreich geprüfter Hash nach der Prüfung in das aktuelle Format überführt werden soll. */
    default boolean erneuerungNoetig(String hash) {
        return false;
    }

    /** Ob die Prüfung wegen ihres Ressourcenbedarfs die {@link HashSperre} belegen muss. */
    default boolean benoetigtSperre(String hash) {
        return true;
    }
}
