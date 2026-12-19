package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/** Konfiguration und gemeinsame Kontoprüfung des Sammelpostfachs im Schema {@code public}. */
public interface SammelpostfachRegister {

    Optional<Einstellung> laden();

    void kontoSperren(Postfach postfach);

    boolean alsMandantenpostfachEingerichtet(Postfach postfach);

    boolean alsSammelpostfachEingerichtet(Postfach postfach);

    boolean absenderSpeichern(MandantCode mandant, Zulassungsliste zulassung);

    Optional<MandantCode> mandantFuerAbsender(String adresse);

    record MailEintrag(String absender, MandantCode mandant, PostfachPort.Ziel ziel) {
    }

    Optional<MailEintrag> mailEintrag(String messageIdSha256);

    boolean mailMessageEintragen(String messageIdSha256, String absender, MandantCode mandant);

    void mailZielSetzen(String messageIdSha256, PostfachPort.Ziel ziel);

    void mailMessageLoeschen(String messageIdSha256);

    void speichern(Postfach postfach, byte[] passwortVerschluesselt);

    boolean abschalten();

    record Einstellung(Postfach postfach, byte[] passwortVerschluesselt, boolean aktiv, Instant geaendert) {
        public Einstellung {
            Objects.requireNonNull(postfach, "postfach");
            Objects.requireNonNull(passwortVerschluesselt, "passwortVerschluesselt");
            Objects.requireNonNull(geaendert, "geaendert");
        }

        public Einstellung(Postfach postfach, byte[] passwortVerschluesselt, boolean aktiv) {
            this(postfach, passwortVerschluesselt, aktiv, Instant.EPOCH);
        }

        @Override
        public String toString() {
            return "Einstellung[aktiv=" + aktiv + "]";
        }
    }
}
