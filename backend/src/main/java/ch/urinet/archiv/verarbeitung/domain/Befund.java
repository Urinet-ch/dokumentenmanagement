package ch.urinet.archiv.verarbeitung.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Befund der Überwachung (Req 16.5): Quelle, Gegenstand (Dokument-ID, Datum des Manifests oder Sicherungscode) und
 * Status. Der Schlüssel besteht nur aus diesen drei Teilen und enthält damit nur IDs und Status (Req 16.7); je Schlüssel
 * geht genau eine Mail. Wechselt ein Dokument den Status und steht wieder zu lange, ist das ein neuer Befund.
 */
public record Befund(Quelle quelle, String gegenstand, String status, Instant erstmals, TokenDetails token) {

    public record TokenDetails(String id, String scope, Optional<Instant> ablauf, String benutzer, Optional<String> ip) {
        public TokenDetails {
            Objects.requireNonNull(id);
            Objects.requireNonNull(scope);
            Objects.requireNonNull(ablauf);
            Objects.requireNonNull(benutzer);
            Objects.requireNonNull(ip);
        }

        public TokenDetails(String id, String scope, Optional<Instant> ablauf, String benutzer) {
            this(id, scope, ablauf, benutzer, Optional.empty());
        }
    }

    public static final String DUBLETTENPRUEFUNG_FEHLER = "DUBLETTENPRUEFUNG_FEHLER";
    /** Stapel in {@code GETRENNT}, alle Dokumente entschieden, Abschluss länger als die Grenze offen (Spec 09, 28.9). */
    public static final String STAPEL_ABSCHLUSS_OFFEN = "STAPEL_ABSCHLUSS_OFFEN";
    public static final String LOKALER_VORSCHLAG_AUSSTEHEND = "LOKALER_VORSCHLAG_AUSSTEHEND";
    public static final String LESEABRUF_SCHWELLE_ERREICHT = "LESEABRUF_SCHWELLE_ERREICHT";
    public static final String STAPEL_ENTSCHEID_UNGUELTIG = "STAPEL_ENTSCHEID_UNGUELTIG";
    /** Ein Benutzer hat einen neuen Passkey eingerichtet (Entscheid Fabian 23.12.2026); je Passkey eine Mail. */
    public static final String PASSKEY_EINGERICHTET = "PASSKEY_EINGERICHTET";
    public static final String SFTP_SITZUNGSKONTINGENT_ERREICHT = "SFTP_SITZUNGSKONTINGENT_ERREICHT";
    public static final String ZUGANG_GEAENDERT = "ZUGANG_GEAENDERT";
    public static final String ZUGANG_NOTFALL = "ZUGANG_NOTFALL";
    /**
     * Gegenstand der Dienstkonto-Alarme (Quelle {@code VERWALTUNGSALARM}): stabil statt je Ablehnung neu, damit
     * wiederholte Ablehnungen bis zur Erledigung nur eine Mail auslösen.
     */
    public static final String DIENSTKONTO = "dienstkonto";

    private static final Pattern GEGENSTAND = Pattern.compile("[A-Za-z0-9-]{1,64}");
    private static final Pattern STATUS = Pattern.compile("[A-Z0-9_]{1,40}");

    public enum Quelle {
        DOKUMENT, MANIFEST, SICHERUNG, VERWALTUNG, ABGLEICH, VERWALTUNGSALARM, SCAN, PASSKEY, APITOKEN, ZUGANG,
        CHAT_BUDGET, LOKALE_KLASSIFIZIERUNG;

        /** Präfix der Schlüssel dieser Quelle in der Tabelle {@code alarm}. */
        public String praefix() {
            return name().toLowerCase(Locale.ROOT) + ":";
        }
    }

    public Befund {
        Objects.requireNonNull(quelle, "quelle");
        if (gegenstand == null || !GEGENSTAND.matcher(gegenstand).matches()) {
            throw new IllegalArgumentException("Gegenstand eines Befunds nur aus Buchstaben, Ziffern und «-»");
        }
        if (status == null || !STATUS.matcher(status).matches()) {
            throw new IllegalArgumentException("Status eines Befunds nur aus Grossbuchstaben, Ziffern und «_»");
        }
        if ((quelle == Quelle.APITOKEN) != (token != null)) {
            throw new IllegalArgumentException("Tokenangaben passen nicht zur Alarmquelle");
        }
    }

    public Befund(Quelle quelle, String gegenstand, String status, Instant erstmals) {
        this(quelle, gegenstand, status, erstmals, null);
    }

    public Befund(Quelle quelle, String gegenstand, String status) {
        this(quelle, gegenstand, status, null);
    }

    public String schluessel() {
        return quelle.praefix() + gegenstand + ":" + status;
    }
}
