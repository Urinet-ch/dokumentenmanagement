package ch.urinet.archiv.steuer.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.quarkus.security.identity.SecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerSichtfilterPlatzhalterTest {
    @Test
    void basisfilterErlaubtNurInhaber() {
        assertThatCode(() -> filter("inhaber").pruefen(SteuerAktion.A32, 2026)).doesNotThrowAnyException();
        for (String rolle : new String[]{"treuhaender", "mitarbeiter", "geschaeftsstelle", ""}) {
            assertThatThrownBy(() -> filter(rolle).pruefen(SteuerAktion.A32, 2026)).isInstanceOf(FachFehler.class);
        }
    }

    private static SteuerSichtfilterPlatzhalter filter(String rolle) {
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> {
                    if ("hasRole".equals(methode.getName())) return rolle.equals(args[0]);
                    throw new UnsupportedOperationException(methode.getName());
                });
        return new SteuerSichtfilterPlatzhalter(identitaet);
    }
}
