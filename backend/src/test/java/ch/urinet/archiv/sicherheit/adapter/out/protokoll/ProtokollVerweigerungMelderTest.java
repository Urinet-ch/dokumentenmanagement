package ch.urinet.archiv.sicherheit.adapter.out.protokoll;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.adapter.out.kennzahlen.MicrometerProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.application.LeseTokenVerweigerungsgrenze;
import ch.urinet.archiv.sicherheit.adapter.out.kennzahlen.MicrometerLeseTokenGrenzen;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.security.identity.SecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Tag("spec-01")
@Tag("req-10.7")
class ProtokollVerweigerungMelderTest {

    @Test
    void anfrageWirdOhneAktivenKontextNichtAufgeloest() {
        AtomicBoolean abgerufen = new AtomicBoolean();
        @SuppressWarnings("unchecked")
        Instance<HttpServerRequest> anfrage = (Instance<HttpServerRequest>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("isResolvable")) {
                        return true;
                    }
                    if (methode.getName().equals("get")) {
                        abgerufen.set(true);
                        throw new ContextNotActiveException();
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });

        assertThat(ProtokollVerweigerungMelder.anfrage(false, anfrage)).isEmpty();
        assertThat(abgerufen).isFalse();
        assertThat(ProtokollVerweigerungMelder.anfrage(true, anfrage)).isEmpty();
        assertThat(abgerufen).isTrue();
    }

    @Test
    void transaktionsfehlerErzeugtDiagnoseUndZaehlerOhneAntwortaenderung() {
        var registry = new SimpleMeterRegistry();
        var fehlerMelder = new MicrometerProtokollFehlerMelder(registry);
        var protokoll = new InMemoryZugriffProtokoll(eintrag -> {
            throw new IllegalStateException("synthetic failure");
        });
        @SuppressWarnings("unchecked")
        Instance<HttpServerRequest> anfrage = (Instance<HttpServerRequest>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("isResolvable")) {
                        return false;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> null);
        var grenze = new LeseTokenVerweigerungsgrenze(1, 1, 1, Clock.systemUTC(),
                new MicrometerLeseTokenGrenzen(registry));
        var melder = new ProtokollVerweigerungMelder(protokoll, anfrage, fehlerMelder, identitaet, grenze);
        UUID dokumentId = UUID.randomUUID();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            assertThatCode(() -> melder.verweigert(Optional.of("synthetic-sub"), Optional.of(Rolle.INHABER),
                    Optional.of(Aktion.A2), Optional.of(dokumentId), Verweigerung.Grund.NICHT_ERLAUBT))
                    .doesNotThrowAnyException();
            String meldungen = log.eintraege().stream()
                    .filter(eintrag -> eintrag.getLoggerName().equals(MicrometerProtokollFehlerMelder.class.getName()))
                    .map(log::nachricht).reduce("", (links, rechts) -> links + rechts);
            assertThat(meldungen).contains("benutzer=synthetic-sub", "dokument=" + dokumentId, "aktion=A2")
                    .doesNotContain("synthetic failure");
        }

        assertThat(registry.get("archiv.verweigerung.nicht.protokolliert").counter().count()).isEqualTo(1);
    }

    @Test
    void inhaberSitzungWirdVonDerLeseTokenVerweigerungsgrenzeNichtBetroffen() {
        var registry = new SimpleMeterRegistry();
        ProtokollFehlerMelder fehlerMelder = (fehlerId, benutzerId, dokumentId, aktion, ursache) -> { };
        var protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        @SuppressWarnings("unchecked")
        Instance<HttpServerRequest> anfrage = (Instance<HttpServerRequest>) Proxy.newProxyInstance(
                Instance.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("isResolvable")) {
                        return false;
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
        SecurityIdentity inhaberIdentitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[]{SecurityIdentity.class},
                (proxy, methode, args) -> null);
        var grenze = new LeseTokenVerweigerungsgrenze(0.1, 1, 1, Clock.systemUTC(),
                new MicrometerLeseTokenGrenzen(registry));
        var melder = new ProtokollVerweigerungMelder(protokoll, anfrage, fehlerMelder, inhaberIdentitaet, grenze);

        assertThatCode(() -> {
            for (int i = 0; i < 3; i++) {
                melder.verweigert(Optional.of("inhaber-sub"), Optional.of(Rolle.INHABER), Optional.empty(),
                        Optional.empty(), Verweigerung.Grund.NICHT_ERLAUBT);
            }
        }).doesNotThrowAnyException();

        assertThat(registry.get("archiv.lese.token.verweigerungsgrenze.abgelehnt").counter().count()).isZero();
    }
}
