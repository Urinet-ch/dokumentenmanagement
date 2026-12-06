package ch.urinet.archiv.benutzer.application;

/** Driven Port: persönliche Daten im Mandantenschema beim Benutzerabschluss entfernen. */
public interface PersoenlicheDatenEntfernen {

    void entfernen(String benutzer);
}
