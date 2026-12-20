package ch.urinet.archiv.ki.adapter.in.kommando;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.ki.application.KiProbelaufVerwaltung;
import ch.urinet.archiv.ki.domain.KiProbelauf.Auswertung;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.PrintStream;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

/** Betreiberkommando für Start, Abbruch und Auswertung eines befristeten Probelaufs. */
@ApplicationScoped
public class KiProbelaufKommando {

    public static final String AUFRUF = """
            Aufruf: archiv mandant ki-probelauf starten <code> --wer <name> --max <20..30> --bis <zeitpunkt>
                   archiv mandant ki-probelauf abbrechen <code> --lauf <uuid> --wer <name>
                   archiv mandant ki-probelauf auswerten <code> --lauf <uuid> [--json]
                   archiv mandant ki-probelauf bereinigen <code> [--ausfuehren]""";
    private static final Logger LOG = Logger.getLogger(KiProbelaufKommando.class);

    private final KiProbelaufVerwaltung verwaltung;
    private final MandantKontext kontext;
    private final ObjectMapper json;

    @Inject
    public KiProbelaufKommando(KiProbelaufVerwaltung verwaltung, MandantKontext kontext, ObjectMapper json) {
        this.verwaltung = verwaltung;
        this.kontext = kontext;
        this.json = json;
    }

    enum Operation {
        STARTEN, ABBRECHEN, AUSWERTEN, BEREINIGEN
    }

