package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.sicherheit.domain.Benutzer;

public interface SteuerSichtImChat {
    void pruefen(int steuerjahr, Benutzer benutzer);
}
