package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerSichtImChatAdapterTest {
    @Inject SteuerSichtImChatAdapter adapter;
    @Inject CurrentIdentityAssociation identitaeten;

    @Test
    @ActivateRequestContext
    void stelltBisherigeIdentitaetAuchNachVerweigerungWiederHer() {
        SecurityIdentity vorher = QuarkusSecurityIdentity.builder()
                .setPrincipal(() -> "anderer-benutzer")
                .addRole("mitarbeiter")
                .build();
        identitaeten.setIdentity(vorher);

        adapter.pruefen(2026, new Benutzer("inhaber", Rolle.INHABER));
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);

        assertThatThrownBy(() -> adapter.pruefen(2026, new Benutzer("treuhand", Rolle.TREUHAENDER)))
                .isInstanceOf(FachFehler.class);
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);
    }
}
