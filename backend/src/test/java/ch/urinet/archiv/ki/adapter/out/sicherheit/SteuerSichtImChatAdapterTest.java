package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@QuarkusTest
class SteuerSichtImChatAdapterTest {
    @Inject SteuerSichtImChatAdapter adapter;
    @Inject CurrentIdentityAssociation identitaeten;
    @Inject MandantProvisionierung provisionierung;
    @Inject AgroalDataSource datenbank;

    @Test
    @ActivateRequestContext
    void stelltBisherigeIdentitaetAuchNachVerweigerungWiederHer() throws Exception {
        try (Connection c = datenbank.getConnection();
             PreparedStatement s = c.prepareStatement("select 1 from public.mandant where code = 'urinet'");
             var r = s.executeQuery()) {
            if (!r.next()) provisionierung.anlegen("urinet", null, null);
        }
        SecurityIdentity vorher = QuarkusSecurityIdentity.builder()
                .setPrincipal(() -> "anderer-benutzer")
                .addRole("mitarbeiter")
                .addAttribute("mandant", "urinet")
                .build();
        identitaeten.setIdentity(vorher);

        QuarkusTransaction.requiringNew().run(() -> adapter.pruefen(2026, new Benutzer("inhaber", Rolle.INHABER)));
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);

        assertThatThrownBy(() -> QuarkusTransaction.requiringNew()
                .run(() -> adapter.pruefen(2026, new Benutzer("treuhand", Rolle.TREUHAENDER))))
                .isInstanceOf(FachFehler.class);
        assertThat(identitaeten.getIdentity()).isSameAs(vorher);
    }
}
