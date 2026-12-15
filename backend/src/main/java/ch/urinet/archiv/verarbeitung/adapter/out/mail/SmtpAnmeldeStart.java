package ch.urinet.archiv.verarbeitung.adapter.out.mail;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

@ApplicationScoped
class SmtpAnmeldeStart {
    private final SmtpAnmeldeTakt takt;

    SmtpAnmeldeStart(SmtpAnmeldeTakt takt) {
        this.takt = takt;
    }

    void beimStart(@Observes StartupEvent ereignis) {
        takt.starten();
    }
}
