package ch.urinet.archiv.ki.adapter.out.sicherheit;

import ch.urinet.archiv.ki.application.chat.SteuerSichtImChat;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.application.MandantKontext;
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
    private final MandantKontext mandanten;

    public SteuerSichtImChatAdapter(SteuerSichtfilter sichtfilter, CurrentIdentityAssociation identitaeten,
                                   MandantAusAnmeldung mandantAusAnmeldung, MandantKontext mandanten) {
        this.sichtfilter = sichtfilter;
        this.identitaeten = identitaeten;
        this.mandantAusAnmeldung = mandantAusAnmeldung;
        this.mandanten = mandanten;
    }

    @Override
    @ActivateRequestContext
    public void pruefen(int steuerjahr, Benutzer benutzer) {
        SecurityIdentity vorher = identitaeten.getIdentity();
        MandantAusAnmeldung.Ergebnis anmeldung = mandantAusAnmeldung.ermitteln();
        if (anmeldung instanceof MandantAusAnmeldung.Ungueltig
                || !vorher.isAnonymous() && (!vorher.getPrincipal().getName().equals(benutzer.id())
                || !vorher.hasRole(benutzer.rolle().code()))) {
            throw new IllegalStateException("Chat-Identität widerspricht der Anmeldung");
        }
        var identitaetsBuilder = QuarkusSecurityIdentity.builder()
                .setPrincipal(benutzer::id)
                .addRole(benutzer.rolle().code());
        if (anmeldung instanceof MandantAusAnmeldung.Gueltig gueltig) {
            if (mandanten.aktuell().isPresent() && !mandanten.aktuell().orElseThrow().equals(gueltig.code())) {
                throw new IllegalStateException("Chat-Mandant widerspricht der Anmeldung");
            }
            identitaetsBuilder.addAttribute("mandant", gueltig.code().wert());
        } else {
            identitaetsBuilder.addAttribute("mandant", mandanten.aktuell()
                    .orElseThrow(() -> new IllegalStateException("Chat-Mandant fehlt")).wert());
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
