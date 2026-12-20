package ch.urinet.archiv.sicherheit.adapter.in.kommando;

import ch.urinet.archiv.sicherheit.adapter.out.krypto.DatenschluesselVerschluesselung;
import ch.urinet.archiv.sicherheit.adapter.out.persistence.DatenschluesselWechsel;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.PrintStream;
import java.util.List;
import java.util.Optional;

/** Ohne ausdrückliche Ausführung werden alle Zugänge nur geprüft. */
@ApplicationScoped
public class DatenschluesselKommando {

    public static final String AUFRUF = "Aufruf: archiv datenschluessel neu-verschluesseln [--ausfuehren]";

    private final DatenschluesselWechsel wechsel;
    private final DatenschluesselVerschluesselung krypto;

    public DatenschluesselKommando(DatenschluesselWechsel wechsel, DatenschluesselVerschluesselung krypto) {
        this.wechsel = wechsel;
        this.krypto = krypto;
    }

    public static Optional<Boolean> lesen(List<String> argumente) {
        if (argumente.equals(List.of("neu-verschluesseln"))) {
            return Optional.of(false);
        }
        if (argumente.equals(List.of("neu-verschluesseln", "--ausfuehren"))) {
            return Optional.of(true);
        }
        return Optional.empty();
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Boolean> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        if (!krypto.verfuegbar()) {
            fehler.println("Datenschlüssel fehlt; Schlüsselwechsel nicht ausgeführt.");
            return 1;
        }
        String bereich = "Sammelpostfach";
        try {
            boolean ausfuehren = aufruf.orElseThrow();
            DatenschluesselWechsel.Ergebnis sammelpostfach = wechsel.sammelpostfach(ausfuehren);
            DatenschluesselWechsel.Ergebnis postfach = new DatenschluesselWechsel.Ergebnis(0, 0);
            DatenschluesselWechsel.Ergebnis quellen = new DatenschluesselWechsel.Ergebnis(0, 0);
            bereich = "Mandantenregister";
            var mandanten = wechsel.mandanten();
            for (var mandant : mandanten) {
                bereich = "Mandant";
                var ergebnis = wechsel.rotieren(mandant, ausfuehren);
                postfach = postfach.plus(ergebnis.postfach());
                quellen = quellen.plus(ergebnis.quellen());
            }
            aus.printf("%s: Mandanten=%d%n", ausfuehren ? "Ausführung" : "Trockenlauf", mandanten.size());
            ausgabe(aus, "Postfächer", postfach, ausfuehren);
            ausgabe(aus, "Quellen", quellen, ausfuehren);
            ausgabe(aus, "Sammelpostfach", sammelpostfach, ausfuehren);
            return 0;
        } catch (RuntimeException e) {
            fehler.println("Schlüsselwechsel im Bereich " + bereich
                    + " abgebrochen; bereits abgeschlossene Bereiche bleiben gespeichert. "
                    + "Schlüssel und Datenbank prüfen, danach erneut ausführen. Technischer Fehler: "
                    + e.getClass().getSimpleName());
            return 3;
        }
    }

    private static void ausgabe(PrintStream aus, String bereich, DatenschluesselWechsel.Ergebnis ergebnis,
                                boolean ausfuehren) {
        aus.printf("%s: geprüft=%d, %s=%d, unverändert=%d%n", bereich, ergebnis.geprueft(),
                ausfuehren ? "neu verschlüsselt" : "zu ändern", ergebnis.zuAendern(),
                ergebnis.geprueft() - ergebnis.zuAendern());
    }
}
