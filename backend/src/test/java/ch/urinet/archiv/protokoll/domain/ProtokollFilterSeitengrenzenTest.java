package ch.urinet.archiv.protokoll.domain;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ProtokollFilterSeitengrenzenTest {

    @Test
    void versatzBeiGroessterSeiteUndSeitengroesseIstLong() {
        ProtokollFilter filter = filter(Integer.MAX_VALUE, ProtokollFilter.MAX_GROESSE);

        assertThat(filter.versatz()).isEqualTo(214_748_364_700L);
    }

    @Test
    void bereinigterBenutzerMit200ZeichenIstZulaessig() {
        String benutzer = " " + "x".repeat(200) + " ";

        assertThat(filter(0, 1, benutzer).benutzer()).contains("x".repeat(200));
    }

    @Test
    void kleinsteSeitengroesseIstZulaessig() {
        assertThat(filter(0, 1).groesse()).isEqualTo(1);
    }

    @Test
    void groessteSeitengroesseIstZulaessig() {
        assertThat(filter(0, ProtokollFilter.MAX_GROESSE).groesse()).isEqualTo(100);
    }

    private static ProtokollFilter filter(int seite, int groesse) {
        return filter(seite, groesse, null);
    }

    private static ProtokollFilter filter(int seite, int groesse, String benutzer) {
        return new ProtokollFilter(Optional.empty(), Optional.empty(), Optional.ofNullable(benutzer),
                Optional.empty(), Optional.empty(), seite, groesse);
    }
}
