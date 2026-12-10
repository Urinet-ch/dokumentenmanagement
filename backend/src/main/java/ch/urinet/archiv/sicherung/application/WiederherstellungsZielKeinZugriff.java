package ch.urinet.archiv.sicherung.application;

/** Das Wiederherstellungsziel kann wegen fehlender Berechtigung nicht geprüft werden. */
public final class WiederherstellungsZielKeinZugriff extends RuntimeException {

    public WiederherstellungsZielKeinZugriff(Throwable ursache) {
        super("Kein Zugriff auf das Wiederherstellungsziel; Berechtigungen prüfen.", ursache);
    }
}
