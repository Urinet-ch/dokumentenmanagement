package ch.urinet.archiv.steuer.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record SteuerMarkierung(
        UUID id,
        UUID dokumentId,
        int version,
        int steuerjahr,
        SteuerKategorie kategorie,
        SteuerMarkierungStatus status,
        SteuerMarkierungStatus statusVorher,
        BigDecimal betrag,
        String waehrung,
        SteuerBetragQuelle betragQuelle,
        boolean teilbetrag,
        String begruendung,
        String geaendertVon,
        Instant zeitUtc) {

    public SteuerMarkierung {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(dokumentId, "dokumentId");
        Objects.requireNonNull(kategorie, "kategorie");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(betragQuelle, "betragQuelle");
        Objects.requireNonNull(geaendertVon, "geaendertVon");
        Objects.requireNonNull(zeitUtc, "zeitUtc");
        if (version < 1 || steuerjahr < 1 || steuerjahr > 9999) {
            throw new IllegalArgumentException("Version oder Steuerjahr ungültig");
        }
        betrag = betragPruefen(betrag);
        waehrung = waehrungPruefen(waehrung);
        begruendung = begruendung == null || begruendung.isBlank() ? null : begruendung.strip();
        if ((betragQuelle == SteuerBetragQuelle.MANUELL || teilbetrag) && begruendung == null) {
            throw new IllegalArgumentException("Begründung fehlt");
        }
        if (begruendung != null && (begruendung.codePointCount(0, begruendung.length()) > 1000
                || begruendung.codePoints().anyMatch(Character::isISOControl))) {
            throw new IllegalArgumentException("Begründung ungültig");
        }
        if (geaendertVon.isBlank()) {
            throw new IllegalArgumentException("Benutzer fehlt");
        }
    }

    public static SteuerMarkierung neu(UUID id, UUID dokumentId, int jahr, SteuerKategorie kategorie,
                                       BigDecimal betrag, String waehrung, SteuerBetragQuelle quelle,
                                       boolean teilbetrag, String begruendung, String benutzer, Instant zeit) {
        return new SteuerMarkierung(id, dokumentId, 1, jahr, kategorie, SteuerMarkierungStatus.VORGESCHLAGEN, null,
                betrag, waehrung, quelle, teilbetrag, begruendung, benutzer, zeit);
    }

    public SteuerMarkierung aendern(int jahr, SteuerKategorie neueKategorie, BigDecimal neuerBetrag,
                                    String neueWaehrung, SteuerBetragQuelle neueQuelle, boolean neuerTeilbetrag,
                                    String neueBegruendung, String benutzer, Instant zeit) {
        return new SteuerMarkierung(id, dokumentId, Math.addExact(version, 1), jahr, neueKategorie,
                SteuerMarkierungStatus.VORGESCHLAGEN, status, neuerBetrag, neueWaehrung, neueQuelle,
                neuerTeilbetrag, neueBegruendung, benutzer, zeit);
    }

    public SteuerMarkierung gemeinsameFelderAendern(int jahr, SteuerKategorie neueKategorie, String neueBegruendung,
                                                    String benutzer, Instant zeit) {
        return aendern(jahr, neueKategorie, betrag, waehrung, betragQuelle, teilbetrag, neueBegruendung, benutzer, zeit);
    }

    public SteuerMarkierung statusSetzen(SteuerMarkierungStatus neuerStatus, String benutzer, Instant zeit) {
        if (neuerStatus == SteuerMarkierungStatus.VORGESCHLAGEN || neuerStatus == status
                || status == SteuerMarkierungStatus.ABGELEHNT) {
            throw new IllegalArgumentException("Statuswechsel ungültig");
        }
        if (neuerStatus == SteuerMarkierungStatus.BESTAETIGT && status != SteuerMarkierungStatus.VORGESCHLAGEN) {
            throw new IllegalArgumentException("Nur ein Vorschlag kann bestätigt werden");
        }
        return new SteuerMarkierung(id, dokumentId, Math.addExact(version, 1), steuerjahr, kategorie, neuerStatus,
                status, betrag, waehrung, betragQuelle, teilbetrag, begruendung, benutzer, zeit);
    }

    public boolean zaehltAlsBestaetigt(boolean dokumentArchiviert) {
        return dokumentArchiviert && status == SteuerMarkierungStatus.BESTAETIGT;
    }

    private static BigDecimal betragPruefen(BigDecimal betrag) {
        Objects.requireNonNull(betrag, "betrag");
        if (betrag.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        if ((long) betrag.precision() - betrag.scale() > 10) {
            throw new IllegalArgumentException("Betrag ausserhalb NUMERIC(12,2)");
        }
        if (betrag.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Betrag hat mehr als zwei Dezimalstellen");
        }
        try {
            BigDecimal betragMitSkala = betrag.setScale(2, RoundingMode.UNNECESSARY);
            if (betragMitSkala.precision() > 12) {
                throw new IllegalArgumentException("Betrag ausserhalb NUMERIC(12,2)");
            }
            return betragMitSkala;
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Betrag hat mehr als zwei Dezimalstellen", e);
        }
    }

    private static String waehrungPruefen(String waehrung) {
        Objects.requireNonNull(waehrung, "waehrung");
        String normalisiert = waehrung.strip();
        if (!normalisiert.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Währung ungültig");
        }
        return normalisiert;
    }
}
