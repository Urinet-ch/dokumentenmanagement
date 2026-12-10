package ch.urinet.archiv.steuer.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record SteuerExportZeile(int steuerjahr, String kategorieCode, String kategorieName, LocalDate datum,
                                String partner, BigDecimal betrag, String waehrung, String status, UUID dokumentId,
                                boolean teilbetrag, String begruendung, BigDecimal kategorieSumme,
                                BigDecimal jahresSumme) {
}
