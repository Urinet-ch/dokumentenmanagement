package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.Testdateien;
import ch.urinet.archiv.mandant.application.MandantFehler;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import ch.urinet.archiv.sicherheit.application.WebseitenSchluesselVerwaltung;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
@QuarkusTest
@Tag("start-1")
@Tag("spec-01")
@TestProfile(UploadPlatzVerbindungTest.Profil.class)
class UploadPlatzVerbindungTest {
    private static final String BOUNDARY = "uploadplatz-test";

    public static class Profil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "archiv.upload.max-anfrage", "64K",
                    "archiv.upload.grenzen.anfragen-je-fenster", "12",
                    "archiv.upload.grenzen.import-anfragen-je-fenster", "12",
                    "archiv.upload.grenzen.bytes-je-fenster", "60K",
                    "archiv.upload.grenzen.zeitfenster", "1h");
        }
    }

    @Inject MandantProvisionierung provisionierung;
    @Inject ApiTokenVerwaltung tokens;
    @Inject WebseitenSchluesselVerwaltung webseitenSchluessel;
    @Inject UploadPlatz platz;

    @Test
    void appUploadsLassenAntwortreservierungenAufEinerVerbindungFrei() throws Exception {
        mandantSicherstellen();
        String app = tokens.erstellen("urinet", "Probe", "import").token().text();
        String generator = tokens.erstellen("urinet", "Probe", "generator").token().text();

        try (Socket socket = verbinden()) {
            for (int i = 0; i < 3; i++) {
                assertThat(senden(socket, "/api/v1/dokumente", app, null, multipartPdf()).status()).isEqualTo(202);
                wartenBis(() -> platz.reservierteBytes() == 0);
            }
            assertThat(senden(socket, "/api/v1/dokumente", app, null, multipartUnknown()).status()).isEqualTo(415);
            wartenBis(() -> platz.reservierteBytes() == 0);
            assertThat(senden(socket, "/api/v1/dokumente", generator, null, multipartPdf()).status()).isEqualTo(403);
            wartenBis(() -> platz.reservierteBytes() == 0);
        }

        String begrenzter = tokens.erstellen("urinet", "Probe", "import").token().text();
        try (Socket socket = verbinden()) {
            for (int i = 0; i < 12; i++) {
                assertThat(senden(socket, "/api/v1/dokumente", begrenzter, null, multipartPdf()).status())
                        .isEqualTo(202);
                wartenBis(() -> platz.reservierteBytes() == 0);
            }
            assertThat(senden(socket, "/api/v1/dokumente", begrenzter, null, multipartPdf()).status())
                    .isEqualTo(429);
            wartenBis(() -> platz.reservierteBytes() == 0);
        }
    }

    @Test
    void webseitenUploadsLassenAntwortreservierungenAufEinerVerbindungFrei() throws Exception {
        mandantSicherstellen();
        String token = webseitenSchluessel.erstellen("urinet",
                "probe-" + UUID.randomUUID().toString().substring(0, 8), "erfassung", null, false).token().text();
        io.restassured.RestAssured.given().auth().oauth2(token).contentType("application/json")
                .body(Map.of("name", "Probe"))
                .put("/public/v1/erfassung/bearbeiter/wp:1").then().statusCode(204);

        try (Socket socket = verbinden()) {
            for (int i = 0; i < 2; i++) {
                assertThat(senden(socket, "/public/v1/erfassung/dokumente", token, "wp:1",
                        webseitenMultipart(Testdateien.pdf())).status()).isEqualTo(202);
                wartenBis(() -> platz.reservierteBytes() == 0);
            }
            assertThat(senden(socket, "/public/v1/erfassung/dokumente", token, "wp:1",
                    webseitenMultipart(Testdateien.pdf(61_000))).status()).isEqualTo(429);
            wartenBis(() -> platz.reservierteBytes() == 0);
        }
    }

    @Test
    void abbruchVorUndWaehrendDesKoerpersGibtReservierungFrei() throws Exception {
        mandantSicherstellen();
        String token = tokens.erstellen("urinet", "Probe", "import").token().text();
        byte[] koerper = multipartPdf();
        AtomicInteger pruefungen = new AtomicInteger();
        UploadPlatz testPlatzVorher = platzMitZaehler(pruefungen);
        QuarkusMock.installMockForType(testPlatzVorher, UploadPlatz.class);

        try (Socket socket = verbinden()) {
            assertThat(senden(socket, "/api/v1/dokumente", token, null, multipartPdf()).status()).isEqualTo(202);
            wartenBis(() -> testPlatzVorher.reservierteBytes() == 0);
            long vorher = testPlatzVorher.reservierteBytes();
            kopfSenden(socket, "/api/v1/dokumente", token, koerper.length);
            wartenBis(() -> pruefungen.get() == 2);
            wartenBis(() -> testPlatzVorher.reservierteBytes() == vorher + koerper.length);
            socket.setSoLinger(true, 0);
        }
        wartenBis(() -> testPlatzVorher.reservierteBytes() == 0);

        AtomicInteger pruefungenWaehrend = new AtomicInteger();
        UploadPlatz testPlatzWaehrend = platzMitZaehler(pruefungenWaehrend);
        QuarkusMock.installMockForType(testPlatzWaehrend, UploadPlatz.class);
        try (Socket socket = verbinden()) {
            assertThat(senden(socket, "/api/v1/dokumente", token, null, multipartPdf()).status()).isEqualTo(202);
            wartenBis(() -> testPlatzWaehrend.reservierteBytes() == 0);
            long vorher = testPlatzWaehrend.reservierteBytes();
            kopfSenden(socket, "/api/v1/dokumente", token, koerper.length);
            wartenBis(() -> pruefungenWaehrend.get() == 2);
            wartenBis(() -> testPlatzWaehrend.reservierteBytes() == vorher + koerper.length);
            socket.getOutputStream().write(koerper, 0, Math.min(koerper.length - 1, 128));
            socket.getOutputStream().flush();
            socket.setSoLinger(true, 0);
        }
        wartenBis(() -> testPlatzWaehrend.reservierteBytes() == 0);
    }

    @Test
    void chunkedAnfrageOhneContentLengthAntwortet413UndGibtReservierungFrei() throws Exception {
        mandantSicherstellen();
        String token = tokens.erstellen("urinet", "Probe", "import").token().text();
        String chunkedToken = tokens.erstellen("urinet", "Probe", "import").token().text();
        byte[] koerper = new byte[80 * 1024];
        String chunked = "POST /api/v1/dokumente HTTP/1.1\r\nHost: localhost\r\n"
                + "Authorization: Bearer " + chunkedToken + "\r\n"
                + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                + "Transfer-Encoding: chunked\r\nConnection: keep-alive\r\n\r\n"
                + Integer.toHexString(koerper.length) + "\r\n";
        try (Socket socket = verbinden()) {
            assertThat(senden(socket, "/api/v1/dokumente", token, null, multipartPdf()).status()).isEqualTo(202);
            socket.getOutputStream().write(chunked.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(koerper);
            socket.getOutputStream().write("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            assertThat(antwortLesen(socket).status()).isEqualTo(413);
        }
        wartenBis(() -> platz.reservierteBytes() == 0);
    }

    @Test
    void abbruchWaehrendDerPlatzpruefungGibtReservierungFrei() throws Exception {
        mandantSicherstellen();
        String token = tokens.erstellen("urinet", "Probe", "import").token().text();
        AtomicInteger pruefungen = new AtomicInteger();
        CountDownLatch pruefungGestartet = new CountDownLatch(1);
        CountDownLatch pruefungFortsetzen = new CountDownLatch(1);
        CountDownLatch reservierungErstellt = new CountDownLatch(1);
        CountDownLatch reservierungFortsetzen = new CountDownLatch(1);
        UploadPlatz langsam = new UploadPlatz(Path.of("test"), 0, () -> {
            if (pruefungen.incrementAndGet() == 2) {
                pruefungGestartet.countDown();
            }
            if (pruefungen.get() == 2) {
                try {
                    pruefungFortsetzen.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
            }
            return Long.MAX_VALUE;
        }) {
            @Override
            Reservierung reservieren(long bytes) {
                Reservierung reservierung = super.reservieren(bytes);
                if (pruefungen.get() == 2) {
                    reservierungErstellt.countDown();
                    try {
                        if (!reservierungFortsetzen.await(5, TimeUnit.SECONDS)) {
                            reservierung.close();
                            throw new IllegalStateException("Reservierung wurde nicht freigegeben");
                        }
                    } catch (InterruptedException e) {
                        reservierung.close();
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
                return reservierung;
            }
        };
        QuarkusMock.installMockForType(langsam, UploadPlatz.class);
        try {
            try (Socket socket = verbinden()) {
                assertThat(senden(socket, "/api/v1/dokumente", token, null, multipartPdf()).status()).isEqualTo(202);
                wartenBis(() -> langsam.reservierteBytes() == 0);
                kopfSenden(socket, "/api/v1/dokumente", token, 128);
                assertThat(pruefungGestartet.await(5, TimeUnit.SECONDS)).isTrue();
                socket.setSoLinger(true, 0);
            }
            pruefungFortsetzen.countDown();
            assertThat(reservierungErstellt.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(langsam.reservierteBytes()).isEqualTo(128);
        } finally {
            pruefungFortsetzen.countDown();
            reservierungFortsetzen.countDown();
        }
        wartenBis(() -> langsam.reservierteBytes() == 0);
    }

    private void mandantSicherstellen() {
        try {
            provisionierung.anlegen("urinet", null, null);
        } catch (MandantFehler e) {
            assertThat(e.grund()).isEqualTo(MandantFehler.Grund.MANDANT_EXISTIERT);
        }
    }

    private static UploadPlatz platzMitZaehler(AtomicInteger pruefungen) {
        return new UploadPlatz(Path.of("test"), 0, () -> {
            pruefungen.incrementAndGet();
            return Long.MAX_VALUE;
        });
    }

    private static Socket verbinden() throws IOException {
        Socket socket = new Socket("127.0.0.1", io.restassured.RestAssured.port);
        socket.setSoTimeout(10_000);
        return socket;
    }

    private static Antwort senden(Socket socket, String pfad, String token, String bearbeiter, byte[] body)
            throws IOException {
        StringBuilder kopf = new StringBuilder("POST ").append(pfad).append(" HTTP/1.1\r\nHost: localhost\r\n")
                .append("Authorization: Bearer ").append(token).append("\r\n")
                .append("Content-Type: multipart/form-data; boundary=").append(BOUNDARY).append("\r\n")
                .append("Content-Length: ").append(body.length).append("\r\n");
        if (bearbeiter != null) {
            kopf.append("X-Archiv-Bearbeiter: ").append(bearbeiter).append("\r\n");
        }
        kopf.append("Connection: keep-alive\r\n\r\n");
        socket.getOutputStream().write(kopf.toString().getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().write(body);
        socket.getOutputStream().flush();
        return antwortLesen(socket);
    }

    private static void kopfSenden(Socket socket, String pfad, String token, long laenge) throws IOException {
        socket.getOutputStream().write(("POST " + pfad + " HTTP/1.1\r\nHost: localhost\r\n"
                + "Authorization: Bearer " + token + "\r\n"
                + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                + "Content-Length: " + laenge + "\r\nConnection: keep-alive\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().flush();
    }

    private static byte[] multipartPdf() {
        return multipartFile("dateien", "probe.pdf", "application/pdf", Testdateien.pdf());
    }

    private static byte[] multipartUnknown() {
        return multipartFile("dateien", "probe.unknown", "application/x-unknown", new byte[]{1, 2, 3});
    }

    private static byte[] webseitenMultipart(byte[] pdf) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"datei\"; "
                + "filename=\"probe.pdf\"\r\nContent-Type: application/pdf\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        body.writeBytes(pdf);
        body.writeBytes(("\r\n--" + BOUNDARY + "\r\n").getBytes(StandardCharsets.US_ASCII));
        body.writeBytes(("Content-Disposition: form-data; name=\"referenz\"\r\n\r\n"
                + UUID.randomUUID() + "\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return body.toByteArray();
    }

    private static byte[] multipartFile(String name, String file, String type, byte[] content) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + name
                + "\"; filename=\"" + file + "\"\r\nContent-Type: " + type + "\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        body.writeBytes(content);
        body.writeBytes(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return body.toByteArray();
    }

    private static Antwort antwortLesen(Socket socket) throws IOException {
        BufferedInputStream in = new BufferedInputStream(socket.getInputStream());
        String status = zeileLesen(in);
        Map<String, String> headers = new HashMap<>();
        for (String zeile; !(zeile = zeileLesen(in)).isEmpty();) {
            int trenner = zeile.indexOf(':');
            if (trenner > 0) {
                headers.put(zeile.substring(0, trenner).toLowerCase(java.util.Locale.ROOT),
                        zeile.substring(trenner + 1).strip());
            }
        }
        int statusCode = Integer.parseInt(status.split(" ")[1]);
        if ("chunked".equalsIgnoreCase(headers.get("transfer-encoding"))) {
            chunkedKoerperLesen(in);
        } else {
            long laenge = Long.parseLong(headers.getOrDefault("content-length", "0"));
            in.readNBytes(Math.toIntExact(laenge));
        }
        return new Antwort(statusCode);
    }

    private static void chunkedKoerperLesen(BufferedInputStream in) throws IOException {
        while (true) {
            int laenge = Integer.parseInt(zeileLesen(in).split(";", 2)[0], 16);
            if (laenge == 0) {
                zeileLesen(in);
                return;
            }
            in.readNBytes(laenge);
            zeileLesen(in);
        }
    }

    private static String zeileLesen(BufferedInputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int vorher = -1;
        for (int wert; (wert = in.read()) != -1;) {
            if (vorher == '\r' && wert == '\n') {
                byte[] zeile = bytes.toByteArray();
                return new String(zeile, 0, zeile.length - 1, StandardCharsets.ISO_8859_1);
            }
            bytes.write(wert);
            vorher = wert;
        }
        throw new IOException("HTTP-Antwort endete vor einer vollständigen Zeile");
    }

    private static void wartenBis(BooleanSupplier bedingung) throws InterruptedException {
        long ende = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!bedingung.getAsBoolean() && System.nanoTime() < ende) {
            Thread.sleep(5);
        }
        if (!bedingung.getAsBoolean()) {
            fail("Erwarteter Zustand wurde nicht erreicht");
        }
    }

    private record Antwort(int status) {
    }
}
