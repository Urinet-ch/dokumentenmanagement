package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.application.SchluesselEreignisProtokollTesthelfer;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.quarkus.security.identity.SecurityIdentity;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.Duration;
import java.time.LocalDate;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiTokenResourceTest {

    private static ApiTokenPasskeyPruefung passkey() {
        return new ApiTokenPasskeyPruefung(null, null, Duration.ofMinutes(5)) {
            @Override
            public void pruefen() {
            }
        };
    }

    @Test
    void ausstellungAllerScopesVerlangtPasskeyUndProtokolliertDieVerweigerung() {
        Instant jetzt = Instant.parse("2026-12-22T12:00:00Z");
        JsonWebToken jwt = (JsonWebToken) Proxy.newProxyInstance(JsonWebToken.class.getClassLoader(),
                new Class<?>[] {JsonWebToken.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "getName" -> "inhaber-probe";
                    case "getClaim" -> "auth_time".equals(args[0]) ? jetzt.getEpochSecond() : "1";
                    default -> null;
                });
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, methode, args) -> switch (methode.getName()) {
                    case "getPrincipal" -> jwt;
                    case "getRoles" -> Set.of("inhaber");
                    default -> null;
                });
        AtomicReference<Verweigerung.Grund> gemeldet = new AtomicReference<>();
        var passkey = new ApiTokenPasskeyPruefung(identitaet,
                (benutzer, rolle, aktion, dokument, grund) -> gemeldet.set(grund),
                Duration.ofMinutes(5), Clock.fixed(jetzt, java.time.ZoneOffset.UTC));
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, identitaet, null, passkey);
        for (String scope : List.of("lesen", "generator", "import", "klassifizieren")) {
            gemeldet.set(null);
            assertThatThrownBy(() -> resource.erstellen(new ApiTokenResource.ApiTokenNeuDto(
                    "Probe", scope, LocalDate.of(2026, 12, 24), true)))
                    .isInstanceOfSatisfying(Verweigerung.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ZWEITER_FAKTOR_NOETIG));
            assertThat(gemeldet.get()).isEqualTo(Verweigerung.Grund.ZWEITER_FAKTOR_NOETIG);
        }
    }

    @Test
    void ablaufAendernVerlangtPasskeyUndAendertOhneNichts() {
        Instant jetzt = Instant.parse("2026-12-23T12:00:00Z");
        JsonWebToken jwt = (JsonWebToken) Proxy.newProxyInstance(JsonWebToken.class.getClassLoader(),
                new Class<?>[] {JsonWebToken.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "getName" -> "inhaber-probe";
                    case "getClaim" -> "auth_time".equals(args[0]) ? jetzt.getEpochSecond() : "1";
                    default -> null;
                });
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, methode, args) -> switch (methode.getName()) {
                    case "getPrincipal" -> jwt;
                    case "getRoles" -> Set.of("inhaber");
                    default -> null;
                });
        List<Verweigerung.Grund> gemeldet = new java.util.ArrayList<>();
        var passkey = new ApiTokenPasskeyPruefung(identitaet,
                (benutzer, rolle, aktion, dokument, grund) -> gemeldet.add(grund),
                Duration.ofMinutes(5), Clock.fixed(jetzt, java.time.ZoneOffset.UTC));
        List<String> geaendert = new java.util.ArrayList<>();
        ApiTokenVerwaltung verwaltung = new ApiTokenVerwaltung(null, null, null, null, null,
                SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { })),
                (alarmClient, benutzer, zeit) -> { }) {
            @Override
            public void gueltigBisSetzen(MandantCode mandant, String id, LocalDate datum, Optional<String> von) {
                geaendert.add("setzen");
            }

            @Override
            public void gueltigBisEntfernen(MandantCode mandant, String id, Optional<String> von) {
                geaendert.add("entfernen");
            }
        };
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(verwaltung, mandant, identitaet, null, passkey);
        ApiTokenResource frischerPasskey = new ApiTokenResource(verwaltung, mandant, identitaet, null, passkey());
        assertThatThrownBy(() -> frischerPasskey.gueltigBisSetzen("probe", null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
        assertThatThrownBy(() -> frischerPasskey.gueltigBisSetzen("probe",
                new ApiTokenResource.ApiTokenAblaufDto(null)))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
        assertThatThrownBy(() -> resource.gueltigBisSetzen("probe",
                new ApiTokenResource.ApiTokenAblaufDto(LocalDate.of(2027, 12, 1))))
                .isInstanceOfSatisfying(Verweigerung.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ZWEITER_FAKTOR_NOETIG));
        assertThatThrownBy(() -> resource.gueltigBisEntfernen("probe"))
                .isInstanceOfSatisfying(Verweigerung.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ZWEITER_FAKTOR_NOETIG));
        assertThat(gemeldet).containsExactly(Verweigerung.Grund.ZWEITER_FAKTOR_NOETIG,
                Verweigerung.Grund.ZWEITER_FAKTOR_NOETIG);
        assertThat(geaendert).isEmpty();
    }

    @Test
    void gueltigerPasskeyErlaubtDieAusstellungAllerScopes() {
        Instant jetzt = Instant.parse("2026-12-22T12:00:00Z");
        JsonWebToken jwt = (JsonWebToken) Proxy.newProxyInstance(JsonWebToken.class.getClassLoader(),
                new Class<?>[] {JsonWebToken.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "getName" -> "inhaber-probe";
                    case "getClaim" -> "auth_time".equals(args[0]) ? jetzt.getEpochSecond() : "2";
                    default -> null;
                });
        SecurityIdentity identitaet = (SecurityIdentity) Proxy.newProxyInstance(
                SecurityIdentity.class.getClassLoader(), new Class<?>[] {SecurityIdentity.class},
                (proxy, methode, args) -> methode.getName().equals("getPrincipal") ? jwt : null);
        var passkey = new ApiTokenPasskeyPruefung(identitaet, null, Duration.ofMinutes(5),
                Clock.fixed(jetzt, java.time.ZoneOffset.UTC));
        ApiToken token = ApiToken.neu(new SecureRandom());
        List<String> ausgestellt = new java.util.ArrayList<>();
        ApiTokenVerwaltung verwaltung = new ApiTokenVerwaltung(null, null, null, null, null,
                SchluesselEreignisProtokollTesthelfer.mitProtokoll(
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { })),
                (alarmClient, benutzer, zeit) -> { }) {
            @Override
            public Erstellt erstellen(String mandant, String name, String scope, Optional<LocalDate> gueltigBis,
                                      Optional<String> erfasstVon, Optional<String> halter) {
                ausgestellt.add(scope);
                ApiClient client = new ApiClient(token.id(), mandant, name, ApiTokenScope.ausCode(scope).orElseThrow(),
                        true, jetzt, Optional.empty(), Optional.empty(), Optional.empty(),
                        gueltigBis.map(datum -> datum.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()),
                        false, halter);
                return new Erstellt(client, token);
            }
        };
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey);
        for (String scope : List.of("lesen", "generator", "import", "klassifizieren")) {
            assertThat(resource.erstellen(new ApiTokenResource.ApiTokenNeuDto(
                    "Probe", scope, LocalDate.of(2026, 12, 24), true)).getStatus()).isEqualTo(201);
        }
        assertThat(ausgestellt).containsExactly("lesen", "generator", "import", "klassifizieren");
    }

    @Test
    void leseTokenBrauchtBestaetigungUndAblaufVorDerAusstellung() {
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, null,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey());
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
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey());
        for (var daten : new ApiTokenResource.ApiTokenNeuDto[] {
                new ApiTokenResource.ApiTokenNeuDto("Probe", "generator", null, null),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "generator", LocalDate.of(2027, 1, 1), false) }) {
            assertThatThrownBy(() -> resource.erstellen(daten))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }

    @Test
    void klassifizierungsTokenBrauchtBestaetigungUndAblaufVorDerAusstellung() {
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, null,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey());
        for (var daten : new ApiTokenResource.ApiTokenNeuDto[] {
                new ApiTokenResource.ApiTokenNeuDto("Probe", "klassifizieren", LocalDate.of(2027, 1, 1), null),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "klassifizieren", LocalDate.of(2027, 1, 1), false),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "klassifizieren", null, true) }) {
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
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { })),
                (alarmClient, benutzer, zeit) -> { }) {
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
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey());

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
                        new ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll(eintrag -> { })),
                (alarmClient, benutzer, zeit) -> { }) {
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
        ApiTokenResource resource = new ApiTokenResource(verwaltung, mandant, identitaet, verzeichnis, passkey());

        resource.erstellen(new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen",
                LocalDate.of(2026, 12, 24), true));

        assertThat(gespeicherterHalter.get()).contains(halterId);
        assertThat(resource.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(anzeigename);
        ApiTokenResource ohneVerzeichnisname = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(null, null), passkey());
        assertThat(ohneVerzeichnisname.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(halterId);
        ApiTokenResource mitLeeremVerzeichnisnamen = new ApiTokenResource(verwaltung, mandant, identitaet,
                SchluesselEreignisProtokollTesthelfer.benutzerVerzeichnis(halterId, " "), passkey());
        assertThat(mitLeeremVerzeichnisnamen.liste()).singleElement().extracting(ApiTokenResource.ApiTokenDto::halter)
                .isEqualTo(halterId);
    }
}
