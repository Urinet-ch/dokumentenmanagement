package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.verarbeitung.application.SpeicherAlarm;
import ch.urinet.archiv.verarbeitung.application.SpeicherMessung;
import ch.urinet.archiv.verarbeitung.application.SpeicherUeberwachung.Stufe;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScanPlatzWaechterTest {

    @Test
    void alarmiertJeStufeUndMeldetNachRueckgangErneut() throws Exception {
        List<Stufe> meldungen = new ArrayList<>();
        long[] frei = {80};
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(100, 20, 20, alarm(meldungen),
                ignoriert -> frei[0]);

        waechter.pruefen(Path.of("scan"));
        waechter.pruefen(Path.of("scan"));
        frei[0] = 10;
        assertThatThrownBy(() -> waechter.pruefen(Path.of("scan")))
                .isInstanceOf(IOException.class).hasMessageContaining("Mindestgrenze");
        frei[0] = 200;
        waechter.pruefen(Path.of("scan"));
        frei[0] = 80;
        waechter.pruefen(Path.of("scan"));

        assertThat(meldungen).containsExactly(Stufe.WARNUNG, Stufe.KRITISCH, Stufe.WARNUNG);
    }

    @Test
    void unbekannterPlatzWirdFailClosedWeitergegeben() {
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(100, 20, 20, alarm(new ArrayList<>()),
                ignoriert -> { throw new IOException("synthetischer Messfehler"); });

        assertThatThrownBy(() -> waechter.pruefen(Path.of("scan")))
                .isInstanceOf(IOException.class).hasMessage("synthetischer Messfehler");
    }

    @Test
    void startLehntEineHarteSchwelleUnterDerMaximalenDateigroesseAb() {
        assertThatThrownBy(() -> new ScanPlatzWaechter(100, 20, 21, alarm(new ArrayList<>()),
                ignoriert -> Long.MAX_VALUE))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("max-groesse");
    }

    @Test
    void knapperPlatzWirdAlsEigenerRueckstellgrundGemeldet() {
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(100, 20, 20, alarm(new ArrayList<>()),
                ignoriert -> 10);

        assertThatThrownBy(() -> waechter.pruefen(Path.of("scan")))
                .isInstanceOf(ScanPlatzUnterschritten.class);
    }

    private static SpeicherAlarm alarm(List<Stufe> meldungen) {
        return new SpeicherAlarm() {
            @Override
            public boolean speicherKnapp(Stufe stufe, SpeicherMessung messung) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean scanEingangPlatzKnapp(Stufe stufe, long freieBytes) {
                meldungen.add(stufe);
                return true;
            }
        };
    }
}
