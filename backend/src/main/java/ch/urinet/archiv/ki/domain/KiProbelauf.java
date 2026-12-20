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
                                 int nichtAnwendbarMitVorschlag,
                                 int fehlend, BigDecimal korrekturquote, boolean bewertbar, boolean ausreichend,
                                 String grundNichtBeurteilt) {
        public FeldAuswertung {
            Objects.requireNonNull(feld, "feld");
            Objects.requireNonNull(korrekturquote, "korrekturquote");
            if (unveraendert < 0 || korrigiert < 0 || nichtAnwendbar < 0 || fehlend < 0
                    || nichtAnwendbarMitVorschlag < 0 || nichtAnwendbarMitVorschlag > nichtAnwendbar) {
                throw new IllegalArgumentException("Auswertungszahlen dürfen nicht negativ sein");
            }
        }

        public static FeldAuswertung auswerten(String feld, int unveraendert, int korrigiert, int nichtAnwendbar,
                                                int fehlend) {
            return auswerten(feld, unveraendert, korrigiert, nichtAnwendbar, fehlend, 0);
        }

        public static FeldAuswertung auswerten(String feld, int unveraendert, int korrigiert, int nichtAnwendbar,
                                                int fehlend, int nichtAnwendbarMitVorschlag) {
            int nenner = unveraendert + korrigiert;
            BigDecimal quote = nenner == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(korrigiert).divide(BigDecimal.valueOf(nenner), 4, RoundingMode.HALF_UP);
            String grund = nenner == 0 && fehlend == 0
                    ? (nichtAnwendbarMitVorschlag > 0 ? "ausschliesslich nicht anwendbar, Vorschlag vorhanden"
                    : nichtAnwendbar > 0 ? "ausschliesslich nicht anwendbar" : "kein Dokument beurteilbar")
                    : null;
            return new FeldAuswertung(feld, unveraendert, korrigiert, nichtAnwendbar, nichtAnwendbarMitVorschlag,
                    fehlend, quote,
                    nenner + fehlend > 0, fehlend == 0 && nenner >= MIN_BESTAETIGUNGEN, grund);
        }

        public int nenner() {
            return unveraendert + korrigiert;
        }

        public boolean bestanden() {
            return ausreichend && nenner() >= MIN_BESTAETIGUNGEN
                    && korrekturquote.compareTo(MAX_KORREKTURQUOTE) <= 0;
        }

        public boolean nichtBeurteilt() {
            return grundNichtBeurteilt != null;
        }

        public boolean annehmbar() {
            return nichtBeurteilt() && nichtAnwendbarMitVorschlag == 0;
        }
    }

    public record Auswertung(UUID id, Status status, int maxDokumente, int reserviert, int ohneErgebnis,
                             int konfigurationVersion, boolean konfigurationUnveraendert,
                             boolean vollstaendig, boolean abnahmeFaehig, boolean neuesterLauf,
                             List<FeldAuswertung> felder) {
        public Auswertung {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(status, "status");
            felder = List.copyOf(felder);
        }

        public List<String> nichtBeurteilteFelder() {
            return felder.stream().filter(FeldAuswertung::annehmbar).map(FeldAuswertung::feld).sorted().toList();
        }

        public boolean mitAnnahmeAbnahmeFaehig() {
            boolean abgeschlossen = status != Status.OFFEN && status != Status.GRENZE_ERREICHT
                    || status == Status.GRENZE_ERREICHT && reserviert == maxDokumente;
            return abgeschlossen && neuesterLauf && konfigurationUnveraendert && reserviert >= MIN_DOKUMENTE
                    && ohneErgebnis == 0 && !felder.isEmpty()
                    && felder.stream().anyMatch(FeldAuswertung::bestanden)
                    && felder.stream().allMatch(f -> f.bestanden() || f.annehmbar());
        }
    }

    public record Bereinigung(int vorschlaege, int offeneLaeufe) {
    }
}
