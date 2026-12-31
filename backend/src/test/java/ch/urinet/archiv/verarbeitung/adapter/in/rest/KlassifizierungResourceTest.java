package ch.urinet.archiv.verarbeitung.adapter.in.rest;

import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Abholung;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungVerwalten;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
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

    @Test
    void seitenwertLetzteLaedtDieZusaetzlicheSeiteUndZahlenDieNummerierte() {
        List<String> aufrufe = new ArrayList<>();
        KlassifizierungVerwalten verwalten = new KlassifizierungVerwalten(null, null, null, null, null, null, null,
                null, 6, 3) {
            @Override
            public InputStream seiteLaden(String tokenId, UUID sperreId, int nummer) {
                aufrufe.add(tokenId + " " + nummer);
                return InputStream.nullInputStream();
            }

            @Override
            public InputStream letzteSeiteLaden(String tokenId, UUID sperreId) {
                aufrufe.add(tokenId + " letzte");
                return InputStream.nullInputStream();
            }
        };
        var identitaet = QuarkusSecurityIdentity.builder().setPrincipal(() -> "token:abcdefghijkl").build();
        KlassifizierungResource resource = new KlassifizierungResource(verwalten, identitaet, new ObjectMapper(), 3);

        assertThat(resource.seite(UUID.randomUUID(), "2").getStatus()).isEqualTo(200);
        assertThat(resource.seite(UUID.randomUUID(), "letzte").getStatus()).isEqualTo(200);

        assertThat(aufrufe).containsExactly("abcdefghijkl 2", "abcdefghijkl letzte");
    }

    private static Abholung abholung(String mime, int seiten) {
        return new Abholung(UUID.randomUUID(), UUID.randomUUID(), 1, Instant.EPOCH, "a".repeat(64),
                "synthetischer Text", null, 1, mime, seiten);
    }
}
