package ch.urinet.archiv.ki.adapter.out.langchain4j;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
@Startup
public class OeffentlicherChatKennzahl {

    public OeffentlicherChatKennzahl(MeterRegistry registry) {
        Counter.builder("archiv.oeffentlicher_chat.nutzung_schreibfehler").register(registry);
    }
}
