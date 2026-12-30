package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VersionskopfTest {

    @Test
    void fehlenderVersionskopfLiefertVersionFehlt() {
        assertFehler(null, Fehlercode.VERSION_FEHLT);
        assertFehler("  ", Fehlercode.VERSION_FEHLT);
    }

    @Test
    void akzeptiertEineStarkeEtagnMitNeunstelligerVersion() {
        assertThat(Versionskopf.version(" \"999999999\" ")).isEqualTo(999999999);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "W/\"1\"", "\"1\", \"2\"", "\"1000000000\"", "\"abc\"", "1"})
    void ungueltigerEtagsLiefertVersionskonflikt(String ifMatch) {
        assertFehler(ifMatch, Fehlercode.VERSION_KONFLIKT);
    }

    private static void assertFehler(String ifMatch, Fehlercode code) {
        assertThatThrownBy(() -> Versionskopf.version(ifMatch))
                .isInstanceOfSatisfying(FachFehler.class, fehler -> assertThat(fehler.code()).isEqualTo(code));
    }
}
