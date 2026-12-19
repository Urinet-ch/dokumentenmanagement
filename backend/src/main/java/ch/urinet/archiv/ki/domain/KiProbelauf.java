package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Dauerhafter Nachweis eines befristeten KI-Probelaufs. */
public final class KiProbelauf {

    public static final int MIN_DOKUMENTE = 20;
    public static final int MAX_DOKUMENTE = 30;
    public static final int MIN_BESTAETIGUNGEN = 20;
    public static final BigDecimal MAX_KORREKTURQUOTE = new BigDecimal("0.10");

    private KiProbelauf() {
    }

    public enum Status {
        OFFEN, GRENZE_ERREICHT, ABGESCHLOSSEN, ABGELAUFEN, ABGEBROCHEN
    }

    public enum Bewertung {
        UNVERAENDERT, KORRIGIERT, NICHT_ANWENDBAR
    }

    public record FeldAuswertung(String feld, int unveraendert, int korrigiert, int nichtAnwendbar,
                                 int fehlend, BigDecimal korrekturquote, boolean bewertbar, boolean ausreichend) {
        public FeldAuswertung {
            Objects.requireNonNull(feld, "feld");
            Objects.requireNonNull(korrekturquote, "korrekturquote");
            if (unveraendert < 0 || korrigiert < 0 || nichtAnwendbar < 0 || fehlend < 0) {
                throw new IllegalArgumentException("Auswertungszahlen dürfen nicht negativ sein");
            }
        }

        public static FeldAuswertung auswerten(String feld, int unveraendert, int korrigiert, int nichtAnwendbar,
                                                int fehlend) {
            int nenner = unveraendert + korrigiert;
            BigDecimal quote = nenner == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(korrigiert).divide(BigDecimal.valueOf(nenner), 4, RoundingMode.HALF_UP);
            return new FeldAuswertung(feld, unveraendert, korrigiert, nichtAnwendbar, fehlend, quote, nenner > 0,
                    fehlend == 0 && nenner >= MIN_BESTAETIGUNGEN);
        }

        public int nenner() {
            return unveraendert + korrigiert;
        }

        public boolean bestanden() {
            return ausreichend && nenner() >= MIN_BESTAETIGUNGEN
                    && korrekturquote.compareTo(MAX_KORREKTURQUOTE) <= 0;
        }
    }

    public record Auswertung(UUID id, Status status, int maxDokumente, int reserviert, int ohneErgebnis,
                             int konfigurationVersion, boolean konfigurationUnveraendert,
                             boolean vollstaendig, boolean abnahmeFaehig, List<FeldAuswertung> felder) {
        public Auswertung {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(status, "status");
            felder = List.copyOf(felder);
        }
    }
}
