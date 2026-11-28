package ch.urinet.archiv.integration.application.mail;

import java.nio.file.Path;
import java.util.List;

/** Driven Port: PDF aus Text, unter anderem für Mails ohne Anhang (Spec 02, Req 1.3). */
public interface TextPdfPort {

    /** Schreibt ein PDF nach {@code ziel}; nicht darstellbare Zeichen werden «?», langer Text wird gekürzt. */
    void erzeugen(List<String> kopf, String text, Path ziel);

    /** Wie {@link #erzeugen}, aber ohne Kürzung des Texts; nicht darstellbare Zeichen werden ebenfalls «?». */
    void erzeugenUngekuerzt(List<String> kopf, String text, Path ziel);
}
