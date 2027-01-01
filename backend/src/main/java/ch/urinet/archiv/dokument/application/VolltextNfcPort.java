package ch.urinet.archiv.dokument.application;

import java.util.List;
import java.util.UUID;

/** Liest gespeicherte Volltexte und ersetzt sie nur dann, wenn sie seit dem Lesen unverändert sind. */
public interface VolltextNfcPort {

    record Kandidat(UUID id, String volltext) {
    }

    record Aenderung(UUID id, String vorher, String nachher) {
    }

    record MetadatenAbweichungen(long titel, long partnername, long tags) {
    }

    List<Kandidat> kandidaten(UUID nachId, int limit);

    int normalisieren(List<Aenderung> aenderungen);

    MetadatenAbweichungen metadatenAbweichungen();
}
