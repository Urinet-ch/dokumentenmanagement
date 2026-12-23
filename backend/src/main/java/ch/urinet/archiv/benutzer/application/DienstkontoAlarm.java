package ch.urinet.archiv.benutzer.application;

/**
 * Merkt eine endgültige Ablehnung des Keycloak-Dienstkontos dauerhaft zur Benachrichtigung vor. Je Status und Mandant
 * gibt es höchstens einen offenen Alarm (eine Mail); er bleibt nach dem Versand offen, bis das Dienstkonto wieder ein
 * Token erhält ({@link #erledigen()}). Erst danach löst eine neue Ablehnung wieder eine Mail aus.
 */
public interface DienstkontoAlarm {
    void vormerken(int status);

    /**
     * Das Dienstkonto arbeitet wieder: zugestellte Dienstkonto-Alarme aller Mandanten gelten als erledigt. Liefert
     * {@code true}, solange noch ein Alarm auf den Versand wartet (dann später erneut aufrufen).
     */
    default boolean erledigen() {
        return false;
    }
}
