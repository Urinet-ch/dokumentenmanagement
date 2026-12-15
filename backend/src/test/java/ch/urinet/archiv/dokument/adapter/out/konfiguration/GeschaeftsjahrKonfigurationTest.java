package ch.urinet.archiv.dokument.adapter.out.konfiguration;

import ch.urinet.archiv.dokumentart.domain.Aufbewahrung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class GeschaeftsjahrKonfigurationTest {

    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");

    @Test
    void standardGiltNurFuerUrinet() throws Exception {
        String standard = GeschaeftsjahrKonfiguration.class.getConstructors()[0].getParameters()[0]
                .getAnnotation(ConfigProperty.class).defaultValue();
        var richtlinie = new GeschaeftsjahrKonfiguration(standard);
        assertThat(standard).isEqualTo("urinet");
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("urinet"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("vhf-gsk"))).isFalse();
    }

    @Test
    void produktiveMandantenSindInDerTestKonfigurationGelistet() throws IOException {
        var richtlinie = richtlinieAusTestKonfiguration();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("urinet"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("fabian-aschwanden"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("vhf-gsk"))).isFalse();
    }

    @Test
    void leerzeichenUmMandantenCodesWerdenEntfernt() {
        var richtlinie = new GeschaeftsjahrKonfiguration("urinet, privat-test ");
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("urinet"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("privat-test"))).isTrue();
        assertThat(richtlinie.folgtBelegdatum(new MandantCode("vhf-gsk"))).isFalse();
    }

    @ParameterizedTest(name = "{0}: Eingang {1}, Belegdatum {2} → Geschäftsjahr {3}")
    @MethodSource("jahreswechselFaelle")
    void jahreswechselMitFestemEingangszeitpunkt(String mandant, ZonedDateTime lokalerEingang,
                                                  LocalDate belegdatum, int erwartet) throws IOException {
        Clock uhr = Clock.fixed(lokalerEingang.toInstant(), ZUERICH);
        Instant eingang = Instant.now(uhr);
        int vorgeschlagen = Aufbewahrung.geschaeftsjahrVorschlagen(belegdatum, eingang, MonthDay.of(12, 31));

        assertThat(richtlinieAusTestKonfiguration().geschaeftsjahrFestlegen(
                new MandantCode(mandant), null, vorgeschlagen)).isEqualTo(erwartet);
    }

    @Test
    void gelisteteMandantenIgnorierenDasAngegebeneGeschaeftsjahr() throws IOException {
        var richtlinie = richtlinieAusTestKonfiguration();

        assertThat(richtlinie.geschaeftsjahrFestlegen(new MandantCode("urinet"), 2025, 2027)).isEqualTo(2027);
        assertThat(richtlinie.geschaeftsjahrFestlegen(new MandantCode("fabian-aschwanden"), 2025, 2027))
                .isEqualTo(2027);
        assertThat(richtlinie.geschaeftsjahrFestlegen(new MandantCode("vhf-gsk"), 2025, 2027)).isEqualTo(2025);
    }

    @Test
    void ungueltigeCodesVerhindernDenStart() {
        for (String codes : new String[]{"urinet,Privat", "urinet, PRIVAT-TEST", "urinet,", "urinet, ,privat-test",
                "p-test", "urinet,ein_code"}) {
            assertThatThrownBy(() -> new GeschaeftsjahrKonfiguration(codes))
                    .as(codes)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("archiv.mandant.geschaeftsjahr-folgt-belegdatum");
        }
    }

    private static Stream<Arguments> jahreswechselFaelle() {
        return Stream.of("urinet", "fabian-aschwanden", "vhf-gsk")
                .flatMap(mandant -> Stream.of(
                        arguments(mandant, inZuerich(2026, 12, 31, 23, 59), null, 2026),
                        arguments(mandant, inZuerich(2027, 1, 1, 0, 0), null, 2027),
                        arguments(mandant, inZuerich(2027, 1, 1, 0, 0), LocalDate.of(2026, 12, 31), 2026),
                        arguments(mandant, inZuerich(2025, 1, 1, 0, 0), LocalDate.of(2024, 2, 29), 2024),
                        arguments(mandant, inZuerich(2026, 5, 2, 10, 0), null, 2026)));
    }

    private static ZonedDateTime inZuerich(int jahr, int monat, int tag, int stunde, int minute) {
        return ZonedDateTime.of(jahr, monat, tag, stunde, minute, 0, 0, ZUERICH);
    }

    private static GeschaeftsjahrKonfiguration richtlinieAusTestKonfiguration() throws IOException {
        Properties eigenschaften = new Properties();
        try (InputStream quelle = GeschaeftsjahrKonfigurationTest.class.getResourceAsStream("/application.properties")) {
            if (quelle == null) {
                throw new IOException("application.properties fehlt im Test-Klassenpfad");
            }
            eigenschaften.load(quelle);
        }
        String codes = eigenschaften.getProperty("%test.archiv.mandant.geschaeftsjahr-folgt-belegdatum");
        if (codes == null) {
            throw new IOException("Belegdatum-Konfiguration fehlt im Test-Profil");
        }
        return new GeschaeftsjahrKonfiguration(codes);
    }
}
