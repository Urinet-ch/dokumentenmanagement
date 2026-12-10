package ch.urinet.archiv.steuer.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Nur archivierte PDF/A-Dateien und bestätigte Markierungen, nach Dokument gruppiert. */
public record SteuerMappeInhalt(List<Beleg> belege) {
    public SteuerMappeInhalt {
        belege = List.copyOf(belege);
    }

    public record Beleg(UUID dokumentId, LocalDate datum, String partner, int seiten,
                        String schluessel, String versionId, String sha256, List<Markierung> markierungen) {
        public Beleg {
            markierungen = List.copyOf(markierungen);
            if (dokumentId == null || seiten < 1 || schluessel == null || versionId == null || sha256 == null
                    || markierungen.isEmpty()) {
                throw new IllegalArgumentException("Unvollständige PDF/A-Referenz der Steuer-Mappe");
            }
        }

        public String sortierKategorie() {
            return markierungen.getFirst().kategorieCode();
        }
    }

    public record Markierung(UUID id, String kategorieCode, String kategorieName, BigDecimal betrag,
                             String waehrung) {
    }
}
