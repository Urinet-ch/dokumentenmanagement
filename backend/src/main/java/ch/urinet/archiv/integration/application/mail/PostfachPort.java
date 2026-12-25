package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.integration.domain.mail.Absenderpruefung;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import ch.urinet.archiv.integration.domain.mail.Zulassungsliste;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Driven Port zum Postfach des Mail-Eingangs (Spec 02, Req 1.1, 1.4, 1.5; design.md «E-Mail-Eingang»): IMAP über TLS.
 * Ein Abruf liest höchstens {@code max} Nachrichten aus {@code INBOX}, übergibt jede dem {@link Verarbeiter} und
 * verschiebt sie danach in den Ordner, den er nennt. Scheitert der Verarbeiter, bleibt die Nachricht in {@code INBOX}
 * und der nächste Abruf versucht es wieder. Die Dateien einer Nachricht gelten nur während des Aufrufs.
 */
public interface PostfachPort {

    /** @throws PostfachNichtErreichbar wenn Verbindung, Anmeldung oder Ordner scheitern */
    Abruf abrufen(Postfach postfach, String passwort, int max, Verarbeiter verarbeiter);

    /**
     * Ruft zugelassene Absender vor Nachrichten für die Quarantäne ab. Adapter ohne getrennte Mengenbegrenzung
     * behalten den bisherigen Abrufweg bei.
     */
    default Abruf abrufen(Postfach postfach, String passwort, int maxZugelassen, int maxQuarantaene,
                          Zulassungsliste zulassung, Verarbeiter verarbeiter) {
        return abrufen(postfach, passwort, Math.addExact(maxZugelassen, maxQuarantaene), verarbeiter);
    }

