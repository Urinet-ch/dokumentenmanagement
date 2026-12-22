package ch.urinet.archiv.sicherheit.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiTokenResourceTest {

    @Test
    void leseTokenBrauchtBestaetigungUndAblaufVorDerAusstellung() {
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(new MandantCode("urinet")), code -> Optional.of(code.schema()));
        ApiTokenResource resource = new ApiTokenResource(null, mandant, null);
        for (var daten : new ApiTokenResource.ApiTokenNeuDto[] {
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", LocalDate.of(2027, 1, 1), null),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", LocalDate.of(2027, 1, 1), false),
                new ApiTokenResource.ApiTokenNeuDto("Probe", "lesen", null, true) }) {
            assertThatThrownBy(() -> resource.erstellen(daten))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        }
    }
}
