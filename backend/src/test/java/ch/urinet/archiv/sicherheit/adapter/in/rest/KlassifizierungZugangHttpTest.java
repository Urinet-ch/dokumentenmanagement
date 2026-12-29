package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import io.agroal.api.AgroalDataSource;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.configuration.MemorySize;
import io.quarkus.scheduler.Scheduler;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class KlassifizierungZugangHttpTest {

    @Inject MandantProvisionierung provisionierung;
    @Inject ApiTokenVerwaltung tokens;
    @Inject WebseitenSchluesselVerwaltung webseiten;
    @Inject ZugangZustandCache zustand;
    @Inject MeterRegistry kennzahlen;
    @ConfigProperty(name = "archiv.http.max-anfrage") MemorySize grenze;
    @Inject AgroalDataSource datenbank;
    @Inject Clock uhr;
    @Inject Scheduler scheduler;
    @TestHTTPResource URI basis;

    private static final String UUID_MUSTER = "[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}";

    private static final String ABGLEICH = "zugang-einstellung-abgleichen";

    private record Token(String name, String wert, boolean passend) {
    }

    /** Der Abgleich mit der Datenbank alle fünf Sekunden würde den hier veröffentlichten Schalter zurücksetzen. */
    @BeforeEach
    void abgleichAnhalten() {
        scheduler.pause(ABGLEICH);
        assertThat(scheduler.isRunning()).isTrue();
        assertThat(scheduler.getScheduledJob(ABGLEICH)).isNotNull();
    }

    @AfterEach
    void abgleichFortsetzen() {
        scheduler.resume(ABGLEICH);
    }

    @Test
    void antwortenFuerZugangswegeUndPfadschreibweisen() throws Exception {
        mandantSicherstellen();
        var klassifizierung = tokens.erstellen("urinet", "Probe Zugang", "klassifizieren",
                Optional.of(LocalDate.now(uhr.withZone(ZoneId.of("Europe/Zurich"))).plusDays(1)));
        var importToken = tokens.erstellen("urinet", "Probe Zugang", "import", Optional.empty());
        ApiToken fremd = ApiToken.neu(new SecureRandom());
        List<Token> arten = List.of(
                new Token("ohne", "", false),
                new Token("unbekannt", fremd.text(), false),
                new Token("ungueltig", "ua_" + klassifizierung.token().id() + "_" + fremd.geheimnis(), false),
                new Token("unpassend", importToken.token().text(), false),
                new Token("passend", klassifizierung.token().text(), true));
        ZugangEinstellung original = zustand.stand().orElseThrow();
        try {
            for (boolean schalter : List.of(false, true)) {
                zustand.veroeffentlichen(new ZugangEinstellung(original.version(), schalter,
                        original.ausnahmeWebseiten(), Optional.empty(), original.geaendertAm()));
                abweisungenSindGleich(arten);
                if (!schalter) {
                    abweisungenOhneLaengeSindGleich(arten);
                }
                for (boolean tailnet : List.of(false, true)) {
                    for (String pfad : List.of("/api/v1/klassifizierung/abholen",
                            "/api/v1/klassifizierung%2Fabholen",
                            "/api/v1/klassifizierung/%2e%2e/klassifizierung/abholen",
                            "/api/v1/klassifizierung;segment/abholen",
                            "/api/v1/%6blassifizierung/abholen",
                            "/api/v1/./klassifizierung/abholen",
                            "/api/v1//klassifizierung/abholen",
                            "/api/v1/dokumente/../klassifizierung/abholen",
                            "/api/v1/klassifizierung/unbekannt/weiter")) {
                        for (Token token : arten) {
                            int erwartet = !tailnet ? (schalter ? 403 : 401)
                                    : !pfad.equals("/api/v1/klassifizierung/abholen") ? 404
                                    : token.passend() ? 200 : token.name().equals("unpassend") ? 403 : 401;
                            assertThat(aufrufen("POST", pfad, "application/json", token.wert(), tailnet))
                                    .as("%s, tailnet=%s, schalter=%s, token=%s",
                                            pfad, tailnet, schalter, token.name()).isEqualTo(erwartet);
                        }
                    }
                }
            }
            zustand.veroeffentlichen(new ZugangEinstellung(original.version(), false,
                    original.ausnahmeWebseiten(), Optional.empty(), original.geaendertAm()));
            for (String[] anfrage : List.of(
                    new String[]{"GET", "/api/v1/klassifizierung/abholen", "application/json"},
                    new String[]{"POST", "/api/v1/klassifizierung/abholen", "text/plain"},
                    new String[]{"POST", "/api/v1/klassifizierung/unbekannt/weiter", "application/json"})) {
                assertThat(aufrufen(anfrage[0], anfrage[1], anfrage[2], klassifizierung.token().text(), false))
                        .as("%s %s", anfrage[0], anfrage[1]).isEqualTo(401);
            }
        } finally {
            zustand.veroeffentlichen(original);
            tokensLoeschen(List.of(klassifizierung.token().id(), importToken.token().id()));
        }
    }

    @Test
    @Tag("spec-16")
    @Tag("req-9.1")
    void nichtAngemeldeteKlassifizierungZaehltInLaufenderAnwendungGenauEinmal() throws Exception {
        ZugangEinstellung original = zustand.stand().orElseThrow();
        Counter verweigerungen = kennzahlen.get("archiv.zugang.verweigert").tag("grund", "NUR_TAILNET").counter();
        double vorher = verweigerungen.count();
        try {
            zustand.veroeffentlichen(new ZugangEinstellung(original.version(), false,
                    original.ausnahmeWebseiten(), Optional.empty(), original.geaendertAm()));

            assertThat(aufrufen("POST", "/api/v1/klassifizierung/abholen", "application/json", "", false))
                    .isEqualTo(401);
            assertThat(verweigerungen.count()).isEqualTo(vorher + 1);
        } finally {
            zustand.veroeffentlichen(original);
        }
    }

    @Test
    void abgewiesenesTokenWirdNurImEigenenMandantenProtokolliert() throws Exception {
        mandantSicherstellen("urinet");
        mandantSicherstellen("vhf-gsk");
        var ablauf = Optional.of(LocalDate.now(uhr.withZone(ZoneId.of("Europe/Zurich"))).plusDays(1));
        ZugangEinstellung original = zustand.stand().orElseThrow();
        List<String> tokenIds = new ArrayList<>();
        try {
            var urinet = tokens.erstellen("urinet", "Probe Zugang", "klassifizieren", ablauf).token();
            tokenIds.add(urinet.id());
            var vhf = tokens.erstellen("vhf-gsk", "Probe Zugang", "klassifizieren", ablauf).token();
            tokenIds.add(vhf.id());
            zustand.veroeffentlichen(new ZugangEinstellung(original.version(), false,
                    original.ausnahmeWebseiten(), Optional.empty(), original.geaendertAm()));
            for (ApiToken token : List.of(urinet, vhf)) {
                assertThat(aufrufen("POST", "/api/v1/klassifizierung/abholen", "application/json",
                        token.text(), false)).isEqualTo(401);
            }
            protokollPruefen("m_urinet", urinet.id(), vhf.id());
            protokollPruefen("m_vhf_gsk", vhf.id(), urinet.id());
        } finally {
            zustand.veroeffentlichen(original);
            tokensLoeschen(tokenIds);
        }
    }

    private void protokollPruefen(String schema, String eigeneId, String fremdeId) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select benutzer, details->>'grund', details->>'fehlercode', details->>'kanal' from "
                             + schema + ".zugriff_protokoll where aktion = 'VERWEIGERT' and benutzer in (?, ?)")) {
            abfrage.setString(1, ApiToken.principal(eigeneId));
            abfrage.setString(2, ApiToken.principal(fremdeId));
            try (var zeile = abfrage.executeQuery()) {
                assertThat(zeile.next()).isTrue();
                assertThat(zeile.getString(1)).isEqualTo(ApiToken.principal(eigeneId));
                assertThat(zeile.getString(2)).isEqualTo("LOKALE_KLASSIFIZIERUNG");
                assertThat(zeile.getString(3)).isEqualTo("TAILNET");
                assertThat(zeile.getString(4)).isEqualTo("KLASSIFIZIERUNG_ABHOLEN");
                assertThat(zeile.next()).isFalse();
            }
        }
    }

    /** Ausserhalb des Tailnets hängt die ganze Antwort (Status, Kopfzeilen, Körper) nicht vom Token ab. */
    private void abweisungenSindGleich(List<Token> arten) throws Exception {
        for (String methode : List.of("HEAD", "GET", "POST", "OPTIONS")) {
            for (String pfad : List.of("/api/v1/klassifizierung/abholen", "/api/v1/%6blassifizierung/abholen",
                    "/api/v1/klassifizierung/11111111-1111-4111-8111-111111111111/seiten/1",
                    "/api/v1/klassifizierung/unbekannt/weiter")) {
                String erste = null;
                for (Token token : arten) {
                    String antwort = antwort(methode, pfad, "application/json", token.wert(), false)
                            .replaceAll(UUID_MUSTER, "<id>");
                    erste = erste == null ? antwort : erste;
                    assertThat(antwort).as("%s %s, %s", methode, pfad, token.name()).isEqualTo(erste);
                }
            }
        }
    }

    /** Die Grössengrenze gilt ohne Längenangabe weiterhin überall, wo die Anfrage nicht ohnehin abgewiesen wird. */
    @Test
    void grenzeOhneLaengenangabeGiltWeiterhin() throws Exception {
        mandantSicherstellen();
        ZugangEinstellung original = zustand.stand().orElseThrow();
        ApiToken webseite = webseiten.erstellen("urinet", "probe-" + UUID.randomUUID().toString().substring(0, 8),
                "erfassung", null, false).token();
        ApiToken importToken = tokens.erstellen("urinet", "Probe Grenze", "import", Optional.empty()).token();
        try {
            zustand.veroeffentlichen(new ZugangEinstellung(original.version(), false,
                    original.ausnahmeWebseiten(), Optional.empty(), original.geaendertAm()));
            assertThat(statusZuGross("POST", "/api/v1/dokumente/pruefsummen", importToken)).isEqualTo(413);
            for (String pfad : List.of("/public/v1/erfassung/bearbeiter/wp:1",
                    "/api/v1/klassifizierung/../../../public/v1/erfassung/bearbeiter/wp:1")) {
                assertThat(statusZuGross("PUT", pfad, webseite)).as(pfad).isEqualTo(413);
            }
        } finally {
            zustand.veroeffentlichen(original);
            tokensLoeschen(List.of(webseite.id(), importToken.id()));
        }
    }

    private int statusZuGross(String methode, String pfad, ApiToken token) throws Exception {
        try (Socket socket = new Socket(basis.getHost(), basis.getPort())) {
            socket.setSoTimeout(10000);
            OutputStream ausgabe = socket.getOutputStream();
            ausgabe.write((methode + " " + pfad + " HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\n"
                    + "Authorization: Bearer " + token.text() + "\r\nTransfer-Encoding: chunked\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            // Genau ein Zeichen über der Grenze und ohne Ende: So bleibt nichts ungelesen, wenn der Server schliesst
            byte[] stueck = ("10000\r\n" + "a".repeat(0x10000) + "\r\n").getBytes(StandardCharsets.US_ASCII);
            for (long gesendet = 0; gesendet < grenze.asLongValue(); gesendet += 0x10000) {
                ausgabe.write(stueck);
            }
            ausgabe.write("1\r\na\r\n".getBytes(StandardCharsets.US_ASCII));
            ausgabe.flush();
            String antwort = new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);
            return Integer.parseInt(antwort.split(" ")[1]);
        }
    }

    /** Auch ein Körper ohne Längenangabe, der nie endet, ändert die Abweisung nicht und verzögert sie nicht. */
    private void abweisungenOhneLaengeSindGleich(List<Token> arten) throws Exception {
        String erste = null;
        for (Token token : arten) {
            String antwort = antwortOhneLaenge(token.wert()).replaceAll(UUID_MUSTER, "<id>");
            erste = erste == null ? antwort : erste;
            assertThat(antwort).as("ohne Längenangabe, %s", token.name()).startsWith("HTTP/1.1 401 ")
                    .isEqualTo(erste);
        }
    }

    private String antwortOhneLaenge(String token) throws Exception {
        try (Socket socket = new Socket(basis.getHost(), basis.getPort())) {
            socket.setSoTimeout(10000);
            String kopf = "POST /api/v1/klassifizierung/abholen HTTP/1.1\r\nHost: localhost\r\n"
                    + "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\n"
                    + "X-Archiv-Erwarteter-Mandant: urinet\r\n"
                    + (token.isEmpty() ? "" : "Authorization: Bearer " + token + "\r\n");
            socket.getOutputStream().write((kopf + "\r\n2\r\n{}\r\n").getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            var eingabe = socket.getInputStream();
            var antwort = new ByteArrayOutputStream();
            while (!antwort.toString(StandardCharsets.US_ASCII).endsWith("\r\n\r\n")) {
                int zeichen = eingabe.read();
                assertThat(zeichen).as("Antwort endet vor den Kopfzeilen").isNotNegative();
                antwort.write(zeichen);
            }
            Matcher laenge = Pattern.compile("(?i)content-length: ([0-9]+)")
                    .matcher(antwort.toString(StandardCharsets.US_ASCII));
            assertThat(laenge.find()).isTrue();
            antwort.write(eingabe.readNBytes(Integer.parseInt(laenge.group(1))));
            return antwort.toString(StandardCharsets.UTF_8);
        }
    }

    private void mandantSicherstellen() throws Exception {
        mandantSicherstellen("urinet");
    }

    private void mandantSicherstellen(String code) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ? and aktiv")) {
            abfrage.setString(1, code);
            try (var zeile = abfrage.executeQuery()) {
                if (!zeile.next()) {
                    provisionierung.anlegen(code, null, null);
                }
            }
        }
    }

    private void tokensLoeschen(List<String> ids) throws Exception {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement loeschen = verbindung.prepareStatement("delete from public.api_client where id = ?")) {
            for (String id : ids) {
                loeschen.setString(1, id);
                loeschen.executeUpdate();
            }
        }
    }

    private int aufrufen(String methode, String pfad, String medientyp, String token, boolean tailnet)
            throws Exception {
        return Integer.parseInt(antwort(methode, pfad, medientyp, token, tailnet).split(" ")[1]);
    }

    private String antwort(String methode, String pfad, String medientyp, String token, boolean tailnet)
            throws Exception {
        try (Socket socket = new Socket(basis.getHost(), basis.getPort())) {
            socket.setSoTimeout(30000);
            List<String> kopf = new ArrayList<>(List.of(methode + " " + pfad + " HTTP/1.1",
                    "Host: localhost", "Connection: close", "Content-Type: " + medientyp,
                    "X-Archiv-Erwarteter-Mandant: urinet", "Content-Length: 2"));
            if (!token.isEmpty()) {
                kopf.add("Authorization: Bearer " + token);
            }
            if (tailnet) {
                kopf.add("X-Archiv-Zugangsweg: tailnet");
            }
            OutputStream ausgabe = socket.getOutputStream();
            ausgabe.write((String.join("\r\n", kopf) + "\r\n\r\n{}").getBytes(StandardCharsets.US_ASCII));
            ausgabe.flush();
            String antwort = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(antwort).startsWith("HTTP/1.1 ");
            return antwort;
        }
    }
}
