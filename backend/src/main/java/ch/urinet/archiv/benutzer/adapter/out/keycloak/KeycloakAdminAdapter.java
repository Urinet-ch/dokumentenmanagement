package ch.urinet.archiv.benutzer.adapter.out.keycloak;

import ch.urinet.archiv.benutzer.application.AbgleichIdentitaet;
import ch.urinet.archiv.benutzer.application.DienstkontoAlarm;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst.KonfliktException;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

/**
 * Beschränkt den Zugriff des Dienstkontos auf die ausdrücklich freigegebene Keycloak-Admin-API (Spec 06, Req 5).
 */
@IfBuildProfile("prod")
@ApplicationScoped
@Typed({IdentitaetsDienst.class, AbgleichIdentitaet.class})
public class KeycloakAdminAdapter implements IdentitaetsDienst, AbgleichIdentitaet {
    /** Credential-Typ der Passkeys (WebAuthn passwordless); nur dieser Typ wird je gelöscht. */
    static final String PASSKEY_TYP = "webauthn-passwordless";
    private static final String PWA_CLIENT_ID = "archiv-pwa";
    static final int MAX_ANTWORT = 1024 * 1024;
    static final Duration WARTEZEIT_PARALLEL = Duration.ofMillis(200);
    static final Duration WIEDERHOLUNGSABSTAND = Duration.ofMillis(200);
    static final Duration FEHLERFENSTER = Duration.ofSeconds(30);
    static final Duration SCHUTZSCHALTER_DAUER = Duration.ofSeconds(30);
    static final Duration TOKEN_PUFFER = Duration.ofSeconds(30);
    static final Duration KOMPENSATION_WARTEZEIT = Duration.ofSeconds(2);
    static final int MAX_PARALLEL = 2;
    static final int MAX_FEHLER = 3;

    private static final Logger LOG = Logger.getLogger(KeycloakAdminAdapter.class);
    private static final Set<String> ARCHIV_ROLLEN = Set.of(
            "inhaber", "mitarbeiter", "treuhaender", "geschaeftsstelle");
    private static final Pattern ID = Pattern.compile("(?!\\.+$)[A-Za-z0-9._~-]+");

    private enum Fehlerkategorie {
        REDIRECT_URI_UNGUELTIG, CLIENT_UNBEKANNT, EMAIL_FEHLT, MAILVERSAND_FEHLGESCHLAGEN, SONSTIGE
    }

    private final ObjectMapper json;
    private final Optional<URI> basis;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private final String einladungsClientId;
    private final String einladungsRedirectUri;
    private final Duration anfrageZeitgrenze;
    private final HttpClient http;
    private final Semaphore plaetze = new Semaphore(MAX_PARALLEL);
    private final Clock clock;
    private final DienstkontoAlarm dienstkontoAlarm;
    private final Object tokenSperre = new Object();
    /** Ein Dienstkonto-Alarm könnte offen sein (auch nach einem Neustart); die nächste erfolgreiche Anfrage erledigt ihn. */
    private final java.util.concurrent.atomic.AtomicBoolean dienstkontoAlarmOffen =
            new java.util.concurrent.atomic.AtomicBoolean(true);
    private final Object schutzschalterSperre = new Object();
    private volatile Token token;
    private Instant fehlerfensterBeginn;
    private Instant schutzschalterOffenBis;
    private int fehlerInFolge;