    record Aufruf(Operation operation, MandantCode mandant, String wer, int maxDokumente, Instant ablauf,
                  UUID laufId, boolean json, boolean ausfuehren) {
    }

    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() < 2) {
            return Optional.empty();
        }
        Operation operation = switch (argumente.getFirst()) {
            case "starten" -> Operation.STARTEN;
            case "abbrechen" -> Operation.ABBRECHEN;
            case "auswerten" -> Operation.AUSWERTEN;
            case "bereinigen" -> Operation.BEREINIGEN;
            default -> null;
        };
        if (operation == null) {
            return Optional.empty();
        }
        MandantCode mandant;
        try {
            mandant = new MandantCode(argumente.get(1));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        String wer = null;
        String maxText = null;
        String bisText = null;
        String laufText = null;
        boolean maschinenlesbar = false;
        boolean ausfuehren = false;
        for (int i = 2; i < argumente.size(); i++) {
            String option = argumente.get(i);
            if (option.equals("--json") && operation == Operation.AUSWERTEN && !maschinenlesbar) {
                maschinenlesbar = true;
                continue;
            }
            if (option.equals("--ausfuehren") && operation == Operation.BEREINIGEN && !ausfuehren) {
                ausfuehren = true;
                continue;
            }
            if (++i >= argumente.size()) {
                return Optional.empty();
            }
            String wert = argumente.get(i);
            if (wert.isBlank() || wert.startsWith("--")) {
                return Optional.empty();
            }
            switch (option) {
                case "--wer" -> {
                    if (wer != null || wert.codePointCount(0, wert.length()) > 80
                            || wert.codePoints().anyMatch(Character::isISOControl)) {
                        return Optional.empty();
                    }
                    wer = wert;
                }
                case "--max" -> {
                    if (maxText != null) {
                        return Optional.empty();
                    }
                    maxText = wert;
                }
                case "--bis" -> {
                    if (bisText != null) {
                        return Optional.empty();
                    }
                    bisText = wert;
                }
                case "--lauf" -> {
                    if (laufText != null) {
                        return Optional.empty();
                    }
                    laufText = wert;
                }
                default -> {
                    return Optional.empty();
                }
            }
        }
        try {
            if (wer == null && operation != Operation.AUSWERTEN && operation != Operation.BEREINIGEN) {
                return Optional.empty();
            }
            return switch (operation) {
                case STARTEN -> maxText != null && bisText != null && laufText == null
                        ? Optional.of(new Aufruf(operation, mandant, wer, Integer.parseInt(maxText),
                        Instant.parse(bisText), null, false, false)) : Optional.empty();
                case ABBRECHEN -> laufText != null && maxText == null && bisText == null && !maschinenlesbar
                        ? Optional.of(new Aufruf(operation, mandant, wer, 0, null,
                        UUID.fromString(laufText), false, false)) : Optional.empty();
                case AUSWERTEN -> laufText != null && maxText == null && bisText == null && wer == null
                        ? Optional.of(new Aufruf(operation, mandant, null, 0, null,
                        UUID.fromString(laufText), maschinenlesbar, false)) : Optional.empty();
                case BEREINIGEN -> laufText == null && maxText == null && bisText == null && wer == null
                        ? Optional.of(new Aufruf(operation, mandant, null, 0, null, null, false, ausfuehren))
                        : Optional.empty();
            };
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static boolean gueltig(List<String> argumente) {
        return lesen(argumente).isPresent();
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> gelesen = lesen(argumente);
        if (gelesen.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        Aufruf aufruf = gelesen.get();
        try {
            return kontext.mit(aufruf.mandant(), () -> switch (aufruf.operation()) {
                case STARTEN -> starten(aufruf, aus);
                case ABBRECHEN -> abbrechen(aufruf, aus);
                case AUSWERTEN -> auswerten(aufruf, aus);
                case BEREINIGEN -> bereinigen(aufruf, aus);
            });
        } catch (FachFehler e) {
            if (aufruf.operation() == Operation.BEREINIGEN) {
                fehler.printf("%s: Bereinigung nicht möglich. Bitte offene Probeläufe zuerst beenden.%n", e.code());
            } else {
                fehler.printf("%s: %s%n", e.code(), e.getMessage());
            }
            return 1;
        } catch (RuntimeException e) {
            LOG.errorf("Probelaufkommando für Mandant %s: technischer Fehler %s",
                    aufruf.mandant().wert(), e.getClass().getName());
            fehler.printf("Technischer Fehler (%s); nichts geändert, Details im Log.%n", e.getClass().getSimpleName());
            return 3;
        }
    }

    private int starten(Aufruf aufruf, PrintStream aus) {
        UUID laufId = verwaltung.starten(aufruf.maxDokumente(), aufruf.ablauf(), aufruf.wer(), Instant.now());
        aus.printf("Probelauf gestartet: %s, höchstens %d Dokumente bis %s%n",
                laufId, aufruf.maxDokumente(), aufruf.ablauf());
        return 0;
    }

    private int abbrechen(Aufruf aufruf, PrintStream aus) {
        boolean beendet = verwaltung.beenden(aufruf.laufId(), aufruf.wer());
        aus.printf(beendet ? "Probelauf abgebrochen: %s%n" : "Probelauf nicht offen: %s%n", aufruf.laufId());
        return beendet ? 0 : 1;
    }

    private int auswerten(Aufruf aufruf, PrintStream aus) {
        Auswertung ergebnis = verwaltung.auswerten(aufruf.laufId());
        if (aufruf.json()) {
            try {
                var ausgabe = json.valueToTree(ergebnis);
                if (!(ausgabe instanceof com.fasterxml.jackson.databind.node.ObjectNode objekt)) {
                    throw new IllegalStateException("Probelaufauswertung ist kein JSON-Objekt");
                }
                objekt.put("mitAnnahmeAbnahmeFaehig", ergebnis.mitAnnahmeAbnahmeFaehig());
                objekt.set("nichtBeurteilteFelder", json.valueToTree(ergebnis.nichtBeurteilteFelder()));
                aus.println(json.writeValueAsString(objekt));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Probelaufauswertung nicht serialisiert", e);
            }
        } else {
            aus.printf("Probelauf %s: %s, %d von %d Dokumenten, ohne Ergebnis %d%n", ergebnis.id(), ergebnis.status(),
                    ergebnis.reserviert(), ergebnis.maxDokumente(), ergebnis.ohneErgebnis());
            for (var feld : ergebnis.felder()) {
                aus.printf("%s: unverändert %d, korrigiert %d, nicht anwendbar %d (mit Vorschlag %d), Nenner %d, Quote %s, fehlend %d%n",
                        feld.feld(), feld.unveraendert(), feld.korrigiert(), feld.nichtAnwendbar(),
                        feld.nichtAnwendbarMitVorschlag(), feld.nenner(),
                        feld.nichtBeurteilt() ? "nicht beurteilt (" + feld.grundNichtBeurteilt() + ")"
                                : feld.nenner() == 0 ? "Bewertungen fehlen" : feld.korrekturquote().toPlainString(),
                        feld.fehlend());
            }
            aus.printf("Konfiguration unverändert: %s; neuester Lauf: %s; abnahmefähig: %s%n",
                    ergebnis.konfigurationUnveraendert(), ergebnis.neuesterLauf(), ergebnis.abnahmeFaehig());
            aus.printf("Mit ausdrücklicher Annahme abnahmefähig: %s%n", ergebnis.mitAnnahmeAbnahmeFaehig());
        }
        return 0;
    }

    private int bereinigen(Aufruf aufruf, PrintStream aus) {
        var ergebnis = verwaltung.probeVorschlaegeBereinigen(aufruf.ausfuehren());
        aus.printf("Mandant %s, Schema %s: %s %d Probevorschläge; offene Läufe: %d%n",
                aufruf.mandant().wert(), aufruf.mandant().schema(),
                aufruf.ausfuehren() ? "entfernt" : "Trockenlauf, gefunden",
                ergebnis.vorschlaege(), ergebnis.offeneLaeufe());
        return 0;
    }
}
