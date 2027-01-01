package ch.urinet.archiv.dokument.adapter.in.kommando;

import ch.urinet.archiv.dokument.application.VolltextNfcNachberechnen;
import ch.urinet.archiv.dokument.application.VolltextNfcPort;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.PrintStream;
import java.util.List;
import java.util.Optional;

/** Prüft oder normalisiert gespeicherte Volltexte genau eines Mandanten. */
@ApplicationScoped
public class VolltextNfcKommando {

    public static final String AUFRUF = "Aufruf: archiv volltext-nfc <mandant> [--schreiben]";

    private final MandantKontext kontext;
    private final VolltextNfcNachberechnen nachberechnen;

    public VolltextNfcKommando(MandantKontext kontext, VolltextNfcNachberechnen nachberechnen) {
        this.kontext = kontext;
        this.nachberechnen = nachberechnen;
    }

    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() < 1 || argumente.size() > 2
                || argumente.size() == 2 && !argumente.get(1).equals("--schreiben")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Aufruf(new MandantCode(argumente.getFirst()), argumente.size() == 2));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> gelesen = lesen(argumente);
        if (gelesen.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        Aufruf aufruf = gelesen.get();
        try {
            VolltextNfcNachberechnen.Ergebnis ergebnis = kontext.mit(aufruf.mandant(),
                    () -> nachberechnen.ausfuehren(aufruf.schreiben()));
            aus.printf("Volltext-NFC: %d Dokumente geprüft, %d abweichend, %d normalisiert.%n",
                    ergebnis.geprueft(), ergebnis.abweichend(), ergebnis.normalisiert());
            VolltextNfcPort.MetadatenAbweichungen metadaten = ergebnis.metadatenAbweichungen();
            aus.printf("Metadaten abweichend: Titel %d, Partnername %d, Tags %d.%n",
                    metadaten.titel(), metadaten.partnername(), metadaten.tags());
            return 0;
        } catch (MandantVerweigert e) {
            fehler.println("Mandant «" + aufruf.mandant().wert() + "» ist nicht angelegt oder nicht aktiv.");
            return 1;
        } catch (RuntimeException e) {
            String beschreibung = e.getClass().getSimpleName();
            if (e instanceof FachFehler fachFehler) {
                beschreibung += " (" + fachFehler.code() + ")";
            }
            fehler.println("Volltexte konnten nicht sicher normalisiert werden: " + beschreibung);
            return 3;
        }
    }

    public record Aufruf(MandantCode mandant, boolean schreiben) {
    }
}
