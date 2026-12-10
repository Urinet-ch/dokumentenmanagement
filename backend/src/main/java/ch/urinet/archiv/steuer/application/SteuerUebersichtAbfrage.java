package ch.urinet.archiv.steuer.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface SteuerUebersichtAbfrage {
    List<Zeile> laden(int steuerjahr, String kategorie, int offset, int limit);

    List<Zeile> auswahl(int steuerjahr, List<UUID> markierungen);

    Seite seite(int steuerjahr, int offset, int limit);

    record Seite(List<Zeile> zeilen, List<Summe> summen) {
    }

    record Summe(String kategorieCode, String kategorieName, String waehrung,
                 BigDecimal kategorieSumme, BigDecimal jahresSumme) {
    }

    record Zeile(UUID markierungId, UUID dokumentId, int version, LocalDate datum, String partner, String kategorieCode,
                 String kategorieName, BigDecimal betrag, String waehrung, BigDecimal kategorieSumme,
                 BigDecimal jahresSumme, boolean teilbetrag, String begruendung) {
    }
}
