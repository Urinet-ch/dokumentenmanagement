package ch.urinet.archiv;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArchivMainDatenbankKommandoTest {

    @Test
    void migrationCommandWirdVorDemStartGeprueft() {
        assertThat(ArchivMain.aufrufPruefen("datenbank", "migrieren")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("datenbank")).contains("Aufruf: archiv datenbank migrieren");
    }
}
