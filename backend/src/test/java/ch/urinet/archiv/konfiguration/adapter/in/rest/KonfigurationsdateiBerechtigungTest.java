package ch.urinet.archiv.konfiguration.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.security.identity.SecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KonfigurationsdateiBerechtigungTest {
    @Test
    void einspielenVerlangtNebenA11AuchA36() throws Exception {
        var methode = KonfigurationsdateiResource.class.getMethod(
                "einspielen", String.class, String.class, String.class);
        assertThat(methode.getAnnotation(ErfordertAktion.class).value()).isEqualTo(Aktion.A11);

        MandantAufloesung mandant = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                return new MandantCode("urinet");
            }
        };
        Berechtigung rechte = new Berechtigung(null, null) {
            @Override
            public void aktion(Benutzer benutzer, Aktion aktion) {
                assertThat(benutzer).isEqualTo(new Benutzer("test", Rolle.INHABER));
                assertThat(aktion).isEqualTo(Aktion.A36);
                throw new Verweigerung(Verweigerung.Grund.NICHT_ERLAUBT);
            }
        };
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, aufruf, argumente) -> switch (aufruf.getName()) {
                    case "getPrincipal" -> (Principal) () -> "test";
                    case "getRoles" -> Set.of("inhaber");
                    default -> throw new UnsupportedOperationException(aufruf.getName());
                });
        var resource = new KonfigurationsdateiResource(null, mandant, rechte, identitaet, null, null);

        assertThatThrownBy(() -> resource.einspielen(null, null, "{}"))
                .isInstanceOf(Verweigerung.class)
                .extracting(fehler -> ((Verweigerung) fehler).grund())
                .isEqualTo(Verweigerung.Grund.NICHT_ERLAUBT);
    }
}
