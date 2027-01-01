package ch.urinet.archiv.steuer.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMarkierungTest {

    private static final UUID DOKUMENT = UUID.randomUUID();
    private static final SteuerKategorie KATEGORIE =
            new SteuerKategorie("PRIVAT_A", "Privat A", SteuerBereich.PRIVAT, "v1");
    private static final Instant ZEIT = Instant.parse("2026-01-02T03:04:05Z");

    @Test
    void manuelleErfassungBeginntUnbestaetigtUndBetragBleibtPraezise() {
        SteuerMarkierung markierung = neu(SteuerBetragQuelle.MANUELL, false, "Abgrenzung");

        assertThat(markierung.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(markierung.betrag()).isEqualByComparingTo("1234.50");
        assertThat(markierung.version()).isEqualTo(1);
        assertThat(markierung.zaehltAlsBestaetigt(true)).isFalse();
    }

    @Test
    void manuelleBetraegeUndTeilbetraegeErfordernEineBegruendung() {
        assertThatThrownBy(() -> neu(SteuerBetragQuelle.MANUELL, false, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> neu(SteuerBetragQuelle.DOKUMENT, true, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void numerischePraezisionEntsprichtNumericZwölfZwei() {
        assertThatThrownBy(() -> new SteuerMarkierung(UUID.randomUUID(), DOKUMENT, 1, 2026, KATEGORIE,
                SteuerMarkierungStatus.VORGESCHLAGEN, null, new BigDecimal("1.001"), "CHF",
                SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SteuerMarkierung(UUID.randomUUID(), DOKUMENT, 1, 2026, KATEGORIE,
                SteuerMarkierungStatus.VORGESCHLAGEN, null, new BigDecimal("10000000000.00"), "CHF",
                SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void extremeExponentenWerdenOhneSkalierungAbgewiesen() {
        for (String betrag : new String[]{"1e999999999", "1e-999999999"}) {
            assertThatThrownBy(() -> new SteuerMarkierung(UUID.randomUUID(), DOKUMENT, 1, 2026, KATEGORIE,
                    SteuerMarkierungStatus.VORGESCHLAGEN, null, new BigDecimal(betrag), "CHF",
                    SteuerBetragQuelle.DOKUMENT, false, null, "inhaber", ZEIT))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void steuerjahrUndVersionHabenGueltigeInklusiveGrenzen() {
        assertThatCode(() -> markierung(1, 1, new BigDecimal("1.00"), "inhaber")).doesNotThrowAnyException();
        assertThatCode(() -> markierung(1, 9999, new BigDecimal("1.00"), "inhaber")).doesNotThrowAnyException();
        assertThatThrownBy(() -> markierung(1, 0, new BigDecimal("1.00"), "inhaber"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> markierung(1, 10000, new BigDecimal("1.00"), "inhaber"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> markierung(0, 2026, new BigDecimal("1.00"), "inhaber"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void betragMitGenauZweiDezimalstellenUndKleinenCentwertenIstZulaessig() {
        assertThat(markierung(1, 2026, new BigDecimal("0.01"), "inhaber").betrag())
                .isEqualByComparingTo("0.01");
    }

    @Test
    void rappenNullUndNegativeBetraegeBleibenPraezise() {
        assertThat(markierung(1, 2026, new BigDecimal("0.05"), "inhaber").betrag())
                .isEqualByComparingTo("0.05");
        assertThat(markierung(1, 2026, new BigDecimal("0.00"), "inhaber").betrag())
                .isEqualByComparingTo("0.00");
        assertThat(markierung(1, 2026, new BigDecimal("-12.34"), "inhaber").betrag())
                .isEqualByComparingTo("-12.34");
    }

    @Test
    void benutzerkennungDarfNichtNurAusLeerzeichenBestehen() {
        assertThatThrownBy(() -> markierung(1, 2026, new BigDecimal("1.00"), " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aenderungEinerBestaetigtenMarkierungErzeugtNeuenVorschlag() {
        SteuerMarkierung bestaetigt = neu(SteuerBetragQuelle.DOKUMENT, false, null)
                .statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1));

        SteuerMarkierung geaendert = bestaetigt.aendern(2026, KATEGORIE, new BigDecimal("1200.00"), "CHF",
                SteuerBetragQuelle.MANUELL, false, "Korrektur", "inhaber", ZEIT.plusSeconds(2));

        assertThat(geaendert.status()).isEqualTo(SteuerMarkierungStatus.VORGESCHLAGEN);
        assertThat(geaendert.statusVorher()).isEqualTo(SteuerMarkierungStatus.BESTAETIGT);
        assertThat(geaendert.version()).isEqualTo(3);
        assertThat(geaendert.zaehltAlsBestaetigt(true)).isFalse();
        assertThat(bestaetigt.zaehltAlsBestaetigt(false)).isFalse();
    }

    @Test
    void nurEinVorschlagKannBestaetigtUndAbgelehntWirdNichtWiederGeoeffnet() {
        SteuerMarkierung abgelehnt = neu(SteuerBetragQuelle.DOKUMENT, false, null)
                .statusSetzen(SteuerMarkierungStatus.ABGELEHNT, "inhaber", ZEIT.plusSeconds(1));

        assertThatThrownBy(() -> abgelehnt.statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber",
                ZEIT.plusSeconds(2))).isInstanceOf(IllegalArgumentException.class);
        assertThat(abgelehnt.zaehltAlsBestaetigt(true)).isFalse();
        assertThat(neu(SteuerBetragQuelle.DOKUMENT, false, null)
                .statusSetzen(SteuerMarkierungStatus.BESTAETIGT, "inhaber", ZEIT.plusSeconds(1))
                .zaehltAlsBestaetigt(true)).isTrue();
    }

    private SteuerMarkierung neu(SteuerBetragQuelle quelle, boolean teilbetrag, String begruendung) {
        return SteuerMarkierung.neu(UUID.randomUUID(), DOKUMENT, 2026, KATEGORIE, new BigDecimal("1234.50"),
                "CHF", quelle, teilbetrag, begruendung, "inhaber", ZEIT);
    }

    private SteuerMarkierung markierung(int version, int jahr, BigDecimal betrag, String benutzer) {
        return new SteuerMarkierung(UUID.randomUUID(), DOKUMENT, version, jahr, KATEGORIE,
                SteuerMarkierungStatus.VORGESCHLAGEN, null, betrag, "CHF", SteuerBetragQuelle.DOKUMENT,
                false, null, benutzer, ZEIT);
    }
}
