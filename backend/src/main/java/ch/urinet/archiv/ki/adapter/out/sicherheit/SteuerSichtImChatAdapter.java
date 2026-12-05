package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.ki.application.chat.SteuerSichtImChat;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.steuer.application.SteuerSichtfilter;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;

@ApplicationScoped
public class SteuerSichtImChatAdapter implements SteuerSichtImChat {
    private final SteuerSichtfilter sichtfilter;
    private final CurrentIdentityAssociation identitaeten;
    private final MandantAusAnmeldung mandantAusAnmeldung;

    public SteuerSichtImChatAdapter(SteuerSichtfilter sichtfilter, CurrentIdentityAssociation identitaeten,
                                   MandantAusAnmeldung mandantAusAnmeldung) {
        this.sichtfilter = sichtfilter;
        this.identitaeten = identitaeten;
        this.mandantAusAnmeldung = mandantAusAnmeldung;
    }

    @Override
    @ActivateRequestContext
    public void pruefen(int steuerjahr, Benutzer benutzer) {
        SecurityIdentity vorher = identitaeten.getIdentity();
        var identitaetsBuilder = QuarkusSecurityIdentity.builder()
                .setPrincipal(benutzer::id)
                .addRole(benutzer.rolle().code());
        if (mandantAusAnmeldung.ermitteln() instanceof MandantAusAnmeldung.Gueltig gueltig) {
            identitaetsBuilder.addAttribute("mandant", gueltig.code().wert());
        }
        SecurityIdentity identitaet = identitaetsBuilder.build();
        identitaeten.setIdentity(identitaet);
        try {
            sichtfilter.pruefen(SteuerAktion.A35, steuerjahr);
        } finally {
            identitaeten.setIdentity(vorher);
        }
    }
}
