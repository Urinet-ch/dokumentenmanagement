package ch.urinet.archiv;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BenutzerAdminKommandoRoutingTest {

    @Test
    void archivMainErkenntNeueAdminKommandosUndLehntFalscheAufrufeVorDemStartAb() {
        assertThat(ArchivMain.aufrufPruefen("mandant", "inhaber-einladen", "vhf-gsk",
                "--benutzer", "test.user", "--email", "test@example.invalid", "--vorname", "Test",
                "--nachname", "Person", "--wer", "test-betreiber")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("benutzer", "abgleichen", "urinet", "--pruefen", "--json"))
                .isEmpty();
        assertThat(ArchivMain.aufrufPruefen("mandant", "benutzer-sperren", "vhf-gsk", "--json"))
                .isEmpty();
        assertThat(ArchivMain.aufrufPruefen("verwaltung", "vorgang", "pruefen", "--mandant", "urinet"))
                .isEmpty();
        assertThat(ArchivMain.aufrufPruefen("verwaltung", "vorgang", "klaeren", "--mandant", "urinet",
                "--vorgang-id", "08b1d49a-e60c-4c98-9eb3-6cd1a337c1b2",
                "--entscheid", "abgeschlossen", "--grund", "KORREKTUR")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("benutzer", "abgleichen", "Ungueltig")).isPresent();
        assertThat(ArchivMain.aufrufPruefen("mandant", "benutzer-sperren", "vhf-gsk", "--pruefen")).isPresent();
        assertThat(ArchivMain.aufrufPruefen("verwaltung", "vorgang", "klaeren", "--mandant", "urinet"))
                .isPresent();
    }
}
