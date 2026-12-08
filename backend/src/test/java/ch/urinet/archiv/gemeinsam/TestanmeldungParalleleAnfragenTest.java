package ch.urinet.archiv.gemeinsam;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class TestanmeldungParalleleAnfragenTest {

    @Test
    void paralleleTokenAnfragenFuerGleichenBenutzerTeilenDieAnmeldung() throws Exception {
        CountDownLatch bereit = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var anfragen = Executors.newFixedThreadPool(2)) {
            Callable<String> anmeldung = () -> {
                bereit.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Parallele TOTP-Anfragen wurden nicht freigegeben");
                }
                return Testanmeldung.token("inhaber-urinet");
            };
            var erste = anfragen.submit(anmeldung);
            var zweite = anfragen.submit(anmeldung);
            assertThat(bereit.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            String erstesToken = erste.get(60, TimeUnit.SECONDS);
            String zweitesToken = zweite.get(60, TimeUnit.SECONDS);
            assertThat(erstesToken.equals(zweitesToken)).isTrue();
        }
    }
}
