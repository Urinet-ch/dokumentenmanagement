package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Zusatz zu {@link ErfordertAktion} bzw. {@link AlleArchivRollen}: Die Methode nimmt auch ein Lese-Token (Scope
 * {@code lesen}, Spec 15, Req 1.2, 3.1–3.4) an, nur mit {@code GET}. Der {@code ZugangFilter} gibt dem Token dort die
 * Sicht der Rolle {@code inhaber} im Mandanten des Tokens (A2–A4, OD-2) und behandelt verworfene Dokumente als nicht
 * vorhanden (404 vor 403). {@code @RolesAllowed} nennt zusätzlich {@link ApiTokenScope#ROLLE_LESEN}.
 * <p>
 * Eigene Erklärung statt {@link ErlaubtScope}: Die Lese-Freischaltung hat andere Regeln als die schreibenden Scopes
 * ({@code GET} statt {@code POST}, A2 statt A1, Inhaber-Sicht und Prüfung der Dokument-ID). {@code EndpunktWaechterTest}
 * erlaubt sie nur an der festen Liste aus Spec 15, Requirement 3, und nie zusammen mit {@link ErlaubtScope}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface ErlaubtLesen {

    /**
     * Zählt für ein Lese-Token zusätzlich in der strengeren Grenze der Suche (Spec 15, Req 7.1; wie die Suche der
     * Webseiten-Schnittstelle), in beiden Modi; sonst nur in der Grenze der Anfragen ({@link LeseTokenGrenzen}).
     */
    boolean suche() default false;
}
