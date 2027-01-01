package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Problem Details nach RFC 9457 (design.md «Error Handling»): {@code type}, {@code title}, {@code status},
 * {@code detail}, {@code instance} und {@code fehlercode}. Titel und Standarddetail sind die festen Texte des
 * {@link Fehlercode}s; ein ausdrücklich bereitgestelltes, bereinigtes Detail darf sie ergänzen. Eingabewerte, Inhalte
 * und Stacktraces gelangen weder in die Antwort noch ins Log, Klassennamen nicht in die Antwort (Req 16.7).
 * {@code instance} trägt eine Kennung, die auch im Log steht; Anmeldefehler haben
 * zusätzlich eine eigene Ereignis-ID. Mit einer Ursache
 * dazu nur die Klassennamen der Ursachen-Kette und bei einer {@link SQLException} der SQLState, nie Meldungen (die
 * Werte wie «Key (code)=(…)» oder Token enthalten). Log-Stufe: 5xx {@code ERROR}, abgelehnte Anmeldung mit Ursache {@code INFO} (z. B. Keycloak
 * nicht erreichbar), Statuskonflikt mit Ursache {@code INFO} (Verklemmung oder abgelaufene Sperrzeit, damit Häufungen
 * im Betrieb auffallen), sonst {@code DEBUG}.
 */
public record ProblemAntwort(String fehlerId, int status, Fehlercode code, String json) {

    public static final String MEDIENTYP = "application/problem+json";
    public static final String TYP_PRAEFIX = "urn:urinet:archiv:fehler:";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = Logger.getLogger(ProblemAntwort.class);
    private static final String ANMELDUNG_INSTANZ = "00000000-0000-0000-0000-000000000000";

    public static ProblemAntwort fuer(Fehlercode code) {
        return fuer(code, code.status(), null);
    }

    public static ProblemAntwort fuer(Fehlercode code, Throwable ursache) {
        return fuer(code, code.status(), ursache);
    }

    /** {@code status} weicht nur bei {@code ANFRAGE_UNGUELTIG} für andere 4xx des Frameworks (z. B. 405) ab. */
    public static ProblemAntwort fuer(Fehlercode code, int status) {
        return fuer(code, status, null);
    }

    /** Mit einer Erweiterung nach RFC 9457, Abschnitt 3.2 (z. B. {@code ergebnisse} des Uploads). */
    public static ProblemAntwort mitErweiterung(Fehlercode code, String name, Object wert) {
        return fuer(code, code.status(), null, Map.of(name, wert));
    }

    /** Mit einem bereinigten, dynamischen Detailtext; Status und Fehlercode bleiben die des Fehlercodes. */
    public static ProblemAntwort mitDetail(Fehlercode code, String detail) {
        return fuer(code, code.status(), null, Map.of("detail", detail));
    }

    private static ProblemAntwort fuer(Fehlercode code, int status, Throwable ursache) {
        return fuer(code, status, ursache, Map.of());
    }

    private static ProblemAntwort fuer(Fehlercode code, int status, Throwable ursache,
                                       Map<String, Object> erweiterungen) {
        String fehlerId = UUID.randomUUID().toString();
        String antwortId = code == Fehlercode.NICHT_ANGEMELDET ? ANMELDUNG_INSTANZ : fehlerId;
        Map<String, Object> inhalt = new LinkedHashMap<>();
        inhalt.put("type", TYP_PRAEFIX + code.name());
        inhalt.put("title", code.titel());
        inhalt.put("status", status);
        inhalt.put("detail", code.detail());
        inhalt.put("instance", "urn:uuid:" + antwortId);
        inhalt.put("fehlercode", code.name());
        inhalt.putAll(erweiterungen);
        String zusatz = (code == Fehlercode.NICHT_ANGEMELDET ? " ereignis=" + fehlerId : "")
                + (ursache == null ? "" : " ursache=" + ursachen(ursache));
        if (status >= 500) {
            LOG.errorf("Fehler %s: status=%d fehlercode=%s%s", antwortId, status, code.name(), zusatz);
        } else if (ursache != null
                && (code == Fehlercode.NICHT_ANGEMELDET || code == Fehlercode.STATUS_KONFLIKT)) {
            LOG.infof("Fehler %s: status=%d fehlercode=%s%s", antwortId, status, code.name(), zusatz);
        } else {
            LOG.debugf("Fehler %s: status=%d fehlercode=%s%s", antwortId, status, code.name(), zusatz);
        }
        try {
            return new ProblemAntwort(fehlerId, status, code, JSON.writeValueAsString(inhalt));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Problem Details nicht serialisierbar", e);
        }
    }

    /** Klassennamen der Ursachen-Kette, äusserste zuerst, mit SQLState; ohne Meldungen. */
    static String ursachen(Throwable fehler) {
        return Ursachen.kette(fehler);
    }
}
