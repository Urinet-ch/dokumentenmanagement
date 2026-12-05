package ch.urinet.archiv.steuer.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface SteuerUebersichtAbfrage {
    List<Zeile> laden(int steuerjahr);

    record Zeile(UUID markierungId, UUID dokumentId, int version, LocalDate datum, String partner, String kategorieCode,
                 String kategorieName, BigDecimal betrag, String waehrung, BigDecimal kategorieSumme,
                 BigDecimal jahresSumme, boolean teilbetrag, String begruendung) {
    }
}
