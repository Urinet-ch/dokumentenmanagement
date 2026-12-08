package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister.Art;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Datenzugriff für den fensterweisen Abgleich der Protokollblätter im Prüflauf. */
public interface ProtokollBlattVergleich {

    Optional<ManifestVergleich.Fenster> naechstes(Optional<LocalDate> nach);

    List<Abweichung> pruefen(ManifestVergleich.Fenster fenster,
                             Map<String, ManifestVergleich.ProtokollWurzel> protokollWurzeln);

    record Abweichung(Art art, String schluessel) {
        public Abweichung {
            Objects.requireNonNull(art, "art");
            Objects.requireNonNull(schluessel, "schluessel");
        }
    }
}
