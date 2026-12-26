package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantVerzeichnis;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * API-Tokens anlegen, auflisten und widerrufen (Req 2.5, 2.20; REST nur mit A14, sonst das Admin-Kommando). Das
 * Geheimnis gibt nur {@link #erstellen} einmal zurück; gespeichert wird nur sein abgeleiteter Hash. Geloggt werden nur
 * ID, Mandant und Scope.
 */
@ApplicationScoped
public class ApiTokenVerwaltung {

    static final int NAME_MAX = 100;
    static final int GUELTIGKEIT_MAX_JAHRE = 5;
    static final int KLASSIFIZIEREN_GUELTIGKEIT_MAX_JAHRE = 1;
    private static final ZoneId ZEITZONE = ZoneId.of("Europe/Zurich");
    private static final Logger LOG = Logger.getLogger(ApiTokenVerwaltung.class);

    private final ApiClientRegister register;
    private final GeheimnisHasher hasher;
    private final MandantVerzeichnis verzeichnis;
    private final HashSperre sperre;
    private final BenutzerVerzeichnisPflege benutzerVerzeichnis;
    private final SchluesselEreignisProtokoll ereignisse;
    private final ApiTokenAlarm alarm;
    private final Clock uhr;
    private final SecureRandom zufall = new SecureRandom();

    @Inject
    public ApiTokenVerwaltung(ApiClientRegister register, GeheimnisHasher hasher, MandantVerzeichnis verzeichnis,
                              HashSperre sperre, BenutzerVerzeichnisPflege benutzerVerzeichnis,
                              SchluesselEreignisProtokoll ereignisse, ApiTokenAlarm alarm) {
        this(register, hasher, verzeichnis, sperre, benutzerVerzeichnis, Clock.systemUTC(), ereignisse, alarm);
    }

    ApiTokenVerwaltung(ApiClientRegister register, GeheimnisHasher hasher, MandantVerzeichnis verzeichnis,
                       HashSperre sperre, BenutzerVerzeichnisPflege benutzerVerzeichnis, Clock uhr,
                       SchluesselEreignisProtokoll ereignisse, ApiTokenAlarm alarm) {
        this.register = register;
        this.hasher = hasher;
        this.verzeichnis = verzeichnis;
        this.sperre = sperre;
        this.benutzerVerzeichnis = benutzerVerzeichnis;
        this.uhr = uhr;
        this.ereignisse = ereignisse;
        this.alarm = alarm;
    }

    /** Das neue Token mit seinem Eintrag; {@code token} ist die einzige Stelle, an der das Geheimnis vorkommt. */
    public record Erstellt(ApiClient client, ApiToken token) {
    }

    /**
     * Legt ein Token im Mandanten an. Fehler: Mandant ungültig oder inaktiv → {@code MANDANT_FEHLT}; Name oder Scope
     * fehlt → {@code PFLICHTFELD_FEHLT}; Name zu lang oder mit Steuerzeichen, Scope unbekannt → {@code ANFRAGE_UNGUELTIG};
     * kein Platz für den Hash innerhalb der Wartezeit → {@code UEBERLASTET}.
     */
    @Transactional
    public Erstellt erstellen(String mandant, String name, String scope) {
        return erstellen(mandant, name, scope, Optional.empty());
    }

    /** Das Ablaufdatum ist einschliesslich des gewählten Tages in Europe/Zurich gültig. */
    @Transactional
    public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis) {
        return erstellen(mandant, name, scope, gueltigBis, Optional.empty());
    }

    @Transactional
    public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                              Optional<String> erfasstVon) {
        return erstellen(mandant, name, scope, gueltigBis, erfasstVon, Optional.empty());
    }

    @Transactional
    public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                              Optional<String> erfasstVon, Optional<String> halter) {
        MandantCode code = aktiverMandant(mandant);
        String bereinigt = name == null ? "" : name.strip();
        if (bereinigt.isEmpty() || scope == null || scope.isBlank()) {
            throw new FachFehler(Fehlercode.PFLICHTFELD_FEHLT);
        }
        if (bereinigt.length() > NAME_MAX || bereinigt.chars().anyMatch(Character::isISOControl)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        ApiTokenScope gueltig = ApiTokenScope.ausCode(scope).orElseThrow(
                () -> new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG));
        if (gueltig.webseitenSchluessel()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if ((gueltig == ApiTokenScope.LESEN || gueltig == ApiTokenScope.KLASSIFIZIEREN)
                && gueltigBis.isEmpty()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (gueltig == ApiTokenScope.LESEN && (halter.isEmpty() || halter.orElseThrow().isBlank()
                || halter.orElseThrow().length() > 200
                || halter.orElseThrow().chars().anyMatch(Character::isISOControl))) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        if (gueltig != ApiTokenScope.LESEN && halter.isPresent()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Optional<Instant> ablauf = ablauf(gueltigBis,
                gueltig == ApiTokenScope.LESEN || gueltig == ApiTokenScope.KLASSIFIZIEREN
                        ? KLASSIFIZIEREN_GUELTIGKEIT_MAX_JAHRE : GUELTIGKEIT_MAX_JAHRE);
        ApiToken token = ApiToken.neu(zufall);
        ApiClient client = new ApiClient(token.id(), code.wert(), bereinigt, gueltig, true, uhr.instant(),
                Optional.empty(), Optional.empty(), Optional.empty(), ablauf, false, halter.map(String::strip));
        String hash = sperre.ausfuehren(() -> hasher.hashen(token.geheimnis()));
        register.anlegen(client, hash);
        client.halter().ifPresent(h -> benutzerVerzeichnis.tokenAnlegen(code, ApiToken.principal(client.id()), h,
                client.erstellt(), erfasstVon));
        ereignisse.erfassen(client, ProtokollAktion.SCHLUESSEL_ANLEGEN, erfasstVon);
        alarm.vormerken(client, erfasstVon, client.erstellt());
        LOG.infof("API-Token angelegt: id=%s mandant=%s scope=%s gueltigBis=%s", client.id(), client.mandant(),
                gueltig.code(), ablauf.map(Instant::toString).orElse("ohne"));
        return new Erstellt(client, token);
    }

    public List<ApiClient> liste(MandantCode mandant) {
        return register.liste(mandant.wert());
    }

    /**
     * Widerruf im eigenen Mandanten; eine fremde oder unbekannte ID ergibt {@code NICHT_GEFUNDEN}. In derselben
     * Transaktion beendet eine neue Zeile im Benutzerverzeichnis die Kennung {@code token:<id>} (Req 10.10); die Zeile
     * in {@code public.api_client} bleibt.
     */
    @Transactional
    public void widerrufen(MandantCode mandant, String id, Optional<String> erfasstVon) {
        if (!ApiToken.gueltigeId(id) || !register.widerrufen(mandant.wert(), id)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        ApiClient client = register.finden(id).map(ApiClientRegister.Zugang::client)
                .orElseThrow(() -> new IllegalStateException("API-Token nach dem Widerruf nicht lesbar"));
        String name = client.halter().flatMap(halter -> benutzerVerzeichnis.anzeigename(mandant, halter))
                .orElse(client.name());
        benutzerVerzeichnis.tokenWiderrufen(mandant, ApiToken.principal(id), name, client.erstellt(), erfasstVon);
        ereignisse.erfassen(client, ProtokollAktion.SCHLUESSEL_WIDERRUF, erfasstVon);
        LOG.infof("API-Token widerrufen: id=%s mandant=%s", id, mandant.wert());
    }

    @Transactional
    public void gueltigBisSetzen(MandantCode mandant, String id, LocalDate datum) {
        gueltigBisSetzen(mandant, id, datum, Optional.empty());
    }

    @Transactional
    public void gueltigBisSetzen(MandantCode mandant, String id, LocalDate datum, Optional<String> erfasstVon) {
        Optional<ApiClient> client = clientImMandanten(mandant, id);
        Instant ablauf = ablauf(Optional.ofNullable(datum),
                client.filter(c -> c.scope() == ApiTokenScope.LESEN
                        || c.scope() == ApiTokenScope.KLASSIFIZIEREN).isPresent()
                        ? KLASSIFIZIEREN_GUELTIGKEIT_MAX_JAHRE : GUELTIGKEIT_MAX_JAHRE)
                .orElseThrow(() -> new FachFehler(Fehlercode.PFLICHTFELD_FEHLT));
        gueltigkeitAendern(mandant, id, Optional.of(ablauf));
        Optional<ApiClient> aktualisiert = clientImMandanten(mandant, id);
        if (aktualisiert.filter(c -> c.scope() == ApiTokenScope.LESEN
                || c.scope() == ApiTokenScope.KLASSIFIZIEREN).isPresent()) {
            ereignisse.erfassen(aktualisiert.orElseThrow(), ProtokollAktion.SCHLUESSEL_AENDERN, erfasstVon);
        } else {
            ereignisse.erfassen(mandant, id, ProtokollAktion.SCHLUESSEL_AENDERN, erfasstVon);
        }
        ApiClient neu = aktualisiert.orElseThrow(() -> new IllegalStateException("API-Token nach Änderung nicht lesbar"));
        if (client.filter(c -> c.gueltigBis().equals(neu.gueltigBis())).isEmpty()) {
            alarm.vormerken(neu, erfasstVon, uhr.instant());
        }
        LOG.infof("Ablauf des API-Tokens geändert: id=%s mandant=%s gueltigBis=%s", id, mandant.wert(),
                ablauf.toString());
    }

    @Transactional
    public void gueltigBisEntfernen(MandantCode mandant, String id) {
        gueltigBisEntfernen(mandant, id, Optional.empty());
    }

    @Transactional
    public void gueltigBisEntfernen(MandantCode mandant, String id, Optional<String> erfasstVon) {
        Optional<ApiClient> client = clientImMandanten(mandant, id);
        if (client.filter(c -> c.scope() == ApiTokenScope.LESEN
                || c.scope() == ApiTokenScope.KLASSIFIZIEREN).isPresent()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        gueltigkeitAendern(mandant, id, Optional.empty());
        ereignisse.erfassen(mandant, id, ProtokollAktion.SCHLUESSEL_AENDERN, erfasstVon);
        ApiClient neu = clientImMandanten(mandant, id)
                .orElseThrow(() -> new IllegalStateException("API-Token nach Änderung nicht lesbar"));
        if (client.filter(c -> c.gueltigBis().equals(neu.gueltigBis())).isEmpty()) {
            alarm.vormerken(neu, erfasstVon, uhr.instant());
        }
        LOG.infof("Ablauf des API-Tokens entfernt: id=%s mandant=%s", id, mandant.wert());
    }

    private void gueltigkeitAendern(MandantCode mandant, String id, Optional<Instant> zeit) {
        Instant jetzt = uhr.instant();
        if (!ApiToken.gueltigeId(id)
                || !register.apiTokenGueltigkeitSetzen(mandant.wert(), id, zeit, jetzt)) {
            if (ApiToken.gueltigeId(id) && register.apiTokenAbgelaufen(mandant.wert(), id, jetzt)) {
                throw new FachFehler(Fehlercode.API_TOKEN_ABGELAUFEN);
            }
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    private Optional<ApiClient> clientImMandanten(MandantCode mandant, String id) {
        return ApiToken.gueltigeId(id) ? register.fuerAenderung(id).map(ApiClientRegister.Zugang::client)
                .filter(c -> c.mandant().equals(mandant.wert())) : Optional.empty();
    }

    private Optional<Instant> ablauf(Optional<LocalDate> datum, int jahre) {
        if (datum == null) {
            throw new IllegalArgumentException("gueltigBis darf nicht null sein");
        }
        LocalDate heute = LocalDate.now(uhr.withZone(ZEITZONE));
        return datum.map(tag -> {
            if (tag.isBefore(heute) || tag.isAfter(heute.plusYears(jahre))) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            return tag.plusDays(1).atStartOfDay(ZEITZONE).toInstant();
        });
    }

    private MandantCode aktiverMandant(String mandant) {
        if (mandant == null) {
            throw new FachFehler(Fehlercode.MANDANT_FEHLT);
        }
        MandantCode code;
        try {
            code = new MandantCode(mandant);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.MANDANT_FEHLT);
        }
        if (verzeichnis.aktivesSchema(code).isEmpty()) {
            throw new FachFehler(Fehlercode.MANDANT_FEHLT);
        }
        return code;
    }
}
