package ch.urinet.archiv.benutzer.domain;

import ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class BenutzerFormregelnTeilnamenTest {
    @Test
    void laesstNichtUebergebeneNamenBeiTeilaktualisierungAus() {
        assertThatCode(() -> BenutzerFormregeln.pruefeNamen(null, "Nachname")).doesNotThrowAnyException();
        assertThatCode(() -> BenutzerFormregeln.pruefeNamen("Vorname", null)).doesNotThrowAnyException();
    }

    @Test
    void ordnetUngueltigeTeilnamenDemRichtigenFeldZu() {
        KonfigurationUngueltig vorname = catchThrowableOfType(
                () -> BenutzerFormregeln.pruefeNamen("Vorname\n", "Nachname"),
                KonfigurationUngueltig.class);
        assertBefund(vorname, "vorname", "NAME_UNGUELTIG");

        KonfigurationUngueltig nachname = catchThrowableOfType(
                () -> BenutzerFormregeln.pruefeNamen("Vorname", "Nachname\n"),
                KonfigurationUngueltig.class);
        assertBefund(nachname, "nachname", "NAME_UNGUELTIG");
    }

    @Test
    void prueftEmailAufEinArrobaseUndSteuerzeichen() {
        assertThatCode(() -> BenutzerFormregeln.pruefeEmail("name@example.ch")).doesNotThrowAnyException();

        assertEmailBefund("name.example.ch");
        assertEmailBefund("name@@example.ch");
        assertEmailBefund("name\n@example.ch");
    }

    private static void assertEmailBefund(String email) {
        KonfigurationUngueltig fehler = catchThrowableOfType(
                () -> BenutzerFormregeln.pruefeEmail(email), KonfigurationUngueltig.class);
        assertBefund(fehler, "email", "EMAIL_UNGUELTIG");
    }

    private static void assertBefund(KonfigurationUngueltig fehler, String pfad, String code) {
        assertThat(fehler).isNotNull();
        assertThat(fehler.befunde()).singleElement().satisfies(befund -> {
            assertThat(befund.pfad()).isEqualTo(pfad);
            assertThat(befund.code()).isEqualTo(code);
        });
    }
}
