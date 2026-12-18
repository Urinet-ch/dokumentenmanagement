package ch.urinet.archiv.integration.adapter.in.rest.webseite;

import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WebseitenErfassungSteuerVorschlagTest {

    @Test
    void detailsGebenKeineSteuerVorschlaegeOderSicherheitenAus() {
        var resource = new WebseitenErfassungResource(null, null, new ObjectMapper(), null, null, null,
                null, null, null, null, null);
        for (DokumentStatus status : List.of(DokumentStatus.EINGANGSKORB, DokumentStatus.ARCHIVIERT)) {
            var dokument = new Dokument(UUID.randomUUID(), null, null, null, Instant.now(), "WEBSEITE",
                    List.of(), "NORMAL", null, "probe", status, null, null, null, null,
                    false, null, 0, null, false, null, null, null,
                    "{\"titel\":\"Beleg\",\"qrCode\":{\"referenztyp\":\"QRR\"},"
                            + "\"steuerVorschlaege\":[{\"kategorieCode\":\"TEST\",\"betrag\":42}]}",
                    "{\"titel\":1,\"steuerVorschlaege\":0}", null, null, null, null, null, null, null);

            var details = resource.detailsDto(dokument, "probe");

            assertThat(details.vorschlag().path("titel").asText()).isEqualTo("Beleg");
            assertThat(details.vorschlag().has("qrCode")).isFalse();
            assertThat(details.vorschlag().has("steuerVorschlaege")).isFalse();
            assertThat(details.kiSicherheit().has("steuerVorschlaege")).isFalse();
            assertThat(dokument.kiVorschlag()).contains("\"qrCode\"");
        }
    }
}
