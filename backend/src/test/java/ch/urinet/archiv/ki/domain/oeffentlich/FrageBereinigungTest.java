package ch.urinet.archiv.ki.domain.oeffentlich;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Spec 03, Req 6.5: Was von einer Frage gespeichert wird, enthält keine erkennbaren Personenangaben. */
class FrageBereinigungTest {

    @Test
    void entferntEmailTelefonUndLangeZifferfolgen() {
        String frage = FrageBereinigung.bereinigen("Schreiben Sie an max.muster@example.invalid oder rufen Sie "
                + "079 123 45 67 an, IBAN CH93 0076 2011 6238 5295 7, AHV 756.1234.5678.97, Karte 4111-1111-1111-1111.");
        assertThat(frage).doesNotContain("max.muster", "079", "CH93", "0076", "756.1234", "4111")
                .contains("Schreiben Sie an", "[entfernt]");
    }

    @Test
    void entferntWebAdressenUndIpAdressen() {
        assertThat(FrageBereinigung.bereinigen("Siehe https://beispiel.invalid/pfad?x=1 und www.beispiel.invalid von 192.0.2.77"))
                .doesNotContain("beispiel.invalid", "192.0.2.77");
    }

    @Test
    void entferntIpv6AberKeineUhrzeitenAktenzeichenOderVerhaeltnisse() {
        assertThat(FrageBereinigung.bereinigen(
                "Adressen ::1, 2001:db8::1 und 2001:0db8:85a3:0000:0000:8a2e:0370:7334"))
                .doesNotContain("::1", "2001:db8::1", "2001:0db8:85a3");
        assertThat(FrageBereinigung.bereinigen("Zeit 12:34, Aktenzeichen 12:34 und Verhältnis 3:2"))
                .isEqualTo("Zeit 12:34, Aktenzeichen 12:34 und Verhältnis 3:2");
    }

    @Test
    void ipV6MusterBleibtBeiUeberlangenEingabenBegrenzt() {
        String lang = ":".repeat(100_000) + "a";
        assertThat(FrageBereinigung.bereinigen(lang)).isEqualTo(lang.substring(0, FrageBereinigung.MAX_ZEICHEN));
    }

    @Test
    void laesstFachlichesStehen() {
        assertThat(FrageBereinigung.bereinigen("Was steht in Bulletin 3/2071 zur Seilbahnrevision im Jahr 2071?"))
                .isEqualTo("Was steht in Bulletin 3/2071 zur Seilbahnrevision im Jahr 2071?");
    }

    @Test
    void entferntSteuerzeichenUndKuerztAufDieGrenze() {
        assertThat(FrageBereinigung.bereinigen("a\u0000b\n\nc‮d")).isEqualTo("a b c d");
        String lang = FrageBereinigung.bereinigen("x".repeat(2_000));
        assertThat(lang.codePointCount(0, lang.length())).isEqualTo(FrageBereinigung.MAX_ZEICHEN);
    }
}
