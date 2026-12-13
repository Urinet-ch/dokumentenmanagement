package ch.urinet.archiv.sicherheit.adapter.out.kennzahlen;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.time.Clock;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
@Tag("req-10.7")
class MicrometerUnbekannteSchluesselIdMeldungTest {

    @Test
    void zaehltOhneIdTagUndDrosseltLogMitGekuerzterQuelle() throws Exception {
        var registry = new SimpleMeterRegistry();
        var melder = new MicrometerUnbekannteSchluesselIdMeldung(registry, Clock.systemUTC());
        String quelle = InetAddress.getLoopbackAddress().getHostAddress();
        String praefix = IpAdresse.aus(quelle).orElseThrow().gekuerzt().text();

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            melder.abgelehnt(Optional.of(quelle));
            melder.abgelehnt(Optional.of(quelle));
            String meldungen = log.eintraege().stream()
                    .filter(eintrag -> eintrag.getLoggerName()
                            .equals(MicrometerUnbekannteSchluesselIdMeldung.class.getName()))
                    .map(log::nachricht).reduce("", (links, rechts) -> links + rechts);

            assertThat(meldungen).contains("quelle=" + praefix).doesNotContain(quelle);
            assertThat(log.eintraege()).filteredOn(
                    eintrag -> eintrag.getLoggerName().equals(MicrometerUnbekannteSchluesselIdMeldung.class.getName()))
                    .hasSize(1);
        }

        var zaehler = registry.get(MicrometerUnbekannteSchluesselIdMeldung.METRIK).counter();
        assertThat(zaehler.count()).isEqualTo(2);
        assertThat(zaehler.getId().getTags()).isEmpty();
    }
}
