package ch.urinet.archiv.ki.domain.oeffentlich;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

/** Grenzwerte des öffentlichen Chat-Budgets. */
public final class ChatBudgetGrenzen {

    public static final List<Integer> ALARMSCHWELLEN_PROZENT = List.of(50, 80, 100);
    private static final DateTimeFormatter JAHR_MONAT = DateTimeFormatter.ofPattern("yyyyMM");
    private static final DateTimeFormatter JAHR_MONAT_TAG = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final BigDecimal tagesanteil;

    public ChatBudgetGrenzen(BigDecimal tagesanteil) {
        if (tagesanteil == null || tagesanteil.signum() <= 0
                || tagesanteil.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("archiv.webseite.chat.tagesbudget-anteil muss grösser als 0 und höchstens 1 sein");
        }
        this.tagesanteil = tagesanteil;
    }

    /** Tagesgrenze wird abgerundet; ein positives Monatsbudget behält mindestens ein Token pro Tag. */
    public long tageskontingent(long monatsbudget) {
        if (monatsbudget < 0) {
            throw new IllegalArgumentException("Monatsbudget darf nicht negativ sein");
        }
        if (monatsbudget == 0) {
            return 0;
        }
        long anteil = BigDecimal.valueOf(monatsbudget).multiply(tagesanteil)
                .setScale(0, RoundingMode.FLOOR).longValueExact();
        return Math.max(1, anteil);
    }

    /** Monatsbudget und Tageskontingent haben noch einen Rest: Eine einzelne Frage darf laufen und ihn überschreiten. */
    public boolean restVorhanden(long monatsbudget, long verbrauch, long tagesverbrauch) {
        return verbrauch < monatsbudget && tagesverbrauch < tageskontingent(monatsbudget);
    }

    /** {@code bedarf} Tokens passen neben Verbrauch und bestehenden Reservierungen ganz in Monatsbudget und Tageskontingent. */
    public boolean gedeckt(long monatsbudget, long verbrauch, long tagesverbrauch, long reserviert, long bedarf) {
        return reserviert + bedarf <= Math.min(monatsbudget - verbrauch, tageskontingent(monatsbudget) - tagesverbrauch);
    }

    public List<Integer> erreichteAlarmschwellen(long monatsbudget, long verbrauch) {
        if (monatsbudget < 0 || verbrauch < 0) {
            throw new IllegalArgumentException("Budget und Verbrauch dürfen nicht negativ sein");
        }
        if (monatsbudget == 0) {
            return List.of();
        }
        return ALARMSCHWELLEN_PROZENT.stream()
                .filter(prozent -> BigDecimal.valueOf(verbrauch).multiply(BigDecimal.valueOf(100))
                        .compareTo(BigDecimal.valueOf(monatsbudget).multiply(BigDecimal.valueOf(prozent))) >= 0)
                .toList();
    }

    /** Der Monat im Status macht den Alarm-Schlüssel je Mandant und Schwelle einmalig pro Monat. */
    public static String alarmStatus(int prozent, LocalDate monat) {
        if (!ALARMSCHWELLEN_PROZENT.contains(prozent)) {
            throw new IllegalArgumentException("Unbekannte Chat-Budget-Alarmschwelle");
        }
        Objects.requireNonNull(monat, "monat");
        if (monat.getDayOfMonth() != 1) {
            throw new IllegalArgumentException("Budgetmonat muss am Monatsersten beginnen");
        }
        return "CHAT_BUDGET_" + prozent + "_" + JAHR_MONAT.format(monat);
    }

    /** Das Datum im Status macht den Tagesalarm je Mandant einmalig pro Zürcher Kalendertag. */
    public static String tagesalarmStatus(LocalDate tag) {
        Objects.requireNonNull(tag, "tag");
        return "CHAT_BUDGET_TAG_" + JAHR_MONAT_TAG.format(tag);
    }
}
