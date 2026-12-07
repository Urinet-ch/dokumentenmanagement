package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;

/** Unbestätigter KI-Vorschlag; er ist keine Steuermarkierung. */
public record SteuerVorschlag(String steuerjahr, String kategorieCode, BigDecimal betrag,
                              BigDecimal sicherheitSteuerjahr, BigDecimal sicherheitKategorie,
                              BigDecimal sicherheitBetrag, boolean bittePruefen, String waehrung) {
    public SteuerVorschlag(String steuerjahr, String kategorieCode, BigDecimal betrag,
                           BigDecimal sicherheitSteuerjahr, BigDecimal sicherheitKategorie,
                           BigDecimal sicherheitBetrag, boolean bittePruefen) {
        this(steuerjahr, kategorieCode, betrag, sicherheitSteuerjahr, sicherheitKategorie, sicherheitBetrag,
                bittePruefen, null);
    }

    public SteuerVorschlag(String steuerjahr, String kategorieCode, BigDecimal betrag,
                           BigDecimal sicherheitSteuerjahr, BigDecimal sicherheitKategorie,
                           BigDecimal sicherheitBetrag) {
        this(steuerjahr, kategorieCode, betrag, sicherheitSteuerjahr, sicherheitKategorie, sicherheitBetrag, true,
                null);
    }
}
