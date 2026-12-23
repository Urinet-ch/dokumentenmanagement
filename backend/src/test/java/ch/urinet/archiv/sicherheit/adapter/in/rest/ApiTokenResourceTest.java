package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.SchluesselEreignisProtokollTesthelfer;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.security.identity.SecurityIdentity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiTokenResourceTest {

    @Test
    void leseTokenBrauchtBestaetigungUndAblaufVorDerAusstellung() {
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, null,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null));
        for (var daten : new ApiTokenResource.ApiTokenNeuDto[] {
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", LocalDate.of(2027, 1, 1), null),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", LocalDate.of(2027, 1, 1), false),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", null, true) }) {
            assertThatThrownBy(() -> resource.erstellen(daten))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    @Test
    void generatorTokenBrauchtBestaetigungVorDerAusstellung() {
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, null,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null));
        for (var daten : new ApiTokenResource.ApiTokenNeuDto[] {
                new ApiTokenResource.ApiTokenNeuDto("Probe", "generator", null, null),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "generator", LocalDate.of(2027, 1, 1), false) }) {
            assertThatThrownBy(() -> resource.erstellen(daten))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    @Test
    void bestaetigtesGeneratorTokenOhneAblaufUndOhneHalter() {
        AtomicReference<String> gespeicherterScope = new AtomicReference<>();
        AtomicReference<Optional<LocalDate>> gespeicherterAblauf = new AtomicReference<>();
        AtomicReference<Optional<String>> gespeicherterHalter = new AtomicReference<>();
        AtomicReference<Optional<String>> gespeicherterErfasser = new AtomicReference<>();
        ApiToken token = ApiToken.neu(new SecureRandom());
        ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.GENERATOR, true,
                Instant.parse("2026-12-22T12:00:00Z"), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), false, Optional.empty());
        ApiTokenVerwaltung verwaltung = new ApiTokenVerwaltung(null, null, null, null, null,
                SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { }))) {
            @Override
            public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                                      Optional<String> erfasstVon, Optional<String> halter) {
                gespeicherterScope.set(scope);
                gespeicherterAblauf.set(gueltigBis);
                gespeicherterErfasser.set(erfasstVon);
                gespeicherterHalter.set(halter);
                return new Erstellt(client, token);
            }
        };
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, methode, args) -> methode.getName().equals("getPrincipal")
                        ? (Principal) () -> "inhaber-probe" : null);
        ApiTokenResource resource = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null));

        var antwort = resource.erstellen(new ApiTokenResource.ApiTokenNeuDto("Probe", "generator", null, true));

        assertThat(antwort.getStatus()).isEqualTo(201);
        assertThat(antwort.getHeaderString("Cache-Control")).isEqualTo("no-store");
        assertThat(gespeicherterScope.get()).isEqualTo("generator");
        assertThat(gespeicherterAblauf.get()).isEmpty();
        assertThat(gespeicherterErfasser.get()).contains("inhaber-probe");
        assertThat(gespeicherterHalter.get()).isEmpty();
    }

    @Test
    void halterUuidBleibtGespeichertUndVerwaltungZeigtVerzeichnisnamen() {
        String halterId = "123e4567-e89b-12d3-a456-426614174000";
        String anzeigename = "Inhaber Beispiel";
        AtomicReference<Optional<String>> gespeicherterHalter = new AtomicReference<>();
        ApiToken token = ApiToken.neu(new SecureRandom());
        Instant jetzt = Instant.parse("2026-12-22T12:00:00Z");
        ApiClient client = new ApiClient(token.id(), "urinet", "Probe", ApiTokenScope.LESEN, true, jetzt,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(Instant.parse("2026-12-24T23:00:00Z")),
                false, Optional.of(halterId));
        ApiTokenVerwaltung verwaltung = new ApiTokenVerwaltung(null, null, null, null, null,
                SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { }))) {
            @Override
            public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                                      Optional<String> erfasstVon, Optional<String> halter) {
                gespeicherterHalter.set(halter);
                return new Erstellt(client, token);
            }

            @Override
            public List<ApiClient> liste(MandantCode mandant) {
                return List.of(client);
            }
        };
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, methode, args) -> methode.getName().equals("getPrincipal")
                        ? (Principal) () -> halterId : null);
        BenutzerVerzeichnisPflege verzeichnis = SchluesselEreignisProtokollTesthelfer
                .benutzerVerzeichnis(halterId, anzeigename);
        ApiTokenResource resource = new ApiTokenResource(verwaltung, mandant, identitaet, verzeichnis);

        resource.erstellen(new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen",
                LocalDate.of(2026, 12, 24), true));

        assertThat(gespeicherterHalter.get()).contains(halterId);
        assertThat(resource.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(anzeigename);
        ApiTokenResource ohneVerzeichnisname = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null));
        assertThat(ohneVerzeichnisname.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(halterId);
        ApiTokenResource mitLeeremVerzeichnisnamen = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(halterId, " "));
        assertThat(mitLeeremVerzeichnisnamen.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(halterId);
    }
}
