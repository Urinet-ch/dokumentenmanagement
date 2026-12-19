package ch.urinet.archiv.protokoll.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ManifestWiederherstellen;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.PrintStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Explizite Übernahme fehlender Manifest-Datenbankeinträge. Ohne {@code --uebernehmen} wird nichts verändert.
 */
@ApplicationScoped
public class ManifestWiederherstellenKommando {

    public static final String AUFRUF = "Aufruf: archiv manifest wiederherstellen <datum> [<bis-datum>] "
            + "--mandant <code> --stand <datum> --wer <name> [--neue-wiederherstellung] "
            + "(--trockenlauf | --uebernehmen)";

    private final ManifestWiederherstellen wiederherstellen;

    public ManifestWiederherstellenKommando(ManifestWiederherstellen wiederherstellen) {
        this.wiederherstellen = wiederherstellen;
    }

    public record Aufruf(LocalDate von, LocalDate bis, MandantCode mandant, LocalDate stand, String wer,
                         boolean neueWiederherstellung, boolean uebernehmen) {
    }

    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.isEmpty() || !argumente.getFirst().equals("wiederherstellen")) {
            return Optional.empty();
        }
        List<String> daten = new ArrayList<>();
        MandantCode mandant = null;
        LocalDate stand = null;
        String wer = null;
        boolean neueWiederherstellung = false;
        Boolean uebernehmen = null;
        try {
            for (int i = 1; i < argumente.size(); i++) {
                String teil = argumente.get(i);
                if (teil.equals("--mandant")) {
                    if (mandant != null || i + 1 >= argumente.size()) {
                        return Optional.empty();
                    }
                    mandant = new MandantCode(argumente.get(++i));
                } else if (teil.equals("--stand")) {
                    if (stand != null || i + 1 >= argumente.size()) {
                        return Optional.empty();
                    }
                    stand = LocalDate.parse(argumente.get(++i));
                } else if (teil.equals("--wer")) {
                    if (wer != null || i + 1 >= argumente.size()) {
                        return Optional.empty();
                    }
                    wer = argumente.get(++i);
                    if (wer.isBlank() || wer.startsWith("--") || wer.codePointCount(0, wer.length()) > 80
                            || wer.codePoints().anyMatch(Character::isISOControl)) {
                        return Optional.empty();
                    }
                } else if (teil.equals("--neue-wiederherstellung")) {
                    if (neueWiederherstellung) {
                        return Optional.empty();
                    }
                    neueWiederherstellung = true;
                } else if (teil.equals("--trockenlauf") || teil.equals("--uebernehmen")) {
                    if (uebernehmen != null) {
                        return Optional.empty();
                    }
                    uebernehmen = teil.equals("--uebernehmen");
                } else if (teil.startsWith("--")) {
                    return Optional.empty();
                } else {
                    daten.add(teil);
                }
            }
            if (daten.isEmpty() || daten.size() > 2 || mandant == null || stand == null || wer == null
                    || uebernehmen == null) {
                return Optional.empty();
            }
            LocalDate von = LocalDate.parse(daten.getFirst());
            LocalDate bis = daten.size() == 2 ? LocalDate.parse(daten.get(1)) : von;
            return bis.isBefore(von) ? Optional.empty() : Optional.of(new Aufruf(von, bis, mandant, stand, wer,
                    neueWiederherstellung, uebernehmen));
        } catch (DateTimeParseException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        Aufruf a = aufruf.get();
        try {
            ManifestWiederherstellen.Ergebnis ergebnis = wiederherstellen.ausfuehren(a.mandant(), a.von(), a.bis(),
                    a.stand(), a.wer(), a.neueWiederherstellung(), a.uebernehmen());
            if (ergebnis.uebernommen()) {
                aus.printf("Wiederherstellung auf Stand %s: %d Manifest(e) bis %s übernommen%n",
                        ergebnis.stand(), ergebnis.tage().size(), ergebnis.bis());
            } else {
                aus.printf("Trockenlauf: %d Manifest(e) von %s bis %s, keine Änderung%n",
                        ergebnis.tage().size(), ergebnis.von(), ergebnis.bis());
            }
            aus.println(ergebnis.beschreibung());
            ergebnis.tage().forEach(tag -> tag.dokumente().forEach(dokument -> aus.printf(
                    "  Dokument-ID: %s, Variante: %s%n", dokument.dokument(), dokument.variante())));
            return 0;
        } catch (ManifestWiederherstellen.Abgelehnt e) {
            fehler.println("Wiederherstellung abgebrochen: " + e.getMessage());
            return 1;
        } catch (RuntimeException e) {
            fehler.println("Technischer Fehler: " + e.getClass().getSimpleName());
            return 3;
        }
    }
}
