package ch.urinet.archiv.kontakt.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KontaktAngabenSonderfaelleTest {

    @Test
    void firmenschreibweisenErgebenDenselbenVergleichsnamen() {
        KontaktAngaben erster = new KontaktAngaben(KontaktTyp.ORGANISATION, "Föhren & Partner AG", null, null,
                null, null, null, null, null, null, null).bereinigt();
        KontaktAngaben zweiter = new KontaktAngaben(KontaktTyp.ORGANISATION, "FOEHREN und PARTNER GmbH", null, null,
                null, null, null, null, null, null, null).bereinigt();

        assertThat(erster.nameNormalisiert()).isEqualTo("foehren und partner")
                .isEqualTo(zweiter.nameNormalisiert());
    }

    @Test
    void uidUndIbanWerdenWieBeimPartnerabgleichNormalisiert() {
        KontaktAngaben kontakt = new KontaktAngaben(KontaktTyp.ORGANISATION, "Probe GmbH", null, null, null, null,
                null, null, " che-123.456.789 ", " de12 3456 7890 1234 5678 90 ", null).bereinigt();
        PartnerAngaben partner = new PartnerAngaben("", "", "CHE 123 456 789", "DE12345678901234567890");

        assertThat(kontakt.uid()).isEqualTo(partner.uidNormalisiert()).isEqualTo("CHE123456789");
        assertThat(kontakt.iban()).isEqualTo(partner.ibanNormalisiert()).isEqualTo("DE12345678901234567890");
    }

    @Test
    void auslaendischeAdresseUndSonderzeichennameBleibenErhalten() {
        KontaktAngaben kontakt = new KontaktAngaben(KontaktTyp.ORGANISATION, " !? ", null, " Testweg 1 ",
                "D-12345", " Beispielstadt ", null, null, null, null, null).bereinigt();

        assertThat(kontakt.name()).isEqualTo("!?");
        assertThat(kontakt.nameNormalisiert()).isEmpty();
        assertThat(kontakt.strasse()).isEqualTo("Testweg 1");
        assertThat(kontakt.plz()).isEqualTo("D-12345");
        assertThat(kontakt.ort()).isEqualTo("Beispielstadt");
    }

    @Test
    void auslaendischePlzBleibtBisAufRandLeerraumUnveraendert() {
        KontaktAngaben kontakt = new KontaktAngaben(KontaktTyp.ORGANISATION, "Probe GmbH", null, null,
                "\u00A0SW1A 1AA\u202F", null, null, null, null, null, null).bereinigt();

        assertThat(kontakt.plz()).isEqualTo("SW1A 1AA");
    }
}
