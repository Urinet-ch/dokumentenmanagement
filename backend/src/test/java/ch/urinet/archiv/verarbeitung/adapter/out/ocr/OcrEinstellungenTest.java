package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.gemeinsam.ProdZeitgrenzen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OcrEinstellungenTest {

    @Test
    void zeitbudgetMussUnterDerZeitgrenzeDesAuftragstypsLiegen() {
        assertThatCode(() -> OcrEinstellungen.pruefeZeitgrenze(Duration.ofMinutes(8), Duration.ofMinutes(10)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> OcrEinstellungen.pruefeZeitgrenze(Duration.ofMinutes(10), Duration.ofMinutes(10)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("archiv.ocr.zeitgrenze");
    }

    @Test
    void zeitbudgetWirdMitZehnSekundenJeSeiteUndHoechstens25MinutenBerechnet() {
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(25), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "/usr/bin");

        assertThat(einstellungen.zeitgrenzeFuerSeiten(1)).isEqualTo(Duration.ofSeconds(130));
        assertThat(einstellungen.zeitgrenzeFuerSeiten(85)).isEqualTo(Duration.ofSeconds(970));
        assertThat(einstellungen.zeitgrenzeFuerSeiten(500)).isEqualTo(Duration.ofMinutes(25));
        var kurz = new OcrEinstellungen(Duration.ofMillis(500), 1, Path.of("/tmp/archiv-ocr"),
                Optional.empty(), "/usr/bin");
        assertThat(kurz.zeitgrenzeFuerSeiten(1)).isEqualTo(Duration.ofMillis(500));
        assertThatThrownBy(() -> einstellungen.zeitgrenzeFuerSeiten(0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ressourcengrenzenMuessenPositivSein() {
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, 0, 1, 1,
                Path.of("/tmp/archiv-ocr"), Optional.empty(), "/usr/bin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("max-speicher-bytes");
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, 1, 0, 1,
                Path.of("/tmp/archiv-ocr"), Optional.empty(), "/usr/bin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("max-pixel");
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, 1, 1, 0,
                Path.of("/tmp/archiv-ocr"), Optional.empty(), "/usr/bin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("max-seiten");
    }

    /**
     * {@code archiv.ocr.zeitgrenze} nutzt nur {@code VERARBEITEN} ({@code KI_VORSCHLAG} gibt sein Restbudget mit);
     * {@code quarkus.s3.api-call-timeout} gilt für jeden Auftragstyp, darum gegen die kürzeste Auftragszeitgrenze
     * (Review PR #266, S1).
     */
    @Test
    void produktiveOcrUndS3ZeitgrenzenLiegenUnterDenAuftragszeitgrenzen() throws IOException {
        ProdZeitgrenzen grenzen = ProdZeitgrenzen.laden();
        Map.Entry<String, Duration> kuerzeste = grenzen.kuerzesteAuftragszeitgrenze();

        assertThat(grenzen.dauer("archiv.ocr.zeitgrenze")).isLessThan(grenzen.auftraege().get("VERARBEITEN"));
        assertThat(grenzen.dauer("quarkus.s3.api-call-timeout")).as(kuerzeste.getKey())
                .isLessThan(kuerzeste.getValue());
    }

    @Test
    void ausgeschopfteOcrFristLaesstFuenfMinutenFuerVerarbeiten() throws IOException {
        ProdZeitgrenzen grenzen = ProdZeitgrenzen.laden();

        assertThat(grenzen.dauer("archiv.ocr.zeitgrenze")).isEqualTo(Duration.ofMinutes(25));
        assertThat(grenzen.auftraege().get("VERARBEITEN").minus(grenzen.dauer("archiv.ocr.zeitgrenze")))
                .isEqualTo(Duration.ofMinutes(5));
    }

    /** Das Arbeitsverzeichnis darf keine Steuerzeichen oder Pfadseparatoren enthalten. */
    @ParameterizedTest
    @ValueSource(strings = {"/tmp/mit leerzeichen", "/tmp/a:b", "/tmp/a,b", "/tmp/a;b", "/tmp/$x"})
    void arbeitsverzeichnisNurMitSicherenZeichen(String pfad) {
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, Path.of(pfad), Optional.empty(),
                "/usr/bin")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void werkzeugDienstMussEineInterneHttpAdresseSein() {
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, Path.of("/tmp/archiv-ocr"),
                Optional.of(URI.create("https://werkzeuge:8090")), "/usr/bin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("werkzeug-dienst");
        assertThatThrownBy(() -> new OcrEinstellungen(Duration.ofMinutes(1), 1, Path.of("/tmp/archiv-ocr"),
                Optional.of(URI.create("http://user@werkzeuge:8090")), "/usr/bin"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("werkzeug-dienst");
    }
}
