package ch.urinet.archiv.stapel.application;

import java.util.UUID;

/** Port für den Lebenszyklus-Auftrag nach erfolgreicher Trennung. */
public interface StapelAbschlussAusloesen {
    void stapelGetrennt(UUID stapelId);
}
