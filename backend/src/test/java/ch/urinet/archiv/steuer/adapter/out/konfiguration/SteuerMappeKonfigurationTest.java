package ch.urinet.archiv.steuer.adapter.out.konfiguration;

import ch.urinet.archiv.steuer.domain.SteuerMappeGrenzen;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class SteuerMappeKonfigurationTest {
    @Inject
    SteuerMappeGrenzen grenzen;

    @Test
    void gebundeneKonfigurationEntsprichtDenStandardgrenzen() {
        assertThat(grenzen).isEqualTo(SteuerMappeGrenzen.STANDARD);
    }
}
