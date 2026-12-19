package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.ablage.domain.Stufe;
import ch.urinet.archiv.gemeinsam.domain.Ursachen;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.PrueflaufHandler;
import ch.urinet.archiv.verarbeitung.application.PrueflaufManuell;
import ch.urinet.archiv.verarbeitung.application.PrueflaufProbe;
import ch.urinet.archiv.verarbeitung.application.PrueflaufSperre;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.PrintStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Direkter Prüflauf ohne Worker für einen ausdrücklich angegebenen Mandanten. */
@ApplicationScoped
public class PrueflaufKommando {

    public static final String AUFRUF = "Aufruf: archiv sicherung prueflauf --mandant <code>";
    private static final Logger LOG = Logger.getLogger(PrueflaufKommando.class);

    private final PrueflaufProbe prueflauf;
    private final PrueflaufManuell manuell;
    private final MandantRegister register;
    private final ObjectMapper json;
    private final Stufe stufe;

    public PrueflaufKommando(PrueflaufProbe prueflauf, PrueflaufManuell manuell, MandantRegister register,
                             ObjectMapper json, @ConfigProperty(name = "archiv.stufe") Optional<String> stufe) {
        this.prueflauf = prueflauf;
        this.manuell = manuell;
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
        try {
            if (register.aktive().stream().noneMatch(m -> m.code().equals(mandant.get()))) {
                fehler.println("Unbekannter oder inaktiver Mandant.");
                return 3;
            }
            PrueflaufHandler.ErgebnisProbe ergebnis = stufe == Stufe.P
                    ? prueflauf.ausfuehren(mandant.get()) : manuell.ausfuehren(mandant.get());
            aus.println(json.writeValueAsString(Map.of("laufId", ergebnis.laufId(), "zaehler", ergebnis.zaehler())));
            if (aus.checkError()) {
                fehler.println("Prüflaufstatus nicht schreibbar.");
                return 3;
            }
            if (ergebnis.prueffehler()) {
                if (stufe != Stufe.P) {
                    fehler.println("Nicht alle Prüfungen waren möglich. Bericht anhand der Lauf-ID klären.");
                }
                return 3;
            }
            return ergebnis.zaehler().abweichungen() == 0 ? 0 : 1;
        } catch (PrueflaufSperre.Belegt e) {
            fehler.println(e.getMessage());
            return 3;
        } catch (JsonProcessingException | RuntimeException e) {
            LOG.errorf("Prüflauf nicht abgeschlossen (ursache=%s)", Ursachen.kette(e));
            fehler.println("Prüflauf fehlgeschlagen. Betriebsprotokoll prüfen und erneut versuchen.");
            return 3;
        }
    }
}
