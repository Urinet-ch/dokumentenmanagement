package ch.urinet.archiv.ablage.adapter.in.start;

import io.quarkus.runtime.StartupEvent;
import io.smallrye.config.SmallRyeConfig;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.interceptor.Interceptor;
import org.eclipse.microprofile.config.ConfigProvider;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;

/** Verhindert, dass das gepackte Mac-Werkzeug einen produktiven Objektspeicher adressiert. */
@ApplicationScoped
public class WerkzeugS3EndpunktPruefung {

    void beimStart(@Observes @Priority(Interceptor.Priority.PLATFORM_BEFORE) StartupEvent ereignis) {
        SmallRyeConfig config = ConfigProvider.getConfig().unwrap(SmallRyeConfig.class);
        pruefe(config.getProfiles(), config.getOptionalValue("archiv.rolle", String.class).orElse(""),
                config.getOptionalValue("quarkus.s3.endpoint-override", String.class).orElse(null));
    }

    static void pruefe(List<String> profile, String rolle, String endpunkt) {
        if (profile.contains("werkzeug") && "kommando".equals(rolle.strip()) && !lokal(endpunkt)) {
            throw new IllegalStateException("Das Mac-Werkzeug verlangt einen expliziten lokalen S3-Endpunkt.");
        }
    }

    private static boolean lokal(String endpunkt) {
        if (endpunkt == null || endpunkt.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(endpunkt.strip());
            return "http".equalsIgnoreCase(uri.getScheme()) && "127.0.0.1".equals(uri.getHost())
                    && uri.getPort() > 0 && uri.getPort() <= 65535
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
