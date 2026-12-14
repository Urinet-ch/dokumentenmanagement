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
        try {
            boolean ausfuehren = aufruf.orElseThrow();
            DatenschluesselWechsel.Ergebnis gesamt = new DatenschluesselWechsel.Ergebnis(0, 0);
            var mandanten = wechsel.mandanten();
            for (var mandant : mandanten) {
                gesamt = gesamt.plus(wechsel.rotieren(mandant, ausfuehren));
            }
            aus.printf("%s: Mandanten=%d, geprüft=%d, %s=%d, unverändert=%d%n",
                    ausfuehren ? "Ausführung" : "Trockenlauf", mandanten.size(), gesamt.geprueft(),
                    ausfuehren ? "neu verschlüsselt" : "zu ändern", gesamt.zuAendern(),
                    gesamt.geprueft() - gesamt.zuAendern());
            return 0;
        } catch (RuntimeException e) {
            fehler.println("Schlüsselwechsel abgebrochen; bereits abgeschlossene Mandanten bleiben gespeichert. "
                    + "Schlüssel und Datenbank prüfen, danach erneut ausführen. Technischer Fehler: "
                    + e.getClass().getSimpleName());
            return 3;
        }
    }
}
