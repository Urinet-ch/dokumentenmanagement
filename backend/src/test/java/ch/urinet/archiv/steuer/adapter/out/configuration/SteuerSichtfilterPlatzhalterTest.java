package ch.urinet.archiv.steuer.adapter.out.configuration;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import io.quarkus.security.identity.SecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerSichtfilterPlatzhalterTest {
    @Test
    void erlaubtNurInhaberBisJahresfreigabeIntegriertIst() {
        assertThatCode(() -> filter("inhaber").pruefen(2026)).doesNotThrowAnyException();
        for (String rolle : new String[]{"treuhaender", "mitarbeiter", "geschaeftsstelle", ""}) {
            assertThatThrownBy(() -> filter(rolle).pruefen(2026)).isInstanceOf(FachFehler.class);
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
