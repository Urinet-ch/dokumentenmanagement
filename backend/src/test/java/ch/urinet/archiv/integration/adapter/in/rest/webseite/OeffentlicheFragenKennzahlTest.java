package ch.urinet.archiv.integration.adapter.in.rest.webseite;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.quarkus.runtime.Startup;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OeffentlicheFragenKennzahlTest {

    @Test
    void legtDenZaehlerBeimStartMitNullAn() {
        var registry = new SimpleMeterRegistry();

        new OeffentlicheFragenKennzahl(registry);

        assertThat(OeffentlicheFragenKennzahl.class).hasAnnotation(Startup.class);
        assertThat(registry.get("archiv.oeffentliche.fragen.abgebrochen_oder_gescheitert").counter().count()).isZero();
    }

    @Test
    void zaehltAbbruchOderFehlerEinmalOhneTags() {
        var registry = new SimpleMeterRegistry();
        var kennzahl = new OeffentlicheFragenKennzahl(registry);
        var frage = kennzahl.neueFrage();

        frage.gescheitert();
        frage.abgebrochen();

        var counter = registry.get("archiv.oeffentliche.fragen.abgebrochen_oder_gescheitert").counter();
        assertThat(counter.count()).isEqualTo(1);
        assertThat(counter.getId().getTags()).isEmpty();
    }
}
