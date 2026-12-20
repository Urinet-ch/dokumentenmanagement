package ch.urinet.archiv.ki.application;

import ch.urinet.archiv.ki.domain.Vorschlagsdatei;

import java.util.Optional;
import java.util.UUID;
import java.nio.file.Path;

/** Speicher im Mandantenschema für einen mit dem Dokument eingegangenen Vorschlag. */
public interface LokalerVorschlagPort {
    record Eingelesen(Vorschlagsdatei vorschlag, byte[] daten) {
    }

    Eingelesen einlesen(Path datei);

    void speichern(UUID dokumentId, Eingelesen vorschlag);

    Optional<Vorschlagsdatei> lesen(UUID dokumentId);

    boolean vorhanden(UUID dokumentId);
}
