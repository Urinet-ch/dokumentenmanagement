package ch.urinet.archiv.ki.domain;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static ch.urinet.archiv.ki.domain.VorschlagNachbearbeitungTest.FREMDER_KOPF;
import static ch.urinet.archiv.ki.domain.VorschlagNachbearbeitungTest.bearbeite;
import static ch.urinet.archiv.ki.domain.VorschlagNachbearbeitungTest.mitBetrag;

class Mf45NachweisTest {
    @Test
    @Tag("spec-14")
    @Tag("req-1.3")
    void ungueltigeReferenzBehaeltBetragUndSetztSicherheitenHerab() {
        String[] zeilen = QrDatenTest.payload("250.50").split("\n", -1);
        zeilen[27] = "QRR";
        zeilen[28] = "210000000003139471430009018";
        QrDaten qr = QrDaten.parse(String.join("\n", zeilen)).orElseThrow();
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("99.00"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(qr.gueltig()).isFalse();
        assertThat(v.betrag()).isEqualByComparingTo("99.00");
        assertThat(v.sicherheit()).containsEntry(Feld.BETRAG, BigDecimal.ZERO)
                .containsEntry(Feld.QR_REFERENZ, BigDecimal.ZERO);
        assertThat(v.qrCode()).isNull();
        assertThat(v.herkunft()).doesNotContainKeys("betrag", "qrReferenz");
    }

    @Test
    @Tag("spec-14")
    @Tag("req-1.3")
    void ungueltigerBetragBehaeltModellwertUndKeineQrWerte() {
        QrDaten qr = QrDaten.parse(QrDatenTest.gueltigerPayload("1e3")).orElseThrow();
        Vorschlag v = bearbeite(mitBetrag("LIEFERANTENBELEG", null, new BigDecimal("99.00"), null, null),
                Optional.of(qr), FREMDER_KOPF);

        assertThat(qr.gueltig()).isFalse();
        assertThat(v.betrag()).isEqualByComparingTo("99.00");
        assertThat(v.sicherheit().get(Feld.BETRAG)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(v.qrCode()).isNull();
        assertThat(v.herkunft()).doesNotContainKey("betrag");
    }
}
