package ch.urinet.archiv.integration.application.mail;

import java.nio.file.Path;
import java.util.List;

/** Driven Port: PDF aus Text, unter anderem für Mails ohne Anhang (Spec 02, Req 1.3). */
public interface TextPdfPort {

    /** Schreibt ein PDF nach {@code ziel}; nicht darstellbare Zeichen werden «?», langer Text wird gekürzt. */
    void erzeugen(List<String> kopf, String text, Path ziel);

    /** Ohne Kürzung; nicht darstellbare Zeichen werden mit Hinweis als Unicode-Codepunkte ausgegeben. */
    void erzeugenMitZeichenhinweis(List<String> kopf, String text, Path ziel);
}
