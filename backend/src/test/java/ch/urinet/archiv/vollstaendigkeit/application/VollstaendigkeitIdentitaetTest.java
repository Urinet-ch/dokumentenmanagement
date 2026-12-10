package ch.urinet.archiv.vollstaendigkeit.application;

import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VollstaendigkeitIdentitaetTest {

    private final HmacVollstaendigkeitIdentitaet identitaet = new HmacVollstaendigkeitIdentitaet();
    private static final VollstaendigkeitAuswertung.Gruppe GRUPPE =
            new VollstaendigkeitAuswertung.Gruppe("regel", "art", "synthetische gruppe");
    private static final VollstaendigkeitAuswertung.Schluessel LUECKE =
            new VollstaendigkeitAuswertung.Schluessel("regel", 2026, "art", "synthetische gruppe", "2026-01");

    @Test
    void derselbeMandantenschluesselLiefertStabileKennungen() {
        byte[] ersterSchluessel = geheimnis((byte) 1);
        byte[] zweiterSchluessel = geheimnis((byte) 1);

        assertThat(gruppe(ersterSchluessel)).isEqualTo(gruppe(zweiterSchluessel));
        assertThat(luecke(ersterSchluessel)).isEqualTo(luecke(zweiterSchluessel));
    }

    @Test
    void unterschiedlicheMandantenschluesselErzeugenUnterschiedlicheKennungen() {
        byte[] ersterMandant = geheimnis((byte) 1);
        byte[] zweiterMandant = geheimnis((byte) 2);

        assertThat(gruppe(ersterMandant)).isNotEqualTo(gruppe(zweiterMandant));
        assertThat(luecke(ersterMandant).luecke()).isNotEqualTo(luecke(zweiterMandant).luecke());
    }

    @Test
    void ohneGeheimnisOderMitUngueltigerSchluessellaengeEntstehtKeineKennung() {
        assertThatThrownBy(() -> gruppe(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> gruppe(new byte[31]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void einUnbekannterSchluesselKannDieKennungNichtNachrechnen() {
        byte[] zufaelligesGeheimnis = new byte[32];
        Arrays.fill(zufaelligesGeheimnis, (byte) 1);
        byte[] andererSchluessel = geheimnis((byte) 3);

        assertThat(gruppe(andererSchluessel)).isNotEqualTo(gruppe(zufaelligesGeheimnis));
        assertThat(luecke(andererSchluessel).luecke()).isNotEqualTo(luecke(zufaelligesGeheimnis).luecke());
    }

    private UUID gruppe(byte[] geheimnis) {
        return identitaet.gruppe(geheimnis, GRUPPE.regel(), GRUPPE.art(), GRUPPE.schluessel());
    }

    private VollstaendigkeitBegruendungen.Schluessel luecke(byte[] geheimnis) {
        return identitaet.luecke(geheimnis, LUECKE.regel(), LUECKE.geschaeftsjahr(), LUECKE.art(),
                LUECKE.gruppe(), LUECKE.fehlend());
    }

    private static byte[] geheimnis(byte wert) {
        byte[] geheimnis = new byte[32];
        Arrays.fill(geheimnis, wert);
        return geheimnis;
    }
}
