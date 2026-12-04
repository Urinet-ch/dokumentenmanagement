package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.ki.application.chat.SteuerSichtImChat;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;

@ApplicationScoped
public class SteuerSichtImChatAdapter implements SteuerSichtImChat {
    private final SteuerSichtfilter sichtfilter;
    private final CurrentIdentityAssociation identitaeten;

    public SteuerSichtImChatAdapter(SteuerSichtfilter sichtfilter, CurrentIdentityAssociation identitaeten) {
        this.sichtfilter = sichtfilter;
        this.identitaeten = identitaeten;
    }

    @Override
    @ActivateRequestContext
    public void pruefen(int steuerjahr, Benutzer benutzer) {
        SecurityIdentity vorher = identitaeten.getIdentity();
        SecurityIdentity identitaet = QuarkusSecurityIdentity.builder()
                .setPrincipal(benutzer::id)
                .addRole(benutzer.rolle().code())
                .build();
        identitaeten.setIdentity(identitaet);
        try {
            sichtfilter.pruefen(steuerjahr);
        } finally {
            identitaeten.setIdentity(vorher);
        }
    }
}
