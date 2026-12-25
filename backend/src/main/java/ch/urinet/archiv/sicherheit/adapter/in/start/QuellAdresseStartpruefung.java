package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.sicherheit.application.QuellAdresse;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.config.SmallRyeConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.ConfigProvider;

@ApplicationScoped
public class QuellAdresseStartpruefung {

    private static final String MELDUNG =
            "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE muss im Profil prod gesetzt sein";

    void beimStart(@Observes StartupEvent ereignis, QuellAdresse quellAdresse) {
        SmallRyeConfig config = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class);
        boolean prod = config.getProfiles().contains("prod") || LaunchMode.current() == LaunchMode.NORMAL;
        pruefen(prod, quellAdresse);
    }

    static void pruefen(boolean prod, QuellAdresse quellAdresse) {
        if (prod && quellAdresse.ohneNetze()) {
            throw new IllegalStateException(MELDUNG);
        }
    }
}
