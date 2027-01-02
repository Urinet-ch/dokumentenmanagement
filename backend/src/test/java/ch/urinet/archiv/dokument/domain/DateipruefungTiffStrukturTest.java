package ch.urinet.archiv.dokument.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class DateipruefungTiffStrukturTest {

    @ParameterizedTest
    @EnumSource(ByteReihenfolge.class)
    void erstesIfdVorByteAchtIstUngueltig(ByteReihenfolge reihenfolge) {
        assertThat(lesbar(reihenfolge, 7, 26)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(ByteReihenfolge.class)
    void erstesIfdAmErlaubtenAnfangIstGueltig(ByteReihenfolge reihenfolge) {
        assertThat(lesbar(reihenfolge, 8, 64)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(ByteReihenfolge.class)
    void erstesIfdBisGenauZumDateiendeIstGueltig(ByteReihenfolge reihenfolge) {
        assertThat(lesbar(reihenfolge, 8, 26)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(ByteReihenfolge.class)
    void erstesIfdMitEinemFehlendenByteIstUngueltig(ByteReihenfolge reihenfolge) {
        assertThat(lesbar(reihenfolge, 8, 25)).isFalse();
    }

    @ParameterizedTest
    @EnumSource(ByteReihenfolge.class)
    void grosserUnsignedOffsetKannBisZumDateiendeReichen(ByteReihenfolge reihenfolge) {
        assertThat(lesbar(reihenfolge, 0xFFFF_FFFFL, 0x1_0000_0011L)).isTrue();
    }

    private static boolean lesbar(ByteReihenfolge reihenfolge, long ifdOffset, long groesse) {
        int kopfLaenge = (int) Math.min(Dateipruefung.KOPF, groesse);
        byte[] kopf = new byte[kopfLaenge];
        switch (reihenfolge) {
            case LITTLE_ENDIAN -> {
                kopf[0] = 'I';
                kopf[1] = 'I';
                kopf[2] = 42;
                kopf[3] = 0;
            }
            case BIG_ENDIAN -> {
                kopf[0] = 'M';
                kopf[1] = 'M';
                kopf[2] = 0;
                kopf[3] = 42;
            }
        }
        for (int i = 0; i < 4; i++) {
            int verschiebung = reihenfolge == ByteReihenfolge.LITTLE_ENDIAN ? i * 8 : (3 - i) * 8;
            kopf[4 + i] = (byte) (ifdOffset >>> verschiebung);
        }
        return Dateipruefung.lesbar(Dateityp.TIFF, kopf, new byte[0], groesse);
    }

    private enum ByteReihenfolge {
        LITTLE_ENDIAN,
        BIG_ENDIAN
    }
}
