package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.verarbeitung.application.SpeicherAlarm;
import ch.urinet.archiv.verarbeitung.application.SpeicherMessung;
import ch.urinet.archiv.verarbeitung.application.SpeicherUeberwachung.Stufe;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScanPlatzWaechterGrenzenTest {
    @Test
    void warnschwelleIstExklusiv() throws Exception {
        List<Stufe> meldungen = new ArrayList<>();
        long[] frei = {40};
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(40, 20, 20, alarm(meldungen),
                ignoriert -> frei[0]);

        waechter.pruefen(Path.of("synthetischer-eingang"));
        assertThat(meldungen).isEmpty();

        frei[0] = 39;
        waechter.pruefen(Path.of("synthetischer-eingang"));
        assertThat(meldungen).containsExactly(Stufe.WARNUNG);
    }

    @Test
    void hartschwelleIstWarnstufeUndDarunterWirdAbgebrochen() throws Exception {
        List<Stufe> meldungen = new ArrayList<>();
        long[] frei = {20};
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(40, 20, 20, alarm(meldungen),
                ignoriert -> frei[0]);

        waechter.pruefen(Path.of("synthetischer-eingang"));
        assertThat(meldungen).containsExactly(Stufe.WARNUNG);

        frei[0] = 19;
        assertThatThrownBy(() -> waechter.pruefen(Path.of("synthetischer-eingang")))
                .isInstanceOf(ScanPlatzUnterschritten.class);
        assertThat(meldungen).containsExactly(Stufe.WARNUNG, Stufe.KRITISCH);
    }

    @Test
    void versuchtAlarmNachFehlgeschlagenemVersandErneut() throws Exception {
        AtomicInteger versuche = new AtomicInteger();
        List<Stufe> meldungen = new ArrayList<>();
        SpeicherAlarm alarm = new SpeicherAlarm() {
            @Override
            public boolean speicherKnapp(Stufe stufe, SpeicherMessung messung) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean scanEingangPlatzKnapp(Stufe stufe, long freieBytes) {
                meldungen.add(stufe);
                return versuche.incrementAndGet() > 1;
            }
        };
        ScanPlatzWaechter waechter = new ScanPlatzWaechter(40, 20, 20, alarm, ignoriert -> 39);

        waechter.pruefen(Path.of("synthetischer-eingang"));
        waechter.pruefen(Path.of("synthetischer-eingang"));
        waechter.pruefen(Path.of("synthetischer-eingang"));

        assertThat(meldungen).containsExactly(Stufe.WARNUNG, Stufe.WARNUNG);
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
