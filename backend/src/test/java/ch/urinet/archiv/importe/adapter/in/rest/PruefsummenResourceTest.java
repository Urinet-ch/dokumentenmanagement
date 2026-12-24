package ch.urinet.archiv.importe.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.importe.application.quelle.QuellenRegister;
import ch.urinet.archiv.importe.application.quelle.QuellenVerwaltung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.PruefsummenProtokoll;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.TokenIdentitaet;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PruefsummenResourceTest {

    private static final String VORHANDEN = "a".repeat(64);
    private static final String FEHLT = "b".repeat(64);
    private static final String TEST_IP = "198.51.100.27";
    private final List<ZugriffEintrag> eintraege = new ArrayList<>();
    private boolean fehler;

    private final ZugriffProtokoll protokoll = new ZugriffProtokoll() {
        @Override
        public void schreiben(ZugriffEintrag eintrag) {
            if (fehler) {
                throw new IllegalStateException("Protokoll nicht verfügbar");
            }
            eintraege.add(eintrag);
        }

        @Override
        public void schreiben(MandantCode mandant, ZugriffEintrag eintrag) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void nichtProtokolliert(UUID id, Optional<String> benutzer, Optional<UUID> dokument,
                                       Optional<String> aktion, RuntimeException ursache) {
            throw new UnsupportedOperationException();
        }
    };

    private PruefsummenResource resource(boolean token) {
        var identitaet = QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(token ? "token:abcdefghijkl" : "benutzer"))
                .addRole(token ? ApiTokenScope.ROLLE_IMPORT : "inhaber");
        if (token) {
            identitaet.addAttribute(TokenIdentitaet.SCOPE, ApiTokenScope.IMPORT);
        }
        QuellenRegister register = (QuellenRegister) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{QuellenRegister.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("vorhandenePruefsummen")) {
                        return Set.of(VORHANDEN);
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        return new PruefsummenResource(new QuellenVerwaltung(register, null, null, null, null, null), identitaet.build(),
                new PruefsummenProtokoll(protokoll));
    }

    @Test
    void tokenAbfrageProtokolliertEingabenUndEindeutigeTreffer() {
        var antwort = resource(true).abfragen(
                new PruefsummenResource.AnfrageDto(List.of(VORHANDEN, FEHLT, VORHANDEN)), TEST_IP);
        assertThat(antwort.vorhanden()).containsExactly(VORHANDEN);
        assertThat(eintraege).hasSize(1);
        var eintrag = eintraege.getFirst();
        assertThat(eintrag.benutzer()).contains("token:abcdefghijkl");
        assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.PRUEFSUMMEN_ABFRAGEN);
        assertThat(eintrag.dokumentId()).isEmpty();
        assertThat(eintrag.ip()).contains(IpAdresse.aus(TEST_IP).orElseThrow());
        assertThat(eintrag.details().pruefsummenAbfrage().angefragt()).isEqualTo(3);
        assertThat(eintrag.details().pruefsummenAbfrage().treffer()).isEqualTo(1);
    }

    @Test
    void leerUndUngueltig() {
        var resource = resource(true);
        assertThat(resource.abfragen(new PruefsummenResource.AnfrageDto(List.of()), TEST_IP).vorhanden()).isEmpty();
        assertThat(eintraege.getFirst().details().pruefsummenAbfrage().angefragt()).isZero();
        assertThat(eintraege.getFirst().details().pruefsummenAbfrage().treffer()).isZero();
        assertThatThrownBy(() -> resource.abfragen(new PruefsummenResource.AnfrageDto(List.of("ungültig")), TEST_IP))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> resource.abfragen(null, TEST_IP)).isInstanceOf(FachFehler.class);
        assertThat(eintraege).hasSize(1);
    }

    @Test
    void benutzerAbfrageBleibtOhneEintrag() {
        assertThat(resource(false).abfragen(new PruefsummenResource.AnfrageDto(List.of(VORHANDEN)), TEST_IP)
                .vorhanden())
                .containsExactly(VORHANDEN);
        assertThat(eintraege).isEmpty();
    }

    @Test
    void protokollfehlerVerhindertAntwort() {
        fehler = true;
        assertThatThrownBy(() -> resource(true).abfragen(
                new PruefsummenResource.AnfrageDto(List.of(VORHANDEN)), TEST_IP))
                .isInstanceOf(IllegalStateException.class);
    }
}
