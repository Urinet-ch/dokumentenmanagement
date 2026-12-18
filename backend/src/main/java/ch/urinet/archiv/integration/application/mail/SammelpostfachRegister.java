package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.Postfach;

import java.util.Objects;
import java.util.Optional;

/** Konfiguration und gemeinsame Kontoprüfung des Sammelpostfachs im Schema {@code public}. */
public interface SammelpostfachRegister {

    Optional<Einstellung> laden();

    void kontoSperren(Postfach postfach);

    boolean alsMandantenpostfachEingerichtet(Postfach postfach);

    boolean alsSammelpostfachEingerichtet(Postfach postfach);

    void speichern(Postfach postfach, byte[] passwortVerschluesselt);

    boolean abschalten();

    record Einstellung(Postfach postfach, byte[] passwortVerschluesselt, boolean aktiv) {
        public Einstellung {
            Objects.requireNonNull(postfach, "postfach");
            Objects.requireNonNull(passwortVerschluesselt, "passwortVerschluesselt");
        }

        @Override
        public String toString() {
            return "Einstellung[aktiv=" + aktiv + "]";
        }
    }
}
