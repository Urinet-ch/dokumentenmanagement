package ch.urinet.archiv.dokument.adapter.out.konfiguration;

import ch.urinet.archiv.dokument.application.GeschaeftsjahrRichtlinie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Startup
@ApplicationScoped
public class GeschaeftsjahrKonfiguration implements GeschaeftsjahrRichtlinie {

    private final Set<MandantCode> mandanten;

    public GeschaeftsjahrKonfiguration(
            @ConfigProperty(name = "archiv.mandant.geschaeftsjahr-folgt-belegdatum", defaultValue = "urinet")
            String codes) {
        try {
            mandanten = Arrays.stream(codes.split(",", -1))
                    .map(String::strip)
                    .map(MandantCode::new)
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Ungültiger Mandant-Code in archiv.mandant.geschaeftsjahr-folgt-belegdatum");
        }
    }

    @Override
    public boolean folgtBelegdatum(MandantCode mandant) {
        return mandanten.contains(mandant);
    }
}
