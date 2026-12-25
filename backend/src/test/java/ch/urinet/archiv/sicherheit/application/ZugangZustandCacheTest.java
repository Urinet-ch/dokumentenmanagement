package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZugangZustandCacheTest {

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    void notausKonfigurationIstExplizitUndErlaubtNurEinOderAus() {
        assertThat(ZugangZustandCache.notausAktiv("ein")).isTrue();
        assertThat(ZugangZustandCache.notausAktiv("aus")).isFalse();
        assertThatThrownBy(() -> ZugangZustandCache.notausAktiv("ja"))
                .isInstanceOf(IllegalStateException.class);
        for (String wert : new String[] {"", " "}) {
            assertThatThrownBy(() -> ZugangZustandCache.notausAktiv(wert))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

}
