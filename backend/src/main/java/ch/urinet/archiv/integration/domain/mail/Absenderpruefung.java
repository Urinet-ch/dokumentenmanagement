package ch.urinet.archiv.integration.domain.mail;

import java.util.Objects;
import java.util.Optional;

/** Begrenzter Herkunftsnachweis aus dem obersten Authentication-Results-Kopf. */
public record Absenderpruefung(boolean bestaetigt, Grund grund, Optional<String> authservId,
                               DmarcErgebnis dmarcErgebnis) {

    public static final Absenderpruefung NICHT_ERMITTELT = new Absenderpruefung(false, Grund.NICHT_ERMITTELT,
            Optional.empty(), DmarcErgebnis.NICHT_ERMITTELT);

    public Absenderpruefung {
        Objects.requireNonNull(grund, "grund");
        Objects.requireNonNull(authservId, "authservId");
        Objects.requireNonNull(dmarcErgebnis, "dmarcErgebnis");
        if (bestaetigt != (grund == Grund.BESTAETIGT)
                || bestaetigt && dmarcErgebnis != DmarcErgebnis.PASS) {
            throw new IllegalArgumentException("Absenderprüfungsdaten sind widersprüchlich");
        }
        authservId.ifPresent(id -> {
            if (!id.matches("[A-Za-z0-9._-]{1,255}")) {
                throw new IllegalArgumentException("Ungültige authserv-id");
            }
        });
    }

    public static Absenderpruefung ausBestaetigung(boolean bestaetigt) {
        return bestaetigt
                ? new Absenderpruefung(true, Grund.BESTAETIGT, Optional.empty(), DmarcErgebnis.PASS)
                : NICHT_ERMITTELT;
    }

    public enum Grund {
        BESTAETIGT,
        NICHT_ERMITTELT,
        AUTHSERV_ID_NICHT_KONFIGURIERT,
        AUTHSERV_ID_UNGUELTIG,
        AUTHSERV_ID_ABWEICHEND,
        ABSENDER_NICHT_EINDEUTIG,
        ERGEBNIS_FEHLT,
        ERGEBNIS_UNGUELTIG,
        DMARC_FEHLT,
        DMARC_MEHRDEUTIG,
        DMARC_NICHT_PASS,
        HEADER_FROM_FEHLT,
        HEADER_FROM_ABWEICHEND
    }

    public enum DmarcErgebnis {
        NICHT_ERMITTELT,
        FEHLT,
        UNGUELTIG,
        MEHRDEUTIG,
        PASS,
        FAIL,
        ANDERES
    }
}
