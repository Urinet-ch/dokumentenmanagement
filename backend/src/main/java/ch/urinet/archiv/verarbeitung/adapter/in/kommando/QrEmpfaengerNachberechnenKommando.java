package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.QrEmpfaengerNachberechnen;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

/** Einmaliges, wiederholbares Kommando zum Nachberechnen gespeicherter Swiss-QR-Zahlungsempfänger. */
@ApplicationScoped
public class QrEmpfaengerNachberechnenKommando {

    public static final String AUFRUF = "Aufruf: archiv qr-empfaenger nachtragen <mandant>";

    private final MandantKontext kontext;
    private final QrEmpfaengerNachberechnen nachberechnen;

    public QrEmpfaengerNachberechnenKommando(MandantKontext kontext,
                                             QrEmpfaengerNachberechnen nachberechnen) {
        this.kontext = kontext;
        this.nachberechnen = nachberechnen;
    }

    public static Optional<MandantCode> lesen(List<String> argumente) {
        if (argumente.size() != 2 || !argumente.getFirst().equals("nachtragen")) {
            return Optional.empty();
        }
        try {
            return Optional.of(new MandantCode(argumente.get(1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<MandantCode> gelesen = lesen(argumente);
        if (gelesen.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        try {
            QrEmpfaengerNachberechnen.Ergebnis ergebnis = nachberechnenImKontext(gelesen.get());
            aus.printf("QR-Empfänger: %d Dokumente geprüft, %d ergänzt, %d nicht lesbar, "
                            + "%d Fristabläufe beim QR-Leser.%n",
                    ergebnis.geprueft(), ergebnis.ergaenzt(), ergebnis.nichtLesbar(),
                    ergebnis.qrLeserFristAbgelaufen());
            return ergebnis.nichtLesbar() > 0 ? 1 : 0;
        } catch (MandantVerweigert e) {
            fehler.println("Mandant «" + gelesen.get().wert() + "» ist nicht angelegt oder nicht aktiv.");
            return 1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return technisch(fehler, e);
        } catch (IOException | RuntimeException e) {
            // z.B. Objektspeicher gestört: Exit 3 statt eines unbehandelten Abbruchs, der wie «nicht lesbar» aussähe
            return technisch(fehler, e);
        }
    }

    /** Keine Meldung: sie könnte Schlüssel oder Werte enthalten. */
    private static int technisch(PrintStream fehler, Exception e) {
        String beschreibung = e.getClass().getSimpleName();
        if (e instanceof FachFehler fachFehler) {
            beschreibung += " (" + fachFehler.code() + ")";
        }
        fehler.println("QR-Daten konnten nicht sicher nachberechnet werden: " + beschreibung);
        return 3;
    }

    private QrEmpfaengerNachberechnen.Ergebnis nachberechnenImKontext(MandantCode mandant)
            throws IOException, InterruptedException {
        try {
            return kontext.mit(mandant, () -> {
                try {
                    return nachberechnen.ausfuehren(mandant);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (InterruptedException e) {
                    throw new Unterbrochen(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        } catch (Unterbrochen e) {
            throw (InterruptedException) e.getCause();
        }
    }

    private static final class Unterbrochen extends RuntimeException {
        private Unterbrochen(InterruptedException ursache) {
            super(ursache);
        }
    }
}
