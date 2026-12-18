package ch.urinet.archiv.ki;

import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.inject.Inject;

import static org.assertj.core.api.Assertions.assertThat;

public class MandantenKennzahlenSchritte {
    @Inject
    MeterRegistry registry;

    private double bestaetigt;
    private double korrigiert;

    @Angenommen("die lokale Korrekturquote für «{word}» und Feld «{word}» ist abgelesen")
    public void standMerken(String mandant, String feld) {
        bestaetigt = zaehler("archiv.ki.lokal.feld.bestaetigt", mandant, feld);
        korrigiert = zaehler("archiv.ki.lokal.feld.korrigiert", mandant, feld);
    }

    @Dann("die lokale Korrekturquote für «{word}» und Feld «{word}» bleibt unverändert")
    public void unveraendert(String mandant, String feld) {
        assertThat(zaehler("archiv.ki.lokal.feld.bestaetigt", mandant, feld)).isEqualTo(bestaetigt);
        assertThat(zaehler("archiv.ki.lokal.feld.korrigiert", mandant, feld)).isEqualTo(korrigiert);
    }

    private double zaehler(String name, String mandant, String feld) {
        Counter zaehler = registry.find(name).tags("feld", feld, "mandant", mandant).counter();
        return zaehler == null ? 0 : zaehler.count();
    }
}
