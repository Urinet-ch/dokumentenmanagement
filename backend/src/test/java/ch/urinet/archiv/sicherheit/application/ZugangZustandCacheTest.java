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

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    void aeltererZustandUeberschreibtEinenBereitsVeroeffentlichtenNeuerenNicht() {
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen());
        ZugangEinstellung neuer = einstellung(9, true);
        ZugangEinstellung aelter = einstellung(8, false);

        cache.veroeffentlichen(neuer);
        cache.veroeffentlichen(aelter);

        assertThat(cache.stand()).contains(neuer);
        assertThat(cache.nurTailnet()).isTrue();
    }

    private static ZugangEinstellungPort einstellungen() {
        return new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                throw new UnsupportedOperationException();
            }

            @Override
            public ZugangEinstellungPort.Aenderung aendern(int erwarteteVersion, boolean nurTailnet,
                                                           boolean ausnahmeWebseiten, String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static ZugangEinstellung einstellung(int version, boolean nurTailnet) {
        return new ZugangEinstellung(version, nurTailnet, false, Optional.empty(), Instant.EPOCH);
    }
}
