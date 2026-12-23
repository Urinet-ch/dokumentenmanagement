package ch.urinet.archiv.dokument.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DateitypAuslieferungTest {

    @Test
    void uploadTypenWerdenKanonischAusgegeben() {
        for (Dateityp typ : Dateityp.values()) {
            assertThat(Dateityp.fuerAuslieferung(typ.mime())).isEqualTo(typ.mime());
        }
        assertThat(Dateityp.fuerAuslieferung("IMAGE/HEIC")).isEqualTo("image/heic");
    }

    @Test
    void andereOderUngueltigeTypenWerdenAlsAllgemeineDateiAusgegeben() {
        for (String typ : new String[] {null, "", "text/html", "message/rfc822", "application/pdf; charset=UTF-8",
                "application/pdf\r\n", " application/pdf", "application", "ımage/jpeg"}) {
            assertThat(Dateityp.fuerAuslieferung(typ)).as("Typ: %s", typ).isEqualTo("application/octet-stream");
        }
    }
}
