package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;

import java.util.Optional;

/** Driven Port für mandantenspezifische Steuerkategorien; keine Kategorie wird direkt aus der Persistenz gelesen. */
public interface SteuerkategorienAbfrage {

    Optional<Kategorie> finden(String code);

    record Kategorie(String code, Vertraulichkeit mindestVertraulichkeit) {
        public Kategorie {
            if (code == null || code.isBlank() || mindestVertraulichkeit == null) {
                throw new IllegalArgumentException("Ungültige Steuerkategorie");
            }
        }
    }
}
