package ch.urinet.archiv.steuer.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.steuer.domain.SteuerMappe;

import java.util.Optional;
import java.util.UUID;

public interface SteuerMappeRepository {
    boolean anlegen(UUID id, int steuerjahr, String benutzer, String rolle);

    Optional<SteuerMappe> laden(UUID id);

    boolean fortschritt(UUID id, int fortschrittDokumente, int anzahlDokumente);

    boolean fertig(UUID id, AbgelegteDatei datei, int dokumente, int seiten);

    boolean fehler(UUID id, String meldung);
}
