package ch.urinet.archiv.ki.domain;

import org.junit.jupiter.api.Test;

import static ch.urinet.archiv.ki.domain.KiProbelauf.FeldAuswertung;
import static org.assertj.core.api.Assertions.assertThat;

class KiProbelaufTest {

    @Test
    void bewertungsquoteZaehltNurUnveraenderteUndKorrigierteFelder() {
        FeldAuswertung auswertung = FeldAuswertung.auswerten("betrag", 18, 2, 4, 0);

        assertThat(auswertung.nenner()).isEqualTo(20);
        assertThat(auswertung.bewertbar()).isTrue();
        assertThat(auswertung.korrekturquote()).isEqualByComparingTo("0.1000");
        assertThat(auswertung.bestanden()).isTrue();
    }

    @Test
    void zuHoheKorrekturquoteOderFehlendeBewertungenVerhindernAbnahme() {
        FeldAuswertung zuVieleKorrekturen = FeldAuswertung.auswerten("betrag", 17, 3, 0, 0);
        FeldAuswertung unvollstaendig = FeldAuswertung.auswerten("betrag", 20, 0, 0, 1);
        FeldAuswertung zuWenigBewertungen = FeldAuswertung.auswerten("betrag", 19, 0, 0, 0);

        assertThat(zuVieleKorrekturen.bestanden()).isFalse();
        assertThat(unvollstaendig.bestanden()).isFalse();
        assertThat(zuWenigBewertungen.bestanden()).isFalse();
        FeldAuswertung ohneBewertungen = FeldAuswertung.auswerten("zusatz.feld", 0, 0, 0, 0);
        assertThat(ohneBewertungen.bewertbar()).isFalse();
        assertThat(ohneBewertungen.bestanden()).isFalse();
    }
}
