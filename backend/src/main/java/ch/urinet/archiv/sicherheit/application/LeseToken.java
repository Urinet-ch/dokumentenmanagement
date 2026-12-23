package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;

import java.util.Set;

/**
 * Sicht eines Lese-Tokens (Spec 15, OD-2, Req 4.2): Es liest wie ein Benutzer mit Rolle {@code inhaber} im Mandanten
 * des Tokens, einschliesslich {@code PERSONAL} und Eingangskorb. Die Rolle steht nur in dieser Sicht; weitere Rechte der
 * Rolle verhindert der {@code ZugangFilter}, der ein Lese-Token nur an {@link ErlaubtLesen}-Methoden mit {@code GET}
 * durchlässt. Verworfene Dokumente gelten für ein Lese-Token als nicht vorhanden (Req 4.3).
 */
public final class LeseToken {

    private LeseToken() {
    }

    /** Ist die Identität ein Lese-Token? {@code scope} ist das Attribut {@link TokenIdentitaet#SCOPE}. */
    public static boolean ist(Object scope) {
        return scope == ApiTokenScope.LESEN;
    }

    /** Benutzer für die Sichtregel eines Lese-Tokens mit Principal {@code token:<id>}. */
    public static Benutzer sicht(String principal) {
        return new Benutzer(principal, Rolle.INHABER);
    }

    /**
     * Benutzer der Sichtprüfung an einem {@link ErlaubtLesen}-Endpunkt: für ein Lese-Token die Inhaber-Sicht, sonst die
     * stärkste Archiv-Rolle. Ein anderes Token erreicht diese Stelle nicht (403 im {@code ZugangFilter}).
     */
    public static Benutzer benutzer(String principal, Object scope, Set<String> rollen) {
        if (ist(scope)) {
            return sicht(principal);
        }
        if (scope != null) {
            throw new IllegalStateException("Token ohne Lese-Scope an einem Lese-Endpunkt");
        }
        return new Benutzer(principal, Rolle.ausRealmRollen(rollen).orElseThrow());
    }
}
