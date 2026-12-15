package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import ch.urinet.archiv.verarbeitung.application.OcrPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OcrMyPdfAdapterFristTest {
    @TempDir
    Path basis;

    @Test
    void kurzeAufruferfristenBleibenBeiVielenSeitenErhalten() throws Exception {
        Instant beginn = Instant.parse("2026-12-12T00:00:00Z");
        Clock uhr = Clock.fixed(beginn, ZoneOffset.UTC);
        var einstellungen = new OcrEinstellungen(Duration.ofMinutes(25), 1, basis, Optional.empty(), "/usr/bin");
        List<Instant> fristen = new ArrayList<>();
        var starter = new Werkzeugstarter(einstellungen, uhr) {
            @Override
            Lauf ausfuehren(Befehl befehl, Path verzeichnis, Instant frist) {
                fristen.add(frist);
                if (befehl.programm().equals("pdftotext")) {
                    try {
                        Files.writeString(verzeichnis.resolve("layout.txt"), "Text");
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                }
                return new Lauf(0, "Pages: 85\n");
            }
        };
        var adapter = new OcrMyPdfAdapter(einstellungen, starter, uhr);
        Path pdf = Files.writeString(basis.resolve("eingabe.pdf"), "synthetisch");

        assertThat(adapter.layoutText(pdf, Duration.ofSeconds(3))).isEqualTo("Text");
        assertThat(fristen).containsOnly(beginn.plusSeconds(3));
        fristen.clear();
        adapter.seitenbilder(pdf, new OcrPort.Render(1, false, 1_000_000, Duration.ofSeconds(5)), seiten -> seiten.size());
        assertThat(fristen).isNotEmpty().containsOnly(beginn.plusSeconds(5));
    }
}
