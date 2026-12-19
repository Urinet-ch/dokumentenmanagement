package ch.urinet.archiv.mandant.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Gelesene Mandantendaten für den Vollexport; alle Abfragen laufen im Mandanten-Kontext. */
public interface MandantVollexportDaten {

    record Datei(String schluessel, String versionId, String sha256, String zipPfad) {
    }

    record Dokument(UUID id, String status, String art, String metadatenJson, List<Datei> dateien) {
        public Dokument {
            dateien = List.copyOf(dateien);
        }
    }

    /** Versions-ID als Quellenachweis; gelesen wird das Manifest nach Schlüssel und SHA-256. */
    record Manifestdatei(LocalDate datum, String endung, String schluessel, String versionId, String sha256) {
    }

    record ProtokollZeile(long id, String json) {
    }

    record ProtokollBlattMarke(String tabelle, long zeileId) {
    }

    record ProtokollBlattZeile(ProtokollBlattMarke marke, String json) {
    }

    /** Höchstens {@code anzahl} Dokumente nach ID geordnet, nach {@code nach}. */
    List<Dokument> seite(Optional<UUID> nach, int anzahl);

    /** Alle Tages-Manifeste samt Signaturen, Zeitstempeln und Prüfdaten des Mandanten. */
    List<Manifestdatei> manifeste();

    /** Höchstens {@code anzahl} Zugriffsprotokolleinträge nach ID geordnet, nach {@code nach}. */
    List<ProtokollZeile> zugriffProtokoll(Optional<Long> nach, int anzahl);

    default List<ProtokollZeile> zugriffProtokoll(Optional<Long> nach, int anzahl, Instant bis) {
        return zugriffProtokoll(nach, anzahl);
    }

    /** Höchstens {@code anzahl} Verzeichniseinträge nach ID geordnet, nach {@code nach}. */
    List<ProtokollZeile> benutzerVerzeichnis(Optional<Long> nach, int anzahl);

    default List<ProtokollZeile> benutzerVerzeichnis(Optional<Long> nach, int anzahl, Instant bis) {
        return benutzerVerzeichnis(nach, anzahl);
    }

    /** Höchstens {@code anzahl} Manifestblätter geordnet nach Tabelle und Zeilen-ID, nach {@code nach}. */
    List<ProtokollBlattZeile> protokollBlaetter(Optional<ProtokollBlattMarke> nach, int anzahl);
}
