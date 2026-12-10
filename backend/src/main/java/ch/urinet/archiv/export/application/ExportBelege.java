package ch.urinet.archiv.export.application;

import ch.urinet.archiv.sicherheit.domain.Sichtregel;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Driven Port: was ein Jahresexport enthält (Spec 02, Req 7.1), aus der Datenbank des Mandanten im Kontext; nur
 * lesend, jede Abfrage mit eigener Zeitgrenze.
 */
public interface ExportBelege {

    /** Eine archivierte Datei: Schlüssel und Versions-ID unter {@code archiv/}, SHA-256 aus der Datenbank, Endung. */
    record Datei(String schluessel, String versionId, String sha256, String endung) {

        public Datei {
            Objects.requireNonNull(schluessel, "schluessel");
            Objects.requireNonNull(versionId, "versionId");
            Objects.requireNonNull(sha256, "sha256");
            Objects.requireNonNull(endung, "endung");
        }
    }

    /** Eine archivierte Fassung oder ein Anhang, der im Export unter dem Ordner seiner Hauptfassung liegt. */
    record Beilage(UUID id, Instant archiviert, List<Datei> dateien) {

        public Beilage {
            Objects.requireNonNull(id, "id");
            dateien = List.copyOf(dateien);
        }
    }

    /**
     * Ein archiviertes Dokument mit seinen Dateien: die PDF/A-Fassung, bei {@code pdfa_fehlt} die aktiven Originale.
     * Eine Nebenfassung wird unter {@code beilageZu} abgelegt; ohne sichtbare archivierte Hauptfassung ist der
     * Verweis {@code null}.
     */
    record Beleg(UUID id, String art, LocalDate datum, Instant eingang, Instant archiviert, String partner,
                 String belegnummer, String richtung, BigDecimal betrag, String waehrung, List<Datei> dateien,
                 List<Beilage> beilagen, boolean hauptfassung, UUID beilageZu) {

        public Beleg {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(eingang, "eingang");
            dateien = List.copyOf(dateien);
            beilagen = List.copyOf(beilagen);
        }

        public Beleg(UUID id, String art, LocalDate datum, Instant eingang, Instant archiviert, String partner,
                     String belegnummer, String richtung, BigDecimal betrag, String waehrung, List<Datei> dateien) {
            this(id, art, datum, eingang, archiviert, partner, belegnummer, richtung, betrag, waehrung, dateien,
                    List.of());
        }

        public Beleg(UUID id, String art, LocalDate datum, Instant eingang, Instant archiviert, String partner,
                     String belegnummer, String richtung, BigDecimal betrag, String waehrung, List<Datei> dateien,
                     List<Beilage> beilagen) {
            this(id, art, datum, eingang, archiviert, partner, belegnummer, richtung, betrag, waehrung, dateien,
                    beilagen, true, null);
        }
    }

    /**
     * Eine Datei eines Tages-Manifests unter {@code manifest/} ({@code json}, {@code sig}, {@code <dienst>.tsr}, …).
     * Die Versions-ID bleibt als Nachweiswert erhalten; der Export liest anhand von Schlüssel und SHA-256.
     */
    record Manifestdatei(LocalDate datum, String endung, String schluessel, String versionId, String sha256) {
    }

    /** Höchstens {@code anzahl} archivierte Dokumente des Geschäftsjahres nach ID geordnet, nach {@code nach}. */
    List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl);

    /** Mit Treuhänder-Sicht im Privatmandanten nach bestätigtem Steuerjahr und Sichtregel statt Geschäftsjahr. */
    default List<Beleg> seite(int geschaeftsjahr, Optional<UUID> nach, int anzahl, Optional<Sichtregel> sicht) {
        if (sicht.isPresent()) {
            throw new UnsupportedOperationException("Dokumentensicht im Jahresexport nicht angebunden");
        }
        return seite(geschaeftsjahr, nach, anzahl);
    }

    /** Alle Dateien der Manifeste mit Datum von {@code von} bis {@code bis} (beide inklusive), nach Datum. */
    List<Manifestdatei> manifeste(LocalDate von, LocalDate bis);
}
