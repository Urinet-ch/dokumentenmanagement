package ch.urinet.archiv.startseite.application;

import ch.urinet.archiv.startseite.domain.Startseitenanpassung;
import ch.urinet.archiv.startseite.domain.StartseitenElement;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port für die persönliche Anpassung im Schema des angemeldeten Mandanten. */
public interface StartseitenSpeicher {

    record Eintrag(boolean angepasst, int version, Instant geaendertAm,
                   List<Startseitenanpassung.ElementStatus> elemente) {
        public Eintrag {
            elemente = List.copyOf(elemente);
        }
    }

    Eintrag lesen(String benutzer);

    Eintrag ersetzen(String benutzer, int erwarteteVersion, Startseitenanpassung anpassung,
                     Set<StartseitenElement> sichtbar);

    boolean zuruecksetzen(String benutzer, int erwarteteVersion);

    void entfernen(String benutzer);
}
