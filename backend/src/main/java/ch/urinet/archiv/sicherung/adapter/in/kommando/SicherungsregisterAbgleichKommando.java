package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Ergebnis;
import ch.urinet.archiv.sicherung.application.SicherungsregisterAbgleich.Status;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Vergleicht einen Sicherungslauf mit lokal bereitgestellten, unabhängig bestätigten Nachweisen. */
@ApplicationScoped
public class SicherungsregisterAbgleichKommando {

    public static final String AUFRUF =
            "Aufruf: archiv sicherung register-abgleichen <pruefordner> <lauf-id> <spaeterer-lauf-id>";

    private final SicherungsregisterAbgleichDateien dateien;
    private final ObjectMapper json;
    private final Optional<String> stufe;
    private final boolean isoliert;

    public SicherungsregisterAbgleichKommando(SicherungsregisterAbgleichDateien dateien, ObjectMapper json,
                                              @ConfigProperty(name = "archiv.stufe") Optional<String> stufe,
                                              @ConfigProperty(name = "archiv.sicherung.registerabgleich.isoliert",
                                                      defaultValue = "false") boolean isoliert) {
        this.dateien = dateien;
        this.json = json;
        this.stufe = stufe;
        this.isoliert = isoliert;
    }

    public record Aufruf(Path verzeichnis, String lauf, String prueflauf) {
    }

    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() != 4 || !argumente.getFirst().equals("register-abgleichen")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Aufruf(Path.of(argumente.get(1)), argumente.get(2), argumente.get(3)));
        } catch (InvalidPathException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (!isoliert || stufe.filter("P"::equals).isEmpty()) {
            return ausgeben(aus, fehler, antwort(Status.PRUEFUMGEBUNG_NICHT_ISOLIERT, 0, 0, 0, 0, 0,
                    Optional.empty()));
        }
        try {
            var eingaben = dateien.lesen(aufruf.get().verzeichnis(), aufruf.get().lauf(), aufruf.get().prueflauf());
            Ergebnis ergebnis = SicherungsregisterAbgleich.vergleichen(new java.io.StringReader(eingaben.index()),
                    eingaben.chiffrate(), eingaben.register(), eingaben.manifeste());
            Optional<Map<String, Object>> stopp = ergebnis.stopp().map(s -> {
                Map<String, Object> stelle = new LinkedHashMap<>();
                stelle.put("art", s.art().code());
                s.mandant().ifPresent(m -> stelle.put("mandant", m.wert()));
                s.position().ifPresent(p -> stelle.put("position", p));
                return stelle;
            });
            return ausgeben(aus, fehler, antwort(ergebnis.status(), eingaben.laeufe(),
                    eingaben.chiffrateAnzahl(), eingaben.registerAnzahl(), eingaben.manifesteAnzahl(),
                    ergebnis.geprueft(), stopp));
        } catch (SicherungsregisterAbgleichDateien.Fehler e) {
            return ausgeben(aus, fehler, antwort(e.status(), 0, 0, 0, 0, 0, stopp(e.stopp())));
        } catch (IOException | RuntimeException e) {
            fehler.println("Technischer Fehler: " + e.getClass().getSimpleName());
            return ausgeben(aus, fehler, antwort(Status.TECHNISCHER_FEHLER, 0, 0, 0, 0, 0,
                    Optional.empty()));
        }
    }

    private int ausgeben(PrintStream aus, PrintStream fehler, Map<String, Object> ergebnis) {
        try {
            aus.println(json.writeValueAsString(ergebnis));
            if (aus.checkError()) {
                fehler.println("Prüfergebnis konnte nicht ausgegeben werden.");
                return 3;
            }
            return Status.valueOf((String) ergebnis.get("status")).exitCode();
        } catch (JsonProcessingException e) {
            fehler.println("Prüfergebnis konnte nicht erzeugt werden.");
            return 3;
        }
    }

    private static Map<String, Object> antwort(Status status, int laeufe, int chiffrate, int register,
                                                int manifeste, int geprueft,
                                                Optional<Map<String, Object>> stopp) {
        Map<String, Object> ausgabe = new LinkedHashMap<>();
        ausgabe.put("status", status.name());
        ausgabe.put("laeufe", laeufe);
        ausgabe.put("chiffrate", chiffrate);
        ausgabe.put("registereintraege", register);
        ausgabe.put("manifeste", manifeste);
        ausgabe.put("geprueft", geprueft);
        stopp.ifPresent(s -> ausgabe.put("stopp", s));
        return ausgabe;
    }

    private static Optional<Map<String, Object>> stopp(Optional<SicherungsregisterAbgleich.Stopp> stopp) {
        return stopp.map(s -> {
            Map<String, Object> stelle = new LinkedHashMap<>();
            stelle.put("art", s.art().code());
            s.mandant().ifPresent(m -> stelle.put("mandant", m.wert()));
            s.position().ifPresent(p -> stelle.put("position", p));
            return stelle;
        });
    }
}
