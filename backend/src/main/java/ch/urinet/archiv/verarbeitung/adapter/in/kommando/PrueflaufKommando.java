package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Direkter Prüflauf ohne Worker, ausschliesslich für die Restore-Probe. */
@ApplicationScoped
public class PrueflaufKommando {

    public static final String AUFRUF = "Aufruf: archiv sicherung prueflauf --mandant <code>";

    private final PrueflaufHandler prueflauf;
    private final MandantKontext kontext;
    private final MandantRegister register;
    private final ObjectMapper json;
    private final Stufe stufe;

    public PrueflaufKommando(PrueflaufHandler prueflauf, MandantKontext kontext, MandantRegister register,
                                 ObjectMapper json, @ConfigProperty(name = "archiv.stufe") Optional<String> stufe) {
        this.prueflauf = prueflauf;
        this.kontext = kontext;
        this.register = register;
        this.json = json;
        this.stufe = Stufe.aus(stufe);
    }

    public static Optional<MandantCode> lesen(List<String> argumente) {
        if (argumente.size() != 3 || !argumente.getFirst().equals("prueflauf")
                || !argumente.get(1).equals("--mandant")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new MandantCode(argumente.get(2)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<MandantCode> mandant = lesen(argumente);
        if (mandant.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (stufe != Stufe.P) {
            fehler.println("Der Prüflauf ist nur in Stufe P zulässig.");
            return 3;
        }
        try {
            if (register.aktive().stream().noneMatch(m -> m.code().equals(mandant.get()))) {
                fehler.println("Unbekannter oder inaktiver Mandant.");
                return 3;
            }
            PrueflaufHandler.ErgebnisProbe ergebnis = kontext.mit(mandant.get(), () -> {
                try {
                    return prueflauf.probe(mandant.get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Prüflauf unterbrochen", e);
                }
            });
            aus.println(json.writeValueAsString(Map.of("laufId", ergebnis.laufId(), "zaehler", ergebnis.zaehler())));
            if (aus.checkError()) {
                fehler.println("Prüflaufstatus nicht schreibbar.");
                return 3;
            }
            if (ergebnis.prueffehler()) {
                return 3;
            }
            return ergebnis.zaehler().abweichungen() == 0 ? 0 : 1;
        } catch (JsonProcessingException | RuntimeException e) {
            fehler.println("Prüflauf fehlgeschlagen.");
            return 3;
        }
    }
}