    @Inject
    public KeycloakAdminAdapter(
            ObjectMapper json,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.basis-url") Optional<String> basisUrl,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.realm", defaultValue = "urinet-archiv") String realm,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.client-id",
                    defaultValue = "archiv-verwaltung") String clientId,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.client-secret") Optional<String> clientSecret,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.einladungs-client-id",
                    defaultValue = "archiv-pwa") String einladungsClientId,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.einladungs-redirect-uri")
                    Optional<String> einladungsRedirectUri,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.verbindungs-zeitgrenze",
                    defaultValue = "PT2S") Duration verbindungsZeitgrenze,
            @ConfigProperty(name = "archiv.verwaltung.keycloak.zeitgrenze",
                    defaultValue = "PT5S") Duration anfrageZeitgrenze,
            DienstkontoAlarm dienstkontoAlarm) {
        this(json, basisUrl, realm, clientId, clientSecret, einladungsClientId, einladungsRedirectUri.orElse(""),
                verbindungsZeitgrenze, anfrageZeitgrenze, Clock.systemUTC(), dienstkontoAlarm);
    }

    private void dienstkontoAlarmVormerken(int status) {
        dienstkontoAlarmOffen.set(true);
        try {
            dienstkontoAlarm.vormerken(status);
        } catch (RuntimeException e) {
            LOG.errorf("Dienstkonto-Alarm nicht vorgemerkt: Fehler-ID %s, Ursache %s.",
                    UUID.randomUUID(), Ursachen.kette(e));
        }
    }

    private void dienstkontoAlarmErledigen() {
        if (!dienstkontoAlarmOffen.compareAndSet(true, false)) {
            return;
        }
        try {
            if (dienstkontoAlarm.erledigen()) {
                dienstkontoAlarmOffen.set(true); // ein Alarm wartet noch auf den Versand
            }
        } catch (RuntimeException e) {
            dienstkontoAlarmOffen.set(true);
            LOG.errorf("Dienstkonto-Alarm nicht erledigt: Fehler-ID %s, Ursache %s.",
                    UUID.randomUUID(), Ursachen.kette(e));
        }
    }

    KeycloakAdminAdapter(ObjectMapper json, String basisUrl, String realm, String clientId, String clientSecret,
                         String einladungsClientId, String einladungsRedirectUri, Duration verbindungsZeitgrenze,
                         Duration anfrageZeitgrenze, Clock clock, DienstkontoAlarm dienstkontoAlarm) {
        this(json, Optional.ofNullable(basisUrl), realm, clientId, Optional.ofNullable(clientSecret),
                einladungsClientId, einladungsRedirectUri, verbindungsZeitgrenze, anfrageZeitgrenze, clock,
                dienstkontoAlarm);
    }

    private KeycloakAdminAdapter(ObjectMapper json, Optional<String> basisUrl, String realm, String clientId,
                                 Optional<String> clientSecret, String einladungsClientId,
                                 String einladungsRedirectUri, Duration verbindungsZeitgrenze,
                                 Duration anfrageZeitgrenze, Clock clock, DienstkontoAlarm dienstkontoAlarm) {
        this.json = json;
        this.basis = basisUrl.filter(url -> !url.isBlank()).map(KeycloakAdminAdapter::basisAdresse);
        this.realm = segment(realm);
        this.clientId = clientId;
        this.clientSecret = clientSecret.filter(secret -> !secret.isBlank()).orElse("");
        this.einladungsClientId = einladungsClientId;
        this.einladungsRedirectUri = einladungsRedirectUri;
        this.anfrageZeitgrenze = anfrageZeitgrenze;
        this.clock = clock;
        this.dienstkontoAlarm = Objects.requireNonNull(dienstkontoAlarm);
        this.http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(verbindungsZeitgrenze).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override
    public List<Benutzer> benutzerSuchen(String mandant, String suche, int seite, int groesse) {
        Objects.requireNonNull(mandant);
        int start = IdentitaetsDienst.seitenanfang(suche, seite, groesse);
        List<Benutzer> ergebnis = new ArrayList<>();
        long offset = 0;
        long passende = 0;
        while (true) {
            // Keycloak ignoriert «q», wenn zugleich «search» gesetzt ist; erst Mandant, dann Suche und Paginierung.
            String query = "q=" + query("mandant:" + mandant) + "&max=" + MAX_SEITENGROESSE + "&first=" + offset;
            JsonNode treffer = json(request("GET", admin("/users"), query, null, true, Set.of()));
            if (!treffer.isArray() || treffer.size() > MAX_SEITENGROESSE) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            for (JsonNode eintrag : treffer) {
                if (mandantPasst(eintrag, mandant) && IdentitaetsDienst.passtSuche(suche,
                        text(eintrag, "username"), text(eintrag, "email"),
                        text(eintrag, "firstName"), text(eintrag, "lastName"))) {
                    if (passende++ >= start) {
                        ergebnis.add(benutzer(eintrag, mandant));
                        if (ergebnis.size() == groesse) {
                            return List.copyOf(ergebnis);
                        }
                    }
                }
            }
            if (treffer.size() < MAX_SEITENGROESSE) {
                return List.copyOf(ergebnis);
            }
            offset += treffer.size();
            if (offset > Integer.MAX_VALUE) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        }
    }

    @Override
    public Optional<List<PasskeyKennung>> passkeyKennungen(String mandant) {
        Objects.requireNonNull(mandant);
        List<PasskeyKennung> ergebnis = new ArrayList<>();
        long benutzeranzahl = passkeyBenutzerAnzahl(mandant);
        long offset = 0;
        while (offset < benutzeranzahl) {
            String query = "q=" + query("mandant:" + mandant) + "&max=" + MAX_SEITENGROESSE + "&first=" + offset;
            JsonNode treffer = json(request("GET", admin("/users"), query, null, true, Set.of()));
            int erwarteteSeitengroesse = (int) Math.min(MAX_SEITENGROESSE, benutzeranzahl - offset);
            if (!treffer.isArray() || treffer.size() != erwarteteSeitengroesse) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            for (JsonNode eintrag : treffer) {
                if (!mandantPasst(eintrag, mandant)) {
                    continue;
                }
                String id = eintrag.path("id").asText();
                if (!id.matches("[A-Za-z0-9-]{1,40}")) {
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                JsonNode credentials = json(request("GET", user(id) + "/credentials", null, null, true, Set.of()));
                if (!credentials.isArray()) {
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                for (JsonNode credential : credentials) {
                    String credentialId = credential.path("id").asText();
                    if (!PASSKEY_TYP.equals(credential.path("type").asText()) || credentialId.isEmpty()) {
                        continue;
                    }
                    Instant eingerichtet = credential.path("createdDate").canConvertToLong()
                            ? Instant.ofEpochMilli(credential.path("createdDate").asLong()) : null;
                    ergebnis.add(new PasskeyKennung(id, passkeyKennung(credentialId), eingerichtet));
                }
            }
            if (passkeyBenutzerAnzahl(mandant) != benutzeranzahl) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            offset += treffer.size();
            if (offset > Integer.MAX_VALUE) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        }
        if (benutzeranzahl == 0 && passkeyBenutzerAnzahl(mandant) != 0) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        return Optional.of(List.copyOf(ergebnis));
    }

    private long passkeyBenutzerAnzahl(String mandant) {
        JsonNode anzahl = json(request("GET", admin("/users/count"), "q=" + query("mandant:" + mandant),
                null, true, Set.of()));
        if (anzahl == null || !anzahl.isIntegralNumber() || !anzahl.canConvertToLong() || anzahl.longValue() < 0) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        return anzahl.longValue();
    }

    /** Nicht umkehrbare, stabile Kennung eines Credentials: die ersten 12 Hex-Zeichen von SHA-256 der ID. */
    static String passkeyKennung(String credentialId) {
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(credentialId.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash, 0, 6);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Benutzer benutzerLesen(String mandant, String id) {
        return benutzer(benutzerAbrufen(mandant, id), mandant);
    }

    @Override
    public Zielzustand zielzustandLesen(String mandant, String id) {
        realmPruefen();
        JsonNode benutzer = json(request("GET", user(id), null, null, true, Set.of(404)));
        if (benutzer == null) {
            return Zielzustand.NICHT_VORHANDEN;
        }
        JsonNode werte = benutzer.path("attributes").path("mandant");
        if (!werte.isArray() || werte.size() != 1 || !werte.get(0).isTextual()) {
            return Zielzustand.NICHT_EINDEUTIG;
        }
        return mandant.equals(werte.get(0).textValue()) ? Zielzustand.VORHANDEN : Zielzustand.ANDERER_MANDANT;
    }

    @Override
    public Set<Rolle> rollenLesen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        return rollen(id);
    }

    @Override
    public List<RealmBenutzer> seite(int seite) {
        int start = IdentitaetsDienst.seitenanfang(null, seite, MAX_SEITENGROESSE);
        String query = "max=" + MAX_SEITENGROESSE + "&first=" + start;
        JsonNode treffer = json(request("GET", admin("/users"), query, null, true, Set.of()));
        if (treffer == null || !treffer.isArray() || treffer.size() > MAX_SEITENGROESSE) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        List<RealmBenutzer> ergebnis = new ArrayList<>();
        for (JsonNode eintrag : treffer) {
            UUID id;
            try {
                String text = eintrag.path("id").asText();
                id = UUID.fromString(text);
                if (!id.toString().equalsIgnoreCase(text)) {
                    throw new IllegalArgumentException("Ungültige Kennung");
                }
            } catch (IllegalArgumentException e) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            JsonNode attribut = eintrag.path("attributes").path("mandant");
            List<String> mandanten = new ArrayList<>();
            if (!attribut.isMissingNode() && !attribut.isNull()) {
                if (!attribut.isArray()) {
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                for (JsonNode wert : attribut) {
                    if (!wert.isTextual()) {
                        throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                    }
                    mandanten.add(wert.textValue());
                }
            }
            Rollen rollen = rollenMitFremden(id.toString());
            ergebnis.add(new RealmBenutzer(id, mandanten, rollen.archiv(), rollen.fremde()));
        }
        return List.copyOf(ergebnis);
    }

    @Override
    public String anlegen(String mandant, Neuanlage neu, Rolle rolle) {
        pruefeRolle(rolle);
        return anlegenIntern(mandant, neu, rolle);
    }

    @Override
    public String anlegenOhneRolle(String mandant, Neuanlage neu) {
        return anlegenIntern(mandant, neu, null);
    }

    private String anlegenIntern(String mandant, Neuanlage neu, Rolle rolle) {
        ObjectNode neuJson = json.createObjectNode()
                .put("username", neu.benutzername())
                .put("email", neu.email().strip())
                .put("firstName", neu.vorname())
                .put("lastName", neu.nachname())
                .put("enabled", true);
        neuJson.set("attributes", json.valueToTree(Map.of("mandant", List.of(mandant))));
        neuJson.set("requiredActions", json.valueToTree(List.of(
                ErforderlicheAktion.VERIFY_EMAIL.name(),
                ErforderlicheAktion.UPDATE_PASSWORD.name(),
                ErforderlicheAktion.CONFIGURE_TOTP.name())));
        Antwort angelegt = request("POST", admin("/users"), null, neuJson, false, Set.of());
        if (angelegt.status() != 201) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        String id;
        try {
            id = letztePfadkomponente(angelegt.header("Location"));
        } catch (IllegalArgumentException e) {
            LOG.errorf("Keycloak-Benutzeranlage unklar: Fehler-ID %s, Ursache %s, HTTP-Status %d.",
                    java.util.UUID.randomUUID(), e.getClass().getSimpleName(), angelegt.status());
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        try {
            if (rolle != null) {
                rolleSetzen(mandant, id, rolle);
            }
            return id;
        } catch (RuntimeException fehler) {
            boolean entfernt = false;
            RuntimeException kompensationsFehler = null;
            try {
                // Kompensation umgeht den Schutzschalter: Sie ist gerade dann nötig, wenn der Dienst ausfällt.
                Antwort loeschung = request("DELETE", user(id), null, null, false, Set.of(204, 404), true);
                if (loeschung.status() != 204 && loeschung.status() != 404) {
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                entfernt = true;
            } catch (RuntimeException kompensation) {
                LOG.error("Kompensation nach Benutzeranlage fehlgeschlagen; Benutzerzustand ist unklar.");
                kompensationsFehler = kompensation;
            }
            AnlageException anlageFehler = new AnlageException(id, entfernt, fehler);
            if (kompensationsFehler != null) {
                anlageFehler.addSuppressed(kompensationsFehler);
            }
            throw anlageFehler;
        }
    }

    @Override
    public void aktualisieren(String mandant, String id, Aenderung aenderung) {
        ObjectNode benutzer = (ObjectNode) benutzerAbrufen(mandant, id);
        if (aenderung.email() != null) {
            String email = aenderung.email().strip();
            if (!email.equals(benutzer.path("email").asText(null))) {
                benutzer.put("emailVerified", false);
            }
            benutzer.put("email", email);
        }
        if (aenderung.vorname() != null) {
            benutzer.put("firstName", aenderung.vorname());
        }
        if (aenderung.nachname() != null) {
            benutzer.put("lastName", aenderung.nachname());
        }
        nur204(request("PUT", user(id), null, benutzer, false, Set.of(204)));
    }

    @Override
    public void rolleSetzen(String mandant, String id, Rolle rolle) {
        pruefeRolle(rolle);
        benutzerAbrufen(mandant, id);
        JsonNode vorher = json(request("GET", user(id) + "/role-mappings/realm", null, null, true, Set.of()));
        if (vorher == null || !vorher.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        List<JsonNode> uebrige = new ArrayList<>();
        JsonNode ziel = null;
        boolean zielVorhanden = false;
        for (JsonNode role : vorher) {
            String name = role.path("name").asText();
            if (rolle.code().equals(name)) {
                ziel = role;
                zielVorhanden = true;
            } else if (ARCHIV_ROLLEN.contains(name)) {
                uebrige.add(role);
            }
        }
        if (!zielVorhanden) {
            JsonNode verfuegbare = json(request("GET", user(id) + "/role-mappings/realm/available",
                    null, null, true, Set.of()));
            if (verfuegbare == null || !verfuegbare.isArray()) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            for (JsonNode role : verfuegbare) {
                if (rolle.code().equals(role.path("name").asText())) {
                    ziel = role;
                    break;
                }
            }
        }
        if (ziel == null) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        // Zielrolle zuerst hinzufügen, erst danach die übrigen Archiv-Rollen entfernen.
        if (!zielVorhanden) {
            nur204(request("POST", user(id) + "/role-mappings/realm", null, json.createArrayNode().add(ziel),
                    false, Set.of(204)));
        }
        if (!uebrige.isEmpty()) {
            nur204(request("DELETE", user(id) + "/role-mappings/realm", null, json.valueToTree(uebrige),
                    false, Set.of(204)));
        }
    }

    @Override
    public void aktivieren(String mandant, String id, boolean aktiv) {
        ObjectNode benutzer = (ObjectNode) benutzerAbrufen(mandant, id);
        benutzer.put("enabled", aktiv);
        nur204(request("PUT", user(id), null, benutzer, false, Set.of(204)));
    }

    @Override
    public void aktionenHinzufuegen(String mandant, String id, Set<ErforderlicheAktion> aktionen) {
        Objects.requireNonNull(aktionen);
        ObjectNode benutzer = (ObjectNode) benutzerAbrufen(mandant, id);
        JsonNode bisher = benutzer.get("requiredActions");
        if (bisher != null && !bisher.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        ArrayNode alle = bisher == null ? json.createArrayNode() : (ArrayNode) bisher;
        for (ErforderlicheAktion aktion : aktionen) {
            if (StreamSupport.stream(alle.spliterator(), false)
                    .noneMatch(wert -> wert.isTextual() && aktion.name().equals(wert.textValue()))) {
                alle.add(aktion.name());
            }
        }
        benutzer.set("requiredActions", alle);
        nur204(request("PUT", user(id), null, benutzer, false, Set.of(204)));
    }

    @Override
    public void einladen(String mandant, String id, Set<ErforderlicheAktion> aktionen, Duration gueltigkeit) {
        benutzerAbrufen(mandant, id);
        String query = "lifespan=" + gueltigkeit.toSeconds()
                + "&client_id=" + query(einladungsClientId);
        if (!einladungsRedirectUri.isBlank()) {
            query += "&redirect_uri=" + query(einladungsRedirectUri);
        }
        nur204(request("PUT", user(id) + "/execute-actions-email", query,
                json.valueToTree(aktionen.stream().map(Enum::name).toList()), false, Set.of(204)));
    }

    @Override
    public Zugangserneuerung zugangErneuern(String mandant, String id, Set<ErforderlicheAktion> aktionen,
                                             Duration gueltigkeit) {
        try {
            aktivieren(mandant, id, false);
            sitzungenBeenden(mandant, id);
            googleLoesen(mandant, id);
            int entferntePasskeys = zugangsdatenEntfernen(mandant, id);
            aktionenHinzufuegen(mandant, id, aktionen);
            aktivieren(mandant, id, true);
            Instant einladungSeit = clock.instant();
            einladen(mandant, id, aktionen, gueltigkeit);
            return new Zugangserneuerung(entferntePasskeys, einladungSeit);
        } catch (RuntimeException fehler) {
            try {
                aktivieren(mandant, id, false);
            } catch (RuntimeException sperrfehler) {
                fehler.addSuppressed(sperrfehler);
            }
            throw fehler;
        }
    }

    @Override
    public void sitzungenBeenden(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        nur204(request("POST", user(id) + "/logout", null, null, false, Set.of(204)));
        JsonNode consents = json(request("GET", user(id) + "/consents", null, null, true, Set.of()));
        if (!consents.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        boolean pwaConsent = StreamSupport.stream(consents.spliterator(), false)
                .anyMatch(consent -> PWA_CLIENT_ID.equals(consent.path("clientId").asText()));
        if (pwaConsent) {
            nur204(request("DELETE", user(id) + "/consents/" + PWA_CLIENT_ID, null, null, false, Set.of(204)));
        }
    }

    @Override
    public void otpEntfernen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        JsonNode credentials = json(request("GET", user(id) + "/credentials", null, null, true, Set.of()));
        if (!credentials.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        for (JsonNode credential : credentials) {
            if ("otp".equals(credential.path("type").asText())) {
                nur204(request("DELETE", user(id) + "/credentials/" + segment(credential.path("id").asText()),
                        null, null, false, Set.of(204)));
            }
        }
    }

    private int zugangsdatenEntfernen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        JsonNode credentials = json(request("GET", user(id) + "/credentials", null, null, true, Set.of()));
        if (!credentials.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        int entferntePasskeys = 0;
        for (JsonNode credential : credentials) {
            if (!credential.isObject() || !credential.path("id").isTextual()
                    || !credential.path("type").isTextual()) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            String typ = credential.path("type").textValue();
            String credentialId;
            try {
                credentialId = segment(credential.path("id").textValue());
            } catch (IllegalArgumentException e) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            if (PASSKEY_TYP.equals(typ)) {
                entferntePasskeys++;
            }
            nur204(request("DELETE", user(id) + "/credentials/" + credentialId, null, null, false, Set.of(204)));
        }
        return entferntePasskeys;
    }

    @Override
    public int passkeysEntfernen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        JsonNode credentials = json(request("GET", user(id) + "/credentials", null, null, true, Set.of()));
        if (!credentials.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        int entfernt = 0;
        for (JsonNode credential : credentials) {
            // nur Passkeys: Passwort und TOTP bleiben unberührt (Requirement 10.5)
            if (PASSKEY_TYP.equals(credential.path("type").asText())) {
                nur204(request("DELETE", user(id) + "/credentials/" + segment(credential.path("id").asText()),
                        null, null, false, Set.of(204)));
                entfernt++;
            }
        }
        return entfernt;
    }

    @Override
    public void sperreAufheben(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        nur204(request("DELETE", admin("/attack-detection/brute-force/users/" + segment(id)),
                null, null, false, Set.of(204)));
    }

    @Override
    public boolean anmeldungGesperrt(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        JsonNode antwort = json(request("GET", admin("/attack-detection/brute-force/users/" + segment(id)),
                null, null, true, Set.of()));
        if (antwort == null || !antwort.path("disabled").isBoolean()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        return antwort.path("disabled").booleanValue();
    }

    @Override
    public void googleLoesen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        Antwort antwort = request("DELETE", user(id) + "/federated-identity/google", null, null, false, Set.of(204, 404));
        if (antwort.status() != 404) {
            nur204(antwort);
        }
    }

    @Override
    public void loeschen(String mandant, String id) {
        benutzerAbrufen(mandant, id);
        request("DELETE", user(id), null, null, false, Set.of(204));
    }

    @Override
    public void anlageRueckgaengig(String mandant, String id) {
        JsonNode benutzer = json(request("GET", user(id), null, null, true, Set.of(404), true));
        if (benutzer == null || !mandantPasst(benutzer, mandant)) {
            throw fehler(Fehlercode.NICHT_GEFUNDEN);
        }
        nur204(request("DELETE", user(id), null, null, false, Set.of(204), true));
    }

    private static void nur204(Antwort antwort) {
        if (antwort.status() != 204) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
        }
    }

    @Override
    public long benutzerZaehlen(String mandant) {
        return zaehlen(mandant, (id, eintrag) -> {
            JsonNode user = eintrag.path("attributes").has("mandant") ? eintrag : benutzerDirekt(id);
            JsonNode werte = user.path("attributes").path("mandant");
            if (!werte.isMissingNode() && (!werte.isArray() || werte.size() != 1 || !werte.get(0).isTextual())) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            return mandantPasst(user, mandant);
        });
    }

    @Override
    public long inhaberZaehlen(String mandant) {
        return zaehlen(mandant, (id, eintrag) -> {
            JsonNode user = eintrag.has("attributes") && eintrag.has("enabled")
                    && eintrag.has("requiredActions") ? eintrag : benutzerDirekt(id);
            if (!mandantPasst(user, mandant)) {
                return false;
            }
            if (!user.path("enabled").isBoolean()) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            return user.path("enabled").asBoolean() && rollen(id).contains(Rolle.INHABER)
                    && erforderlicheAktionen(user).isEmpty();
        });
    }

    private long zaehlen(String mandant, BiPredicate<String, JsonNode> zaehlt) {
        Objects.requireNonNull(mandant);
        long anzahl = 0;
        long offset = 0;
        while (true) {
            String query = "q=" + query("mandant:" + mandant) + "&max=" + MAX_SEITENGROESSE + "&first=" + offset;
            JsonNode treffer = json(request("GET", admin("/users"), query, null, true, Set.of()));
            if (!treffer.isArray() || treffer.size() > MAX_SEITENGROESSE) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            for (JsonNode eintrag : treffer) {
                String id;
                try {
                    id = segment(eintrag.path("id").asText());
                } catch (IllegalArgumentException e) {
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                if (zaehlt.test(id, eintrag)) {
                    anzahl++;
                }
            }
            if (treffer.size() < MAX_SEITENGROESSE) {
                return anzahl;
            }
            offset += treffer.size();
            if (offset > Integer.MAX_VALUE) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        }
    }

    @Override
    public void verbindungPruefen() {
        pruefeSchutzschalter();
        boolean erlaubt = false;
        try {
            erlaubt = plaetze.tryAcquire(WARTEZEIT_PARALLEL.toMillis(), TimeUnit.MILLISECONDS);
            if (!erlaubt) {
                throw fehler(Fehlercode.UEBERLASTET);
            }
            // Echter Tokenabruf: ein gültiger Cache-Token würde einen Ausfall bis zu rund 270 s verdecken.
            synchronized (tokenSperre) {
                token = null;
            }
            token(true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw fehler(Fehlercode.UEBERLASTET);
        } finally {
            if (erlaubt) {
                plaetze.release();
            }
        }
    }

    private JsonNode benutzerDirekt(String id) {
        JsonNode benutzer = json(request("GET", user(id), null, null, true, Set.of(404)));
        if (benutzer == null) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        return benutzer;
    }

    private JsonNode benutzerAbrufen(String mandant, String id) {
        JsonNode benutzer = json(request("GET", user(id), null, null, true, Set.of(404)));
        if (benutzer == null) {
            throw fehler(Fehlercode.NICHT_GEFUNDEN);
        }
        if (!mandantPasst(benutzer, mandant)) {
            throw fehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return benutzer;
    }

    private Benutzer benutzer(JsonNode user, String mandant) {
        if (!mandantPasst(user, mandant)) {
            throw fehler(Fehlercode.NICHT_GEFUNDEN);
        }
        String id;
        try {
            id = segment(user.path("id").asText());
        } catch (IllegalArgumentException e) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        Zugangsdaten zugang = zugangsdaten(id);
        return new Benutzer(id, user.path("username").asText(), text(user, "email"),
                text(user, "firstName"), text(user, "lastName"), user.path("enabled").asBoolean(), rollen(id),
                erforderlicheAktionen(user), zugang.otp(), hatGoogle(id), zugang.passkeys());
    }

    private Set<Rolle> rollen(String id) {
        return rollenMitFremden(id).archiv();
    }

    private Rollen rollenMitFremden(String id) {
        Set<Rolle> rollen = EnumSet.noneOf(Rolle.class);
        Set<String> fremde = new java.util.HashSet<>();
        JsonNode mappings = json(request("GET", user(id) + "/role-mappings/realm", null, null, true, Set.of()));
        if (!mappings.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        for (JsonNode mapping : mappings) {
            String name = mapping.path("name").asText();
            for (Rolle rolle : Rolle.values()) {
                if (rolle.code().equals(name)) {
                    rollen.add(rolle);
                }
            }
            if (!ARCHIV_ROLLEN.contains(name) && !technischeRolle(name)) {
                fremde.add(name);
            }
        }
        return new Rollen(Set.copyOf(rollen), Set.copyOf(fremde));
    }

    private record Rollen(Set<Rolle> archiv, Set<String> fremde) {
    }

    /** Keycloak vergibt diese Rollen jedem Benutzer selbst; sie sind keine Abweichung im Abgleich (Req 9.4). */
    private static boolean technischeRolle(String name) {
        return "offline_access".equals(name) || "uma_authorization".equals(name) || name.startsWith("default-roles-");
    }

    private Set<ErforderlicheAktion> erforderlicheAktionen(JsonNode user) {
        JsonNode required = user.path("requiredActions");
        if (!required.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        Set<ErforderlicheAktion> aktionen = EnumSet.noneOf(ErforderlicheAktion.class);
        for (JsonNode action : required) {
            if (!action.isTextual()) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
            try {
                aktionen.add(ErforderlicheAktion.valueOf(action.textValue()));
            } catch (IllegalArgumentException e) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        }
        return aktionen;
    }

    /** Nur Art und Zahl; Kennungen, Bezeichnungen und Geräteangaben der Credentials verlassen diese Methode nicht. */
    private record Zugangsdaten(boolean otp, int passkeys) {
    }

    private Zugangsdaten zugangsdaten(String id) {
        JsonNode credentials = json(request("GET", user(id) + "/credentials", null, null, true, Set.of()));
        if (!credentials.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        boolean otp = false;
        int passkeys = 0;
        for (JsonNode credential : credentials) {
            String typ = credential.path("type").asText();
            if ("otp".equals(typ)) {
                otp = true;
            } else if (PASSKEY_TYP.equals(typ)) {
                passkeys++;
            }
        }
        return new Zugangsdaten(otp, passkeys);
    }

    private boolean hatGoogle(String id) {
        JsonNode identitaeten = json(request("GET", user(id) + "/federated-identity",
                null, null, true, Set.of(404)));
        if (identitaeten == null) {
            return false;
        }
        if (!identitaeten.isArray()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        for (JsonNode identitaet : identitaeten) {
            if ("google".equals(identitaet.path("identityProvider").asText())) {
                return true;
            }
        }
        return false;
    }

    private Antwort request(String method, String path, String query, JsonNode body,
                            boolean lesend, Set<Integer> weitereErfolge) {
        return request(method, path, query, body, lesend, weitereErfolge, false);
    }

    /**
     * Zählen für den Schutzschalter nur Transportfehler, Zeitüberschreitungen, 5xx sowie 401/403 des Dienstkontos.
     * Andere 4xx sind Fehler des Aufrufs; 409 wird als {@link KonfliktException} weitergereicht.
     */
    private Antwort request(String method, String path, String query, JsonNode body,
                            boolean lesend, Set<Integer> weitereErfolge, boolean kompensation) {
        String pfadSchablone = pfadSchablone(method, path);
        if (pfadSchablone == null) {
            throw new IllegalArgumentException("Nicht freigegebener Keycloak-Aufruf");
        }
        if (!kompensation) {
            pruefeSchutzschalter();
        }
        boolean erlaubt = false;
        try {
            long wartezeit = (kompensation ? KOMPENSATION_WARTEZEIT : WARTEZEIT_PARALLEL).toMillis();
            erlaubt = plaetze.tryAcquire(wartezeit, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!erlaubt) {
            throw fehler(Fehlercode.UEBERLASTET);
        }
        try {
            if (!kompensation) {
                pruefeSchutzschalter();
            }
            URI uri = basis().resolve(path + (query == null || query.isBlank() ? "" : "?" + query));
            boolean mitToken = !path.equals(tokenPath());
            boolean erneuert = false;
            while (true) {
                HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(anfrageZeitgrenze)
                        .header("Accept", "application/json");
                if (body != null) {
                    builder.header("Content-Type", "application/json")
                            .method(method, HttpRequest.BodyPublishers.ofByteArray(bytes(body)));
                } else {
                    builder.method(method, HttpRequest.BodyPublishers.noBody());
                }
                String verwendet = null;
                if (mitToken) {
                    verwendet = token(!kompensation);
                    builder.header("Authorization", "Bearer " + verwendet);
                }
                HttpResponse<byte[]> response = senden(builder.build(), lesend);
                int status = response.statusCode();
                if (status >= 200 && status < 300 || weitereErfolge.contains(status)) {
                    erfolg();
                    if (mitToken) {
                        dienstkontoAlarmErledigen();
                    }
                    return new Antwort(status, response.body(), response.headers().firstValue("Location").orElse(null));
                }
                if (status >= 500) {
                    fehlgeschlagen();
                    throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
                }
                if (status == 401 && mitToken) {
                    // Gecachter Token ungültig (Neustart, Schlüsselrotation, Widerruf): verwerfen.
                    tokenVerwerfen(verwendet);
                    if (lesend && !erneuert) {
                        erneuert = true;
                        continue;
                    }
                }
                if (status == 401 || status == 403) {
                    fehlgeschlagen();
                    dienstkontoAlarmVormerken(status);
                }
                if (status >= 400 && status < 500) {
                    LOG.errorf("Keycloak-Dienstkonto abgelehnt: Fehler-ID %s, Ursache %s, HTTP-Status %d, "
                                    + "Operation %s %s, Kategorie %s.",
                            UUID.randomUUID(), "KeycloakAntwort", status, method, pfadSchablone,
                            fehlerkategorie(response.body()));
                } else {
                    LOG.errorf("Keycloak-Dienstkonto abgelehnt: Fehler-ID %s, Ursache %s, HTTP-Status %d.",
                            UUID.randomUUID(), "KeycloakAntwort", status);
                }
                if (status == 409) {
                    throw new KonfliktException();
                }
                throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
            }
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            fehlgeschlagen();
            throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
        } finally {
            plaetze.release();
        }
    }

    private void tokenVerwerfen(String verwendet) {
        synchronized (tokenSperre) {
            Token aktuell = token;
            if (aktuell != null && aktuell.wert().equals(verwendet)) {
                token = null;
            }
        }
    }

    private HttpResponse<byte[]> senden(HttpRequest request, boolean lesend)
            throws IOException, InterruptedException {
        HttpResponse<byte[]> response;
        boolean wiederholt = false;
        try {
            response = http.send(request, info -> new BegrenzterBody());
        } catch (IOException e) {
            if (!lesend) {
                throw e;
            }
            wartenVorWiederholung();
            response = http.send(request, info -> new BegrenzterBody());
            wiederholt = true;
        }
        if (lesend && !wiederholt && response.statusCode() >= 500) {
            wartenVorWiederholung();
            response = http.send(request, info -> new BegrenzterBody());
        }
        return response;
    }

    private void wartenVorWiederholung() throws InterruptedException {
        Thread.sleep(WIEDERHOLUNGSABSTAND.toMillis());
    }

    private String token(boolean schalterPruefen) {
        URI adminBasis = basis();
        if (clientSecret.isBlank()) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
        }
        Token aktuell = token;
        if (aktuell != null && aktuell.gueltigBis().isAfter(clock.instant())) {
            return aktuell.wert();
        }
        synchronized (tokenSperre) {
            aktuell = token;
            if (aktuell != null && aktuell.gueltigBis().isAfter(clock.instant())) {
                return aktuell.wert();
            }
            String form = "grant_type=client_credentials&client_id=" + query(clientId)
                    + "&client_secret=" + query(clientSecret);
            HttpRequest request = HttpRequest.newBuilder(adminBasis.resolve(tokenPath()))
                    .timeout(anfrageZeitgrenze)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            try {
                if (schalterPruefen) {
                    pruefeSchutzschalter();
                }
                pruefePositivliste("POST", tokenPath());
                HttpResponse<byte[]> antwort = http.send(request, info -> new BegrenzterBody());
                if (antwort.statusCode() < 200 || antwort.statusCode() >= 300) {
                    fehlgeschlagen();
                    if (antwort.statusCode() >= 500) {
                        throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
                    }
                    if (antwort.statusCode() == 401 || antwort.statusCode() == 403) {
                        dienstkontoAlarmVormerken(antwort.statusCode());
                    }
                    if (antwort.statusCode() >= 400 && antwort.statusCode() < 500) {
                        LOG.errorf("Keycloak-Dienstkonto konnte kein Token beziehen: Fehler-ID %s, Ursache %s, "
                                        + "HTTP-Status %d, Operation POST %s, Kategorie %s.",
                                UUID.randomUUID(), "KeycloakAntwort", antwort.statusCode(),
                                pfadSchablone("POST", tokenPath()), fehlerkategorie(antwort.body()));
                    } else {
                        LOG.errorf("Keycloak-Dienstkonto konnte kein Token beziehen: Fehler-ID %s, Ursache %s, HTTP-Status %d.",
                                UUID.randomUUID(), "KeycloakAntwort", antwort.statusCode());
                    }
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                JsonNode inhalt = parse(antwort.body());
                if (inhalt == null) {
                    fehlgeschlagen();
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                String accessToken = inhalt.path("access_token").asText();
                long ablauf = inhalt.path("expires_in").asLong();
                if (accessToken.isBlank() || ablauf <= 0) {
                    fehlgeschlagen();
                    throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
                }
                erfolg();
                token = new Token(accessToken, clock.instant().plusSeconds(
                        Math.max(0, ablauf - TOKEN_PUFFER.toSeconds())));
                return accessToken;
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                fehlgeschlagen();
                throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
            }
        }
    }

    private JsonNode json(Antwort antwort) {
        return antwort.status() == 404 ? null : parse(antwort.inhalt());
    }

    private Fehlerkategorie fehlerkategorie(byte[] inhalt) {
        final JsonNode antwort;
        try {
            antwort = json.readTree(inhalt);
        } catch (IOException e) {
            return Fehlerkategorie.SONSTIGE;
        }
        if (antwort == null || !antwort.isObject()) {
            return Fehlerkategorie.SONSTIGE;
        }
        for (String feld : List.of("errorMessage", "error_description", "error")) {
            JsonNode wert = antwort.get(feld);
            if (wert == null || !wert.isTextual()) {
                continue;
            }
            String text = wert.textValue().toLowerCase(Locale.ROOT);
            if (text.contains("invalid redirect uri") || text.contains("invalid redirect_uri")
                    || text.contains("invalid parameter") && text.contains("redirect_uri")) {
                return Fehlerkategorie.REDIRECT_URI_UNGUELTIG;
            }
            if (text.contains("client not found")) {
                return Fehlerkategorie.CLIENT_UNBEKANNT;
            }
            if (text.contains("user email missing")) {
                return Fehlerkategorie.EMAIL_FEHLT;
            }
            if (text.contains("failed to send execute actions email")) {
                return Fehlerkategorie.MAILVERSAND_FEHLGESCHLAGEN;
            }
        }
        return Fehlerkategorie.SONSTIGE;
    }

    private JsonNode parse(byte[] inhalt) {
        try {
            return json.readTree(inhalt);
        } catch (IOException e) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
    }

    private byte[] bytes(JsonNode node) {
        try {
            return json.writeValueAsBytes(node);
        } catch (JsonProcessingException e) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
    }

    private boolean mandantPasst(JsonNode user, String mandant) {
        JsonNode werte = user.path("attributes").path("mandant");
        return werte.isArray() && werte.size() == 1 && mandant.equals(werte.get(0).asText());
    }

    private static String text(JsonNode node, String feld) {
        return node.path(feld).isNull() || node.path(feld).isMissingNode() ? null : node.path(feld).asText();
    }

    private String user(String id) {
        return admin("/users/" + segment(id));
    }

    private String admin(String pfad) {
        return "/admin/realms/" + realm + pfad;
    }

    private URI basis() {
        return basis.orElseThrow(() -> fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
    }

    private static URI basisAdresse(String basisUrl) {
        URI adresse = URI.create(basisUrl.replaceAll("/+$", ""));
        if (!Set.of("http", "https").contains(adresse.getScheme()) || adresse.getHost() == null
                || adresse.getRawQuery() != null || adresse.getRawFragment() != null
                || adresse.getRawUserInfo() != null) {
            throw new IllegalArgumentException("Ungültige Keycloak-Basisadresse");
        }
        return adresse;
    }

    private String tokenPath() {
        return "/realms/" + realm + "/protocol/openid-connect/token";
    }

    private void realmPruefen() {
        JsonNode realmAntwort = json(request("GET", admin(""), null, null, true, Set.of()));
        if (realmAntwort == null || !realmAntwort.isObject()
                || !realmAntwort.path("realm").isTextual()
                || !realm.equals(realmAntwort.path("realm").textValue())) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
    }

    void pruefePositivliste(String method, String path) {
        if (pfadSchablone(method, path) == null) {
            throw new IllegalArgumentException("Nicht freigegebener Keycloak-Aufruf");
        }
    }

    /**
     * Liefert ausschliesslich die festgelegte Schablone eines erlaubten Aufrufs. Bei einem Keycloak-Update sind diese
     * Schablonen und die Fehlermuster in fehlerkategorie gegen die aktualisierte Version zu prüfen; die Version wird
     * absichtlich nicht protokolliert.
     */
    private String pfadSchablone(String method, String path) {
        for (String teil : path.split("/", -1)) {
            String klein = teil.toLowerCase(java.util.Locale.ROOT);
            if (klein.matches("\\.+") || klein.contains("%2e") || klein.contains("%2f") || klein.contains("%5c")) {
                return null;
            }
        }
        String rootPath = "/admin/realms/" + realm;
        String rootMuster = "/admin/realms/" + Pattern.quote(realm);
        String id = "[A-Za-z0-9._~%-]+";
        String users = rootPath + "/users";
        String usersMuster = rootMuster + "/users";
        String benutzer = usersMuster + "/" + id;
        if (path.equals(tokenPath()) && method.equals("POST")) return "/protocol/openid-connect/token";
        if (path.equals(rootPath) && method.equals("GET")) return "/realm";
        if (path.equals(users + "/count") && method.equals("GET")) return "/users/count";
        if (path.equals(users) && Set.of("GET", "POST").contains(method)) return "/users";
        if (path.matches(benutzer) && Set.of("GET", "PUT", "DELETE").contains(method)) return "/users/{id}";
        if (path.matches(benutzer + "/role-mappings/realm")
                && Set.of("GET", "POST", "DELETE").contains(method)) return "/users/{id}/role-mappings/realm";
        if (path.matches(benutzer + "/role-mappings/realm/available") && method.equals("GET")) {
            return "/users/{id}/role-mappings/realm/available";
        }
        if (path.matches(rootMuster + "/roles/" + id + "/users") && method.equals("GET")) return "/roles/{id}/users";
        if (path.matches(benutzer + "/execute-actions-email") && method.equals("PUT")) {
            return "/users/{id}/execute-actions-email";
        }
        if (path.matches(benutzer + "/logout") && method.equals("POST")) return "/users/{id}/logout";
        if (path.matches(benutzer + "/consents") && method.equals("GET")) return "/users/{id}/consents";
        if (path.matches(benutzer + "/consents/" + Pattern.quote(PWA_CLIENT_ID)) && method.equals("DELETE")) {
            return "/users/{id}/consents/{clientId}";
        }
        if (path.matches(benutzer + "/credentials") && method.equals("GET")) return "/users/{id}/credentials";
        if (path.matches(benutzer + "/credentials/" + id) && method.equals("DELETE")) {
            return "/users/{id}/credentials/{credentialId}";
        }
        if (path.matches(benutzer + "/federated-identity") && method.equals("GET")) {
            return "/users/{id}/federated-identity";
        }
        if (path.matches(benutzer + "/federated-identity/google") && method.equals("DELETE")) {
            return "/users/{id}/federated-identity/google";
        }
        if (path.matches(rootMuster + "/attack-detection/brute-force/users/" + id)
                && Set.of("GET", "DELETE").contains(method)) {
            return "/attack-detection/brute-force/users/{id}";
        }
        return null;
    }

    private void pruefeSchutzschalter() {
        synchronized (schutzschalterSperre) {
            Instant jetzt = clock.instant();
            if (schutzschalterOffenBis != null && jetzt.isBefore(schutzschalterOffenBis)) {
                throw fehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR);
            }
            if (schutzschalterOffenBis != null) {
                schutzschalterOffenBis = null;
                fehlerfensterBeginn = null;
                fehlerInFolge = 0;
            }
        }
    }

    private void fehlgeschlagen() {
        synchronized (schutzschalterSperre) {
            Instant jetzt = clock.instant();
            if (fehlerfensterBeginn == null || jetzt.isAfter(fehlerfensterBeginn.plus(FEHLERFENSTER))) {
                fehlerfensterBeginn = jetzt;
                fehlerInFolge = 0;
            }
            if (++fehlerInFolge >= MAX_FEHLER) {
                schutzschalterOffenBis = jetzt.plus(SCHUTZSCHALTER_DAUER);
            }
        }
    }

    private void erfolg() {
        synchronized (schutzschalterSperre) {
            fehlerfensterBeginn = null;
            fehlerInFolge = 0;
            // schutzschalterOffenBis bleibt unberührt: Ein parallel gestarteter, erfolgreicher Aufruf schliesst
            // den Schalter nicht; das Schliessen übernimmt allein pruefeSchutzschalter() nach Ablauf.
        }
    }

    static String segment(String wert) {
        if (wert == null || !ID.matcher(wert).matches()) {
            throw new IllegalArgumentException("Ungültiger Keycloak-Pfadwert");
        }
        return wert;
    }

    private static String query(String wert) {
        return URLEncoder.encode(wert, StandardCharsets.UTF_8);
    }

    private static String letztePfadkomponente(String location) {
        if (location == null) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
        try {
            String path = URI.create(location).getPath();
            String id = path.substring(path.lastIndexOf('/') + 1);
            return segment(id);
        } catch (IllegalArgumentException e) {
            throw fehler(Fehlercode.IDENTITAETSDIENST_FEHLER);
        }
    }

    private static void pruefeRolle(Rolle rolle) {
        if (rolle == null || !ARCHIV_ROLLEN.contains(rolle.code())) {
            throw new IllegalArgumentException("Ungültige Archiv-Rolle");
        }
    }

    private static FachFehler fehler(Fehlercode code) {
        return new FachFehler(code);
    }

    private record Token(String wert, Instant gueltigBis) {
    }

    private record Antwort(int status, byte[] inhalt, String location) {
        String header(String name) {
            return "Location".equals(name) ? location : null;
        }
    }

    private static final class BegrenzterBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> inhalt = new CompletableFuture<>();
        private final ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        private int groesse;

        @Override
        public java.util.concurrent.CompletionStage<byte[]> getBody() {
            return inhalt;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            subscription.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> teile) {
            for (ByteBuffer teil : teile) {
                int laenge = teil.remaining();
                if (groesse + laenge > MAX_ANTWORT) {
                    subscription.cancel();
                    inhalt.completeExceptionally(new IOException("Antwortgrenze überschritten"));
                    return;
                }
                byte[] bytes = new byte[laenge];
                teil.get(bytes);
                ausgabe.writeBytes(bytes);
                groesse += laenge;
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable fehler) {
            inhalt.completeExceptionally(fehler);
        }

        @Override
        public void onComplete() {
            inhalt.complete(ausgabe.toByteArray());
        }
    }
}
