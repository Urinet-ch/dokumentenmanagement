package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;

/** Prüft beim Worker-Start dieselbe Container- und Volume-Konfiguration, die Werkzeugaufrufe verwenden. */
public final class WerkzeugContainerPruefung {

    private WerkzeugContainerPruefung() {
    }

    public static void pruefen(OcrEinstellungen einstellungen) {
        Path probe = null;
        try {
            probe = Files.createTempDirectory(einstellungen.arbeitsverzeichnis(), "pruefung-");
            Werkzeugstarter.Lauf lauf = new Werkzeugstarter(einstellungen, Clock.systemUTC())
                    .ausfuehren(Befehl.von("python3", "-c",
                            "from pathlib import Path; p=Path('.probe'); p.write_text('ok'); "
                                    + "assert p.read_text() == 'ok'; p.unlink()"),
                            probe, Instant.now().plusSeconds(30));
            if (!lauf.erfolgreich()) {
                throw new IllegalStateException("Isolierter Werkzeug-Container konnte nicht gestartet werden");
            }
        } catch (IOException e) {
            throw new IllegalStateException("Arbeitsverzeichnis für die Containerprüfung ist nicht verfügbar", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Containerprüfung wurde unterbrochen", e);
        } finally {
            if (probe != null) {
                try (var dateien = Files.walk(probe)) {
                    for (Path datei : dateien.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(datei);
                    }
                } catch (IOException e) {
                    throw new IllegalStateException("Temporäres Prüfverzeichnis konnte nicht entfernt werden", e);
                }
            }
        }
    }
}
