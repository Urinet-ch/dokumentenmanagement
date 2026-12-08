package ch.urinet.archiv.sicherheit.adapter.out.krypto;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("spec-01")
@Tag("req-2.5")
class HmacGeheimnisHasherTest {

    private static final String SCHLUESSEL = "synthetic-test-key-for-token-verification";
    private final HmacGeheimnisHasher hasher = new HmacGeheimnisHasher(SCHLUESSEL);

    @Test
    void prueftNurPassendesGeheimnisMitGleichemSchluessel() {
        String hash = hasher.hashen("synthetic-token-value");

        assertThat(hash).startsWith("hmac-sha256$v1$").doesNotContain("synthetic-token-value");
        assertThat(hasher.pruefen("synthetic-token-value", hash)).isTrue();
        assertThat(hasher.pruefen("another-synthetic-value", hash)).isFalse();
        assertThat(new HmacGeheimnisHasher("another-synthetic-key-for-token-verification")
                .pruefen("synthetic-token-value", hash)).isFalse();
    }

    @Test
    void lehntUngueltigeFormateUndZuKurzenSchluesselAb() {
        assertThat(hasher.pruefen("synthetic-token-value", null)).isFalse();
        assertThat(hasher.pruefen("synthetic-token-value", "unbekanntes-format")).isFalse();
        assertThat(hasher.pruefen("synthetic-token-value", "hmac-sha256$v1$invalid!")).isFalse();
        assertThatThrownBy(() -> new HmacGeheimnisHasher("too-short"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fehlenderSchluesselVerhindertDasHashen() {
        HmacGeheimnisHasher ohneSchluessel = new HmacGeheimnisHasher("");

        assertThatThrownBy(() -> ohneSchluessel.hashen("synthetic-token-value"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nicht konfiguriert");
    }
}
