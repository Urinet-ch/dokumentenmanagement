package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.application.DublettenRepository.Beziehung;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DublettenResourceTest {

    @Test
    void sichtbareBeziehungenHinterUnsichtbarerFassungSindNichtErreichbar() {
        UUID dokument = UUID.randomUUID();
        UUID fassung = UUID.randomUUID();
        UUID anhang = UUID.randomUUID();
        UUID anderes = UUID.randomUUID();
        UUID weitereFassung = UUID.randomUUID();
        Beziehung erste = new Beziehung(dokument, fassung, "FASSUNG");
        Beziehung zweite = new Beziehung(fassung, anhang, "ANHANG");
        Beziehung getrennt = new Beziehung(anderes, weitereFassung, "FASSUNG");

        assertThat(DublettenResource.erreichbareBeziehungen(dokument, List.of(zweite, getrennt, erste)))
                .containsExactly(zweite, erste);
    }
}
