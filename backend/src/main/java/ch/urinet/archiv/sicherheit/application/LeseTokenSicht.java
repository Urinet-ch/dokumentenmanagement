package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.Benutzer;

import java.util.UUID;

/**
 * Driven Port (Spec 15, Req 4.2–4.4): Ist das Dokument im Mandanten der Anfrage vorhanden, nach der Inhaber-Sicht
 * ({@link LeseToken#sicht}) sichtbar und nicht verworfen? Fremde, unbekannte und verworfene Dokumente sind für ein
 * Lese-Token gleich «nicht vorhanden» (404).
 */
@FunctionalInterface
public interface LeseTokenSicht {

    boolean sichtbar(Benutzer inhaberSicht, UUID dokumentId);
}
