package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.application.DokumentStatusPort.Bestaetigt;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BestaetigtNfcTest {

    @Test
    void normalisiertSuchbareMetadatenBeiBestaetigungUndGenerator() {
        Bestaetigt daten = new Bestaetigt("BELEG", "Tu\u0308r", null, null, "Mu\u0308ller",
                null, List.of("Gru\u0308n", "Gr\u00fcn"), "NORMAL", null, "test", 2026,
                LocalDate.of(2036, 12, 31), false, Optional.empty(), Optional.empty());

        assertThat(daten.titel()).isEqualTo("Tür");
        assertThat(daten.partnerName()).isEqualTo("Müller");
        assertThat(daten.tags()).containsExactly("Grün");
    }

    @Test
    void normalisiertGesetzteAenderungenOhneNichtGesetzteFelderAnzutasten() {
        Aenderung gesetzt = aenderung(Set.of(Aenderung.TITEL, Aenderung.TAGS));
        Aenderung nichtGesetzt = aenderung(Set.of());

        assertThat(gesetzt.titel()).isEqualTo("Tür");
        assertThat(gesetzt.tags()).containsExactly("Grün");
        assertThat(nichtGesetzt.titel()).isEqualTo("Tu\u0308r");
        assertThat(nichtGesetzt.tags()).containsExactly("Gru\u0308n");
    }

    private static Aenderung aenderung(Set<String> felder) {
        return new Aenderung(felder, null, "Tu\u0308r", null, null, null, List.of("Gru\u0308n"),
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null);
    }
}
