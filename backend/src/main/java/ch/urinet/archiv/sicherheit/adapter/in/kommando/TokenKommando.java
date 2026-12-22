package ch.urinet.archiv.sicherheit.adapter.in.kommando;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.sicherheit.application.ApiTokenVerwaltung;
import jakarta.enterprise.context.ApplicationScoped;

import java.io.PrintStream;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

/**
 * {@code archiv token erstellen <mandant> <name> <scope>} (Req 2.5, 2.20) nach dem Muster von {@code mandant anlegen}:
 * Exit 0 = angelegt, 1 = fachlicher Fehler (ungültiger Scope, inaktiver Mandant), 2 = falscher Aufruf, 3 = technischer
 * Fehler. Das Token steht nur auf stdout, nie im Log und nie auf stderr.
 */
@ApplicationScoped
public class TokenKommando {

    public static final String AUFRUF = "Aufruf: archiv token erstellen <mandant> <name> "
            + "<scope: generator|import|lesen> [--gueltig-bis JJJJ-MM-TT --halter BENUTZERKENNUNG]\n"
            + "Für lesen: Benutzerkennung (sub) des Halters, nicht der Anzeigename.";

    private final ApiTokenVerwaltung verwaltung;

    public TokenKommando(ApiTokenVerwaltung verwaltung) {
        this.verwaltung = verwaltung;
    }

    public record Aufruf(String mandant, String name, String scope, Optional<String> gueltigBis,
                         Optional<String> halter) {
    }

    /** Prüft die Argumente nach {@code token}, ohne die Anwendung zu brauchen; leer bei falschem Aufruf. */
    public static Optional<Aufruf> lesen(List<String> argumente) {
        if (argumente.size() < 4 || !argumente.getFirst().equals("erstellen")
                || (argumente.size() - 4) % 2 != 0) {
            return Optional.empty();
        }
        String datum = null;
        String halter = null;
        for (int i = 4; i < argumente.size(); i += 2) {
            if (argumente.get(i).equals("--gueltig-bis") && datum == null) {
                datum = argumente.get(i + 1);
            } else if (argumente.get(i).equals("--halter") && halter == null) {
                halter = argumente.get(i + 1);
            } else {
                return Optional.empty();
            }
        }
        return Optional.of(new Aufruf(argumente.get(1), argumente.get(2), argumente.get(3),
                Optional.ofNullable(datum), Optional.ofNullable(halter)));
    }

    public int ausfuehren(List<String> argumente, PrintStream aus, PrintStream fehler) {
        Optional<Aufruf> aufruf = lesen(argumente);
        if (aufruf.isEmpty()) {
            fehler.println(AUFRUF);
            return 2;
        }
        try {
            Aufruf daten = aufruf.orElseThrow();
            Optional<LocalDate> datum;
            try {
                datum = daten.gueltigBis().map(LocalDate::parse);
            } catch (DateTimeParseException e) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            ApiTokenVerwaltung.Erstellt erstellt = verwaltung.erstellen(daten.mandant(), daten.name(),
                    daten.scope(), datum, daten.scope().equals("lesen") ? Optional.of(Benutzerangaben.SYSTEM_KOMMANDO)
                            : Optional.empty(), daten.halter());
            fehler.printf("API-Token %s für Mandant %s (Scope %s) angelegt; es wird nur jetzt angezeigt.%n",
                    erstellt.client().id(), erstellt.client().mandant(), erstellt.client().scope().code());
            aus.println(erstellt.token().text());
            return 0;
        } catch (FachFehler e) {
            fehler.println(e.code() + ": " + e.code().titel());
            return 1;
        } catch (RuntimeException e) {
            fehler.println("Technischer Fehler: " + e.getClass().getSimpleName());
            return 3;
        }
    }
}
