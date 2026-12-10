package ch.urinet.archiv.ki.application;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Prüft das konfigurierte Monatsbudget vor jedem Dokument im ausdrücklich gestarteten Nachlauf. */
@ApplicationScoped
public class SteuerNachlaufBudget {

    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    private final KiVerbrauchPort verbrauch;
    private final long monatsbudget;

    public SteuerNachlaufBudget(KiVerbrauchPort verbrauch,
                                @ConfigProperty(name = "archiv.steuer.nachlauf.monatsbudget-tokens",
                                        defaultValue = "0") long monatsbudget) {
        if (monatsbudget < 0) {
            throw new IllegalArgumentException("Steuer-Nachlaufbudget darf nicht negativ sein");
        }
        this.verbrauch = verbrauch;
        this.monatsbudget = monatsbudget;
    }

    public boolean darfFortsetzen() {
        if (monatsbudget == 0) {
            return false;
        }
        LocalDate monatsanfang = LocalDate.now(ZUERICH).withDayOfMonth(1);
        Instant seit = monatsanfang.atStartOfDay(ZUERICH).toInstant();
        return verbrauch.tokensSeit(KiVerbrauchPort.STEUER_NACHLAUF, seit) < monatsbudget;
    }
}
