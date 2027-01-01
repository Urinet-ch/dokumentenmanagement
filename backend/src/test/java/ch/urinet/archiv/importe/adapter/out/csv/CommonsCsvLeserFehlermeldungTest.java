package ch.urinet.archiv.importe.adapter.out.csv;

import ch.urinet.archiv.gemeinsam.adapter.in.rest.AnfragelimitEreignisMelder;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.ProblemAbbildung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.importe.application.CsvLeser;
import ch.urinet.archiv.importe.domain.CsvFormatFehler;
import ch.urinet.archiv.importe.domain.CsvTabelle;
import ch.urinet.archiv.importe.domain.Kopfzeile;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class CommonsCsvLeserFehlermeldungTest {

    @TempDir
    Path ordner;

    @Test
    void parserFehlerNenntPhysischeDateizeileNachMehrzeiligemWertOhneInhalt() throws IOException {
        String text = "Name;Notiz;PLZ\n"
                + "Vorhanden;\"erste Zeile\nzweite Zeile\";6000\n"
                + "\"GEHEIM\"x;Alarm;6460\n";
        Path datei = Files.writeString(ordner.resolve("ungueltig.csv"), text, StandardCharsets.UTF_8);

        Throwable fehler = catchThrowable(() -> new CommonsCsvLeser().lesen(datei, 10_000, new Sammler()));
        assertThat(fehler).isInstanceOf(CsvFormatFehler.class);
        FachFehler csvFehler = (FachFehler) fehler;
        assertThat(csvFehler.code()).isEqualTo(Fehlercode.CSV_UNGUELTIG);
        assertThat(csvFehler.problemDetail()).contains("Dateizeile 4").doesNotContain("GEHEIM", "Alarm");
        try (Response antwort = new ProblemAbbildung(new AnfragelimitEreignisMelder(new SimpleMeterRegistry()))
                .fachFehler(csvFehler)) {
            assertThat(antwort.getStatus()).isEqualTo(422);
            assertThat((String) antwort.getEntity()).contains("\"detail\"", "Dateizeile 4")
                    .doesNotContain("GEHEIM", "Alarm");
        }

        Path offeneDatei = Files.writeString(ordner.resolve("offen.csv"), "Name;Ort\nProbe;\"offen\n",
                StandardCharsets.UTF_8);
        Throwable ohneZeile = catchThrowable(() -> new CommonsCsvLeser().lesen(offeneDatei, 10_000, new Sammler()));
        assertThat(ohneZeile).isInstanceOf(FachFehler.class);
        FachFehler allgemeinerFehler = (FachFehler) ohneZeile;
        assertThat(allgemeinerFehler.code()).isEqualTo(Fehlercode.CSV_UNGUELTIG);
        assertThat(allgemeinerFehler.problemDetail()).isNull();
    }

    private static final class Sammler implements CsvLeser.Empfaenger {

        @Override
        public void kopf(String zeichensatz, char trennzeichen, Kopfzeile kopf) {
        }

        @Override
        public void zeile(CsvTabelle.Zeile zeile) {
        }
    }
}
