package ch.urinet.archiv.integration.adapter.in.rest;

import ch.urinet.archiv.integration.application.mail.MailAbsenderRegister;
import ch.urinet.archiv.integration.application.mail.MailAbsenderVerwaltung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailAbsenderProtokollTest {
    private final Register register = new Register();
    private final List<ZugriffEintrag> eintraege = new ArrayList<>();
    private final MandantCode mandant = new MandantCode("probe");

    @Test
    void aenderungenUndNichtWiederholungenWerdenOhneAdressenProtokolliert() {
        MailAbsenderResource resource = resource(new InMemoryZugriffProtokoll(eintraege::add));
        var adresse = new MailAbsenderResource.Adresse("probe@example.invalid");

        resource.hinzufuegen(adresse);
        resource.hinzufuegen(adresse);
        resource.entfernen(adresse);
        resource.entfernen(adresse);

        assertThat(eintraege).hasSize(2).allSatisfy(e -> {
            assertThat(e.benutzer()).contains("test-akteur");
            assertThat(e.aktion()).isEqualTo(ProtokollAktion.KONFIGURATION_AENDERN);
            assertThat(e.details().toString()).doesNotContain(adresse.adresse());
        });
        assertThat(eintraege).extracting(e -> e.details().grund())
                .containsExactly("mail.absender.anzahl: 0 -> 1", "mail.absender.anzahl: 1 -> 0");
    }

    @Test
    void protokollfehlerWirdWeitergegeben() {
        MailAbsenderResource resource = resource(new InMemoryZugriffProtokoll(e -> {
            throw new IllegalStateException("Protokoll nicht verfügbar");
        }));
        assertThatThrownBy(() -> resource.hinzufuegen(new MailAbsenderResource.Adresse("probe@example.invalid")))
                .isInstanceOf(IllegalStateException.class);
    }

    private MailAbsenderResource resource(InMemoryZugriffProtokoll protokoll) {
        var aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() { return mandant; }
        };
        var identitaet = QuarkusSecurityIdentity.builder().setPrincipal(() -> "test-akteur")
                .addRole("inhaber").build();
        return new MailAbsenderResource(new MailAbsenderVerwaltung(register, null), aufloesung,
                protokoll, identitaet);
    }

    private static class Register implements MailAbsenderRegister {
        private final List<String> adressen = new ArrayList<>();

        public List<String> lesen(MandantCode mandant) { return List.copyOf(adressen); }
        public void sperren(MandantCode mandant) { }
        public boolean hinzufuegen(MandantCode mandant, String adresse) { return adressen.add(adresse); }
        public void entfernen(MandantCode mandant, String adresse) { adressen.remove(adresse); }
    }
}
