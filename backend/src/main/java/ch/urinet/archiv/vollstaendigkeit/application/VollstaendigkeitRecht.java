package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.sicherheit.domain.Rolle;

import java.util.Set;

/** Rollen, die den Vollständigkeitsbericht uneingeschränkt sehen dürfen. */
public final class VollstaendigkeitRecht {

    public static final Set<Rolle> ERLAUBT = Set.of(Rolle.INHABER, Rolle.TREUHAENDER, Rolle.GESCHAEFTSSTELLE);

    private VollstaendigkeitRecht() {
    }

    public static boolean erlaubt(Rolle rolle) {
        return ERLAUBT.contains(rolle);
    }

    public static boolean erlaubt(Sichtregel sicht) {
        return sicht.normal() && sicht.intern() && sicht.personal() == Sichtregel.Personal.ALLE;
    }
}
