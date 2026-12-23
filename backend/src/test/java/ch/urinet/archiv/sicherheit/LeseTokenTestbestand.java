package ch.urinet.archiv.sicherheit;

import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.domain.ApiClient;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ApiTokenScope;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.junit.jupiter.api.function.Executable;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertAll;

/**
 * Tokens der Lesezugriff-Szenarien (Spec 15), die mehrere Schritt-Klassen brauchen (Lesezugriff und Hybridsuche). Sie
 * entstehen zur Laufzeit mit synthetischem Halter; {@code LesezugriffSchritte} widerruft und löscht sie nach jedem
 * Szenario. Nie ein echtes Token.
 */
@ApplicationScoped
public class LeseTokenTestbestand {

    private static final ZoneId ZEITZONE = ZoneId.of("Europe/Zurich");

    private record Eintrag(String mandant, String text) {
    }

    @Inject
    ApiTokenVerwaltung verwaltung;

    @Inject
    Clock uhr;

    @Inject
    Instance<AgroalDataSource> datenbank;

    private final Map<String, Eintrag> tokens = new LinkedHashMap<>();

    /** Lese-Token mit Ablauf morgen, Halter ist der Inhaber des Mandanten. */
    public void leseTokenAnlegen(String mandant, String name) {
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant, "Probe " + name, "lesen",
                Optional.of(LocalDate.now(uhr.withZone(ZEITZONE)).plusDays(1)), Optional.empty(),
                Optional.of(Testanmeldung.sub("inhaber-" + mandant)));
        tokens.put(name, new Eintrag(mandant, erstellt.token().text()));
    }

    /** Token eines anderen Scopes (Gegenprobe Req 1.4). */
    public void tokenAnlegen(String mandant, String name, String scope) {
        ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(mandant, "Probe " + name, scope);
        tokens.put(name, new Eintrag(mandant, erstellt.token().text()));
    }

    public String wert(String name) {
        Eintrag eintrag = tokens.get(name);
        if (eintrag == null) {
            throw new IllegalArgumentException("Unbekanntes Testtoken: " + name);
        }
        return eintrag.text();
    }

    public String id(String name) {
        return ApiToken.lesen(wert(name)).orElseThrow().id();
    }

    public String principal(String name) {
        return ApiToken.principal(id(name));
    }

    public String mandant(String name) {
        return tokens.get(name).mandant();
    }

    public void widerrufen(String name) {
        verwaltung.widerrufen(new MandantCode(mandant(name)), id(name), Optional.empty());
    }

    /** Stand des Tokens in der Verwaltung (Aufgabe 51.3: unverändert nach abgewiesenen Versuchen). */
    public ApiClient client(String name) {
        String id = id(name);
        return verwaltung.liste(new MandantCode(mandant(name))).stream().filter(c -> c.id().equals(id)).findFirst()
                .orElseThrow();
    }

    /** Anzahl Tokens des Mandanten in der Verwaltung, aktive und widerrufene. */
    public int anzahl(String mandant) {
        return verwaltung.liste(new MandantCode(mandant)).size();
    }

    public Iterable<String> werte() {
        return tokens.values().stream().map(Eintrag::text).toList();
    }

    public void aufraeumen() {
        try {
            assertAll("Lese-Tokens entfernen", tokens.values().stream().<Executable>map(eintrag -> () -> {
                String id = ApiToken.lesen(eintrag.text()).orElseThrow().id();
                MandantCode code = new MandantCode(eintrag.mandant());
                verwaltung.liste(code).stream()
                        .filter(client -> client.id().equals(id) && client.aktiv()
                                && client.scope() == ApiTokenScope.LESEN)
                        .findFirst()
                        .ifPresent(client -> verwaltung.widerrufen(code, id, Optional.empty()));
                loeschen(id);
            }));
        } finally {
            tokens.clear();
        }
    }

    private void loeschen(String id) throws SQLException {
        try (Connection verbindung = datenbank.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement("delete from public.api_client where id = ?")) {
            befehl.setString(1, id);
            befehl.executeUpdate();
        }
    }
}
