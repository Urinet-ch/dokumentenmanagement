package ch.urinet.archiv.gemeinsam.adapter.in.health;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OeffentlicheLivenessRouteTest {

    @Test
    void loggtBeiFehlernNurDieUrsachentypen() {
        String vertraulich = "SYNTHETISCHER_FEHLERTEXT_4713";

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            OeffentlicheLivenessRoute.protokolliereFehler(new IllegalStateException(vertraulich));

            assertThat(log.eintraege()).singleElement().satisfies(eintrag -> {
                assertThat(log.nachricht(eintrag))
                        .contains("Liveness-Prüfung fehlgeschlagen: ursache=java.lang.IllegalStateException")
                        .doesNotContain(vertraulich);
                assertThat(eintrag.getThrown()).isNull();
            });
            assertThat(log.volltext()).doesNotContain(vertraulich);
        }
    }
}
