package ch.urinet.archiv.konfiguration.adapter.in.rest;

import ch.urinet.archiv.konfiguration.application.EinstellungsAenderungsPruefung;
import ch.urinet.archiv.konfiguration.application.KonfigurationsdateiVerwaltung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.application.ErfordertAktion;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.wissen.application.Wissensfreischaltung;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.identity.SecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KonfigurationsdateiBerechtigungTest {
    @Test
    void einspielenMitA36ErlaubtDenImport() throws Exception {
        AtomicReference<Aktion> gepruefteAktion = new AtomicReference<>();
        AtomicReference<String> eingespielteDatei = new AtomicReference<>();
        var methode = KonfigurationsdateiResource.class.getMethod(
                "einspielen", String.class, String.class, String.class);
        MandantAufloesung mandant = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                return new MandantCode("urinet");
            }
        };
        Berechtigung rechte = new Berechtigung(null, null) {
            @Override
            public void aktion(Benutzer benutzer, Aktion aktion) {
                gepruefteAktion.set(aktion);
                super.aktion(benutzer, aktion);
            }
        };
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, aufruf, argumente) -> switch (aufruf.getName()) {
                    case "getPrincipal" -> (Principal) () -> "test";
                    case "getRoles" -> Set.of("inhaber");
                    default -> throw new UnsupportedOperationException(aufruf.getName());
                });
        KonfigurationsdateiVerwaltung verwaltung = new KonfigurationsdateiVerwaltung(
                null, null, null, null, null, null, null, null, null, null, null, null, null) {
            @Override
            public Ergebnis einspielen(String datei, String wer, String grund, String bestaetigt,
                                       EinstellungsAenderungsPruefung.Ursprung ursprung) {
                eingespielteDatei.set(datei);
                return new Ergebnis(2, List.of());
            }
        };
        Wissensfreischaltung wissen = new Wissensfreischaltung(null, null, null, Duration.ZERO) {
            @Override
            public boolean aktuell() {
                return true;
            }
        };
        var resource = new KonfigurationsdateiResource(verwaltung, mandant, rechte, identitaet, wissen,
                new ObjectMapper());

        var antwort = resource.einspielen(null, null, "{}");

        assertThat(methode.getAnnotation(ErfordertAktion.class).value()).isEqualTo(Aktion.A11);
        assertThat(gepruefteAktion).hasValue(Aktion.A36);
        assertThat(eingespielteDatei).hasValue("{}");
        assertThat(antwort.getStatus()).isEqualTo(200);
    }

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
