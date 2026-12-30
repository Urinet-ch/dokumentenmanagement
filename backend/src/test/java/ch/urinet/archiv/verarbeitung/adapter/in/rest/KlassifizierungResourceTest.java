package ch.urinet.archiv.verarbeitung.adapter.in.rest;

import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class KlassifizierungResourceTest {

    @Test
    void meldetSeitenzahlBegrenztUndKennzeichnetDieAngehaengteLetzteSeite() {
        KlassifizierungResource resource = new KlassifizierungResource(null, null, new ObjectMapper(), 3);

        var unterhalb = resource.dto(abholung("image/jpeg", 2));
        var grenze = resource.dto(abholung("image/jpeg", 3));
        var darueber = resource.dto(abholung("image/jpeg", 5));
        var textweg = resource.dto(abholung("application/pdf", 5));

        assertThat(unterhalb.seiten()).isEqualTo(2);
        assertThat(unterhalb.letzteSeiteAnhaengen()).isFalse();
        assertThat(grenze.seiten()).isEqualTo(3);
        assertThat(grenze.letzteSeiteAnhaengen()).isFalse();
        assertThat(darueber.seiten()).isEqualTo(3);
        assertThat(darueber.letzteSeiteAnhaengen()).isTrue();
        assertThat(textweg.seiten()).isEqualTo(3);
        assertThat(textweg.letzteSeiteAnhaengen()).isFalse();
    }

    private static Abholung abholung(String mime, int seiten) {
        return new Abholung(UUID.randomUUID(), UUID.randomUUID(), 1, Instant.EPOCH, "a".repeat(64),
                "synthetischer Text", null, 1, mime, seiten);
    }
}
