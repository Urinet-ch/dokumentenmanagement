package ch.urinet.archiv.ki.adapter.out.langchain4j;

import com.fasterxml.jackson.core.JsonProcessingException;
import dev.langchain4j.exception.HttpException;
import dev.langchain4j.service.output.OutputParsingException;

import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

/** Req 7.3: nur Parse- und Schemafehler lösen eine Nachfrage aus; andere Fehler (Timeout, HTTP) sind ein Ausfall. */
public final class KiFehler {

    private KiFehler() {
    }

    static boolean istSchemafehler(Throwable t) {
        for (Throwable u = t; u != null; u = u.getCause() == u ? null : u.getCause()) {
            if (u instanceof OutputParsingException || u instanceof JsonProcessingException) {
                return true;
            }
        }
        return false;
    }

    /** Sichere Fehlerkategorie ohne Fehlermeldungen, die Antwort- oder Belegtext enthalten könnten (Req 16.7). */
    public static String grund(Throwable t) {
        for (Throwable u = t; u != null; u = u.getCause() == u ? null : u.getCause()) {
            if (u instanceof HttpException http) {
                return "HTTP-Status " + http.statusCode();
            }
            if (u instanceof HttpConnectTimeoutException || u.getClass().getSimpleName().endsWith("ConnectTimeoutException")) {
                return "Zeitüberschreitung Verbindung";
            }
            if (u instanceof HttpTimeoutException || u instanceof SocketTimeoutException
                    || u instanceof TimeoutException || u.getClass().getSimpleName().endsWith("TimeoutException")) {
                return "Zeitüberschreitung Antwort";
            }
        }
        if (istSchemafehler(t)) {
            return "Parsefehler";
        }
        Throwable wurzel = t;
        while (wurzel.getCause() != null && wurzel.getCause() != wurzel) {
            wurzel = wurzel.getCause();
        }
        return wurzel == t ? t.getClass().getSimpleName()
                : t.getClass().getSimpleName() + " (" + wurzel.getClass().getSimpleName() + ")";
    }
}