    /**
     * Liest ein Label ab einem Datum, ohne Ordner- oder Nachrichtenstatus zu verändern (Spec 09, Req 7.2).
     * Adapter ohne diese Betriebsart unterstützen keinen Gmail-Import.
     */
    default Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit, int max,
                                   Verarbeiter verarbeiter) {
        throw new UnsupportedOperationException("Nur lesender IMAP-Abruf ist nicht verfügbar");
    }

    /**
     * Liest neue Gmail-Nachrichten ab dem gespeicherten UID-Cursor. Der Fortschritt wird nach jeder erfolgreich
     * verarbeiteten Nachricht gemeldet; bei einer geänderten UIDVALIDITY beginnt der Adapter wieder bei UID 0.
     */
    default Abruf abrufenNurLesend(Postfach postfach, String passwort, String label, LocalDate seit,
                                   Optional<GmailFortschritt> fortschritt, int max, Verarbeiter verarbeiter,
                                   Consumer<GmailFortschritt> fortschrittSpeichern) {
        return abrufenNurLesend(postfach, passwort, label, seit, max, verarbeiter);
    }

    @FunctionalInterface
    interface Verarbeiter {
        Ziel verarbeiten(Nachricht nachricht) throws Exception;

        default void zuGross(String messageId) throws Exception {
            throw new IllegalStateException("Übergrosse Nachricht kann nicht verbucht werden");
        }

        default void zerlegungAbgelehnt(String messageId) throws Exception {
            throw new IllegalStateException("Nachricht kann nicht als abgelehnt verbucht werden");
        }

        default void zerlegungAbgelehnt(String messageId, Absenderpruefung absenderpruefung) throws Exception {
            zerlegungAbgelehnt(messageId);
        }

        default void zerlegungAbgelehnt(String messageId, Absenderpruefung absenderpruefung,
                                        Optional<String> absender) throws Exception {
            zerlegungAbgelehnt(messageId, absenderpruefung);
        }
    }

    /** IMAP-Ordner nach der Verarbeitung (Req 1.4, 1.5). */
    enum Ziel {
        ARCHIVIERT, QUARANTAENE
    }

    /**
     * Eine Nachricht aus {@code INBOX}.
     *
     * @param messageId Message-ID; fehlt sie im Kopf, {@code sha256:<Prüfsumme der Nachricht>}
     * @param absender  Adresse aus {@code From}, nur wenn es genau eine gibt
     * @param absenderpruefung begrenztes Ergebnis des konfigurierten Empfangsservers, ohne vollständige Kopfzeilen
     * @param eml       die Nachricht unverändert (RFC 5322)
     * @param anhaenge  alle Teile, die kein Text der Nachricht sind, decodiert, auch aus angehängten Nachrichten
     * @param text      Text der Nachricht ({@code text/plain}, sonst {@code text/html} ohne Markup), leer ohne Text
     */
    record Nachricht(String messageId, Optional<String> absender, Optional<String> betreff, Optional<Instant> datum,
                     Path eml, List<Anhang> anhaenge, String text, Absenderpruefung absenderpruefung) {
        public Nachricht(String messageId, Optional<String> absender, Optional<String> betreff, Optional<Instant> datum,
                         Path eml, List<Anhang> anhaenge, String text) {
            this(messageId, absender, betreff, datum, eml, anhaenge, text, Absenderpruefung.NICHT_ERMITTELT);
        }

        public Nachricht(String messageId, Optional<String> absender, Optional<String> betreff, Optional<Instant> datum,
                         Path eml, List<Anhang> anhaenge, String text, boolean absenderBestaetigt) {
            this(messageId, absender, betreff, datum, eml, anhaenge, text,
                    Absenderpruefung.ausBestaetigung(absenderBestaetigt));
        }

        public Nachricht {
            Objects.requireNonNull(messageId, "messageId");
            Objects.requireNonNull(absender, "absender");
            Objects.requireNonNull(betreff, "betreff");
            Objects.requireNonNull(datum, "datum");
            Objects.requireNonNull(eml, "eml");
            anhaenge = List.copyOf(anhaenge);
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(absenderpruefung, "absenderpruefung");
        }

        public boolean absenderBestaetigt() {
            return absenderpruefung.bestaetigt();
        }
    }

    /** Ein Anhang als Datei mit dem Namen aus der Nachricht (nur zur Anzeige, Spec 01, Req 3.9). */
    record Anhang(Path datei, Optional<String> name) {
        public Anhang {
            Objects.requireNonNull(datei, "datei");
            Objects.requireNonNull(name, "name");
        }
    }

    /** Anzahl verarbeiteter und gescheiterter Nachrichten eines Abrufs. */
    record Abruf(int verarbeitet, int gescheitert, int zurueckgestellt, int wiederholtGescheitert,
                 int quarantaene) {
        public Abruf(int verarbeitet, int gescheitert) {
            this(verarbeitet, gescheitert, 0, 0, 0);
        }

        public Abruf(int verarbeitet, int gescheitert, int zurueckgestellt) {
            this(verarbeitet, gescheitert, zurueckgestellt, 0, 0);
        }

        public Abruf(int verarbeitet, int gescheitert, int zurueckgestellt, int wiederholtGescheitert) {
            this(verarbeitet, gescheitert, zurueckgestellt, wiederholtGescheitert, 0);
        }

        public Abruf {
            if (verarbeitet < 0 || gescheitert < 0 || zurueckgestellt < 0 || wiederholtGescheitert < 0
                    || quarantaene < 0 || quarantaene > verarbeitet) {
                throw new IllegalArgumentException("Ungültige Mail-Abrufzahlen");
            }
        }
    }

    /** Höchste verarbeitete UID eines Labels innerhalb seiner aktuellen UIDVALIDITY. */
    record GmailFortschritt(String label, long uidValidity, long uid) {
        public GmailFortschritt {
            if (label == null || label.isBlank() || uidValidity < 1 || uid < 0) {
                throw new IllegalArgumentException("Ungültiger Gmail-Fortschritt");
            }
        }
    }
}
