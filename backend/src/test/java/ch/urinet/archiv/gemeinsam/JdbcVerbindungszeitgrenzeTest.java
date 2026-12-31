package ch.urinet.archiv.gemeinsam;

import org.junit.jupiter.api.Test;
import org.postgresql.PGProperty;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class JdbcVerbindungszeitgrenzeTest {

    private static final String SCHLUESSEL = "quarkus.datasource.jdbc.additional-jdbc-properties.";
    /** Längste Anweisungsfrist der Anwendung (Vollexport des Mandanten). */
    private static final int LAENGSTE_ANWEISUNG_S = 300;

    @Test
    void konfigurierteLesefristIstDemTreiberBekanntUndLiegtUeberDenAnweisungsfristen() throws IOException {
        Properties konfiguration = new Properties();
        try (InputStream inhalt = getClass().getResourceAsStream("/application.properties")) {
            konfiguration.load(new InputStreamReader(inhalt, StandardCharsets.UTF_8));
        }
        String frist = konfiguration.getProperty(SCHLUESSEL + PGProperty.SOCKET_TIMEOUT.getName());

        assertThat(frist).as("Lesefrist der JDBC-Verbindung").isNotNull();
        assertThat(Integer.parseInt(frist)).isGreaterThan(LAENGSTE_ANWEISUNG_S);
    }

    @Test
    void postgresOhneAntwortWirdDurchSocketZeitgrenzeAbgebrochen() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            CountDownLatch startmeldungEmpfangen = new CountDownLatch(1);
            CountDownLatch peerWarten = new CountDownLatch(1);
            AtomicReference<Socket> gegenstelle = new AtomicReference<>();
            Thread peer = Thread.ofPlatform().daemon().start(() -> {
                try (Socket socket = server.accept()) {
                    gegenstelle.set(socket);
                    if (socket.getInputStream().read() >= 0) {
                        startmeldungEmpfangen.countDown();
                    }
                    peerWarten.await();
                } catch (IOException ignored) {
                    // Der Client schliesst die Verbindung nach Ablauf seiner Frist.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            try {
                Properties eigenschaften = new Properties();
                eigenschaften.setProperty("socketTimeout", "1");
                eigenschaften.setProperty("connectTimeout", "5");
                String url = "jdbc:postgresql://127.0.0.1:" + server.getLocalPort()
                        + "/archiv?sslmode=disable";
                long start = System.nanoTime();

                assertTimeoutPreemptively(Duration.ofSeconds(3), () ->
                        assertThatThrownBy(() -> DriverManager.getConnection(url, eigenschaften))
                                .isInstanceOf(SQLException.class));

                assertThat(startmeldungEmpfangen.await(1, TimeUnit.SECONDS)).isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
            } finally {
                Socket socket = gegenstelle.get();
                if (socket != null) {
                    socket.close();
                }
                server.close();
                peerWarten.countDown();
                peer.join(1000);
            }
        }
    }
}
