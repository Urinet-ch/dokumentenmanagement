package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Driven Port: Token-Budget des öffentlichen Chatbots je Mandant und Kalendermonat ({@code public.mandant_budget}, Spec 03,
 * Req 6.4; design.md «Data Models»; der Monat gilt in {@code Europe/Zurich}). Ohne Zeile für den Monat gilt der Standard
 * {@code archiv.webseite.chat.monatsbudget-tokens}; eine Zeile des Betreibers setzt {@code tokens_max} je Mandant. Jede
 * laufende Frage hält eine eigene Reservierung mit eigener Kennung und einem Tokenbetrag. Die erste Frage läuft, solange
 * ein Rest da ist, und darf ihn überschreiten (Vorrang); weitere gleichzeitige Fragen laufen nur, wenn sie ganz ins Budget
 * passen. Die Wissensbasis (Spec 04) führt ein eigenes Budget und belastet dieses nicht.
 */
public interface MandantBudget {

    enum ReservierungsStatus {
        RESERVIERT,
        BUDGET_ERSCHOEPFT,
        BEREITS_LAUFEND
    }

    /** Ergebnis einer Reservierung; {@code id} ist die eigene Kennung und nur bei {@code RESERVIERT} gesetzt. */
    record Reservierung(ReservierungsStatus status, UUID id, LocalDate monat) {

        public Reservierung {
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(monat, "monat");
            if ((status == ReservierungsStatus.RESERVIERT) != (id != null)) {
                throw new IllegalArgumentException("Kennung passt nicht zum Status der Reservierung");
            }
        }

        public static Reservierung abgelehnt(ReservierungsStatus status, LocalDate monat) {
            return new Reservierung(status, null, monat);
        }
    }

    record Stand(LocalDate monat, long budgetTokens, long verbrauchteTokens) {
    }

    /** Liest den Stand des laufenden Monats, ohne eine Budgetzeile anzulegen. */
    Stand stand(MandantCode mandant);

    /** Reserviert atomar einen Platz und dessen Tokenbetrag im aktuellen Monat oder nennt den Grund der Ablehnung. */
    Reservierung reservieren(MandantCode mandant);

    /** Gibt genau diese Reservierung frei; idempotent, andere Reservierungen bleiben bestehen. */
    void freigeben(MandantCode mandant, Reservierung reservierung);

    /**
     * Rechnet {@code tokens} (≥ 0) atomar zum Verbrauch im Monat der Reservierung und zieht sie von deren Betrag ab.
     *
     * @return ob die Frage einen weiteren Modellaufruf machen darf: mit Vorrang immer, sonst nur, solange ihr Betrag oder
     *         das freie Budget ihn deckt
     */
    boolean verbrauchen(MandantCode mandant, Reservierung reservierung, long tokens);
}
