package ch.urinet.archiv.kontakt.domain;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KontaktAngabenTeilAenderungTest {

    @Test
    void neueWerteErsetzenJeweilsNurDasZugehoerigeFeld() {
        KontaktAngaben bisher = new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", "Altstrasse 1", "8000",
                "Zürich", "alt@example.ch", "044 111 22 33", "CHE-123.456.789",
                "CH93 0076 2011 6238 5295 7", "Privat").bereinigt();
        KontaktAngaben aenderung = new KontaktAngaben(KontaktTyp.ORGANISATION, "Neuer Kontakt", "Nina",
                "Neue Gasse 3", "6000", "Luzern", "NEU@example.ch", "041 222 33 44", "CHE-987.654.321",
                "CH56 0483 5012 3456 7800 9", "Kunde");

        KontaktAngaben resultat = bisher.mit(aenderung).bereinigt();

        assertThat(resultat).isEqualTo(new KontaktAngaben(KontaktTyp.ORGANISATION, "Neuer Kontakt", "Nina",
                "Neue Gasse 3", "6000", "Luzern", "neu@example.ch", "041 222 33 44", "CHE987654321",
                "CH5604835012345678009", "Kunde"));
        assertThat(bisher).isEqualTo(new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", "Altstrasse 1",
                "8000", "Zürich", "alt@example.ch", "044 111 22 33", "CHE123456789",
                "CH9300762011623852957", "Privat"));
    }

    @Test
    void nullFelderBleibenErhaltenUndNurGeaenderteFelderWerdenBereinigt() {
        KontaktAngaben bisher = new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", "Altstrasse 1", "8000",
                "Zürich", "alt@example.ch", "044 111 22 33", "CHE-123.456.789",
                "CH93 0076 2011 6238 5295 7", "Privat").bereinigt();
        KontaktAngaben aenderung = new KontaktAngaben(null, null, null, " ", null, " Bern ", "  ",
                "079 123 45 67", null, "CH56 0483 5012 3456 7800 9", null);

        KontaktAngaben resultat = bisher.mit(aenderung).bereinigt();

        assertThat(resultat).isEqualTo(new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", null, "8000",
                "Bern", null, "079 123 45 67", "CHE123456789", "CH5604835012345678009", "Privat"));
        assertThat(bisher).isEqualTo(new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", "Altstrasse 1",
                "8000", "Zürich", "alt@example.ch", "044 111 22 33", "CHE123456789",
                "CH9300762011623852957", "Privat"));
    }

    @Test
    void leererPflichtnameWirdNachTeiländerungAbgelehnt() {
        KontaktAngaben bisher = new KontaktAngaben(KontaktTyp.PERSON, "Meier", "Mia", null, null, null, null, null,
                null, null, null);
        KontaktAngaben aenderung = new KontaktAngaben(null, " \t ", null, null, null, null, null, null, null, null,
                null);

        assertThatThrownBy(() -> bisher.mit(aenderung).bereinigt())
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.PFLICHTFELD_FEHLT));
    }
}
