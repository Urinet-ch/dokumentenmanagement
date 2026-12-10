package ch.urinet.archiv;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProbePrueflaufRoutingTest {

    @Test
    void prueflaufWirdAlsKommandoErkanntUndUnvollstaendigerAufrufAbgelehnt() {
        assertThat(ArchivMain.aufrufPruefen("sicherung", "prueflauf", "--mandant", "probe")).isEmpty();
        assertThat(ArchivMain.aufrufPruefen("sicherung", "prueflauf", "--mandant")).isPresent();
    }
}
