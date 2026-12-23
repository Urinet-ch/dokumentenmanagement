package ch.urinet.archiv.dokument.application;

import java.util.Objects;

/** Gespeicherter Pfad, S3-Versions-ID und optionaler Medientyp einer Dokumentdatei. */
public record DateiFundstelle(String pfad, String versionId, String mime) {

    public DateiFundstelle {
        Objects.requireNonNull(pfad, "pfad");
        Objects.requireNonNull(versionId, "versionId");
    }
}
