package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.gemeinsam.adapter.in.rest.SteuerVorschlagFilter;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DokumentVorschlagSicherheitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void dateinameWiderspruchBleibtTrotzSicherheitEinsAlsZuPruefenMarkiert() throws Exception {
        JsonNode vorschlag = JSON.readTree("""
                {
                  "art": "AUSGANGSRECHNUNG",
                  "belegnummer": "2026-003",
                  "herkunft": {"art": "DATEINAME", "belegnummer": "DATEINAME"},
                  "bittePruefen": ["belegnummer"]
                }
                """);
        JsonNode sicherheit = JSON.readTree("""
                {"art": 1.0, "belegnummer": 1.0}
                """);

        assertThat(DokumentResource.unsicher(vorschlag, sicherheit, new BigDecimal("0.5")))
                .containsExactly("belegnummer");
    }

    @Test
    void qrHinweisIstKeinVorgeschlagenesFeld() throws Exception {
        JsonNode vorschlag = JSON.readTree("""
                {"art": "LIEFERANTENBELEG", "qr": {"gueltig": false, "grund": "QR_REFERENZ", "anzahl": 1}}
                """);
        JsonNode sicherheit = JSON.readTree("""
                {"art": 0}
                """);

        assertThat(DokumentResource.unsicher(vorschlag, sicherheit, new BigDecimal("0.5"))).containsExactly("art");
    }

    @Test
    @Tag("spec-09")
    @Tag("req-17.6")
    void lokaleVorschlagsfelderFolgenDerGewaehltenSchwelle() throws Exception {
        JsonNode vorschlag = JSON.readTree("""
                {"titel":"Beleg","art":"QUITTUNG","herkunft":{"titel":"LOKAL","art":"LOKAL"}}
                """);
        JsonNode sicherheit = JSON.readTree("""
                {"titel":0.7,"art":0.8}
                """);

        assertThat(DokumentResource.unsicher(vorschlag, sicherheit, new BigDecimal("0.8")))
                .containsExactly("titel");
        assertThat(DokumentResource.unsicher(vorschlag, sicherheit, new BigDecimal("0.7")))
                .isEmpty();
    }

    @Test
    void qrCodeIstKeinVorgeschlagenesFeld() throws Exception {
        JsonNode vorschlag = JSON.readTree("""
                {"art": "LIEFERANTENBELEG", "qrCode": {"referenztyp": "QRR"}}
                """);
        JsonNode sicherheit = JSON.readTree("{\"art\": 1}");

        assertThat(DokumentResource.unsicher(vorschlag, sicherheit, new BigDecimal("0.5"))).isEmpty();
    }

    @Test
    @Tag("spec-09")
    @Tag("req-18.9")
    void lokalBereitstellungszeitpunktWirdImEingangskorbAusgegeben() {
        Instant bereitgestelltAm = Instant.parse("2026-11-07T23:30:00Z");
        Dokument dokument = new Dokument(UUID.randomUUID(), null, null, null, Instant.now(), "UPLOAD",
                List.of(), "NORMAL", null, "probe", DokumentStatus.EINGANGSKORB, null, null, null, null,
                false, null, 0, null, false, null, null, null, null, null, null, null, null, null, null,
                null, null, null, bereitgestelltAm);

        var antwort = DokumentResource.dtoImEingangskorb(dokument, new Benutzer("probe", Rolle.INHABER), JSON,
                List.of(), new BigDecimal("0.5"), Map.of(), List.of(), List.of());

        assertThat(antwort.lokalBereitgestelltAm()).isEqualTo(bereitgestelltAm);
    }

    @Test
    @Tag("spec-09")
    @Tag("req-18.9")
    void lokaleKlassifizierungsdatenSindNurImEingangskorbEnthalten() {
        Instant bereitgestelltAm = Instant.parse("2026-11-07T23:30:00Z");
        Dokument dokument = new Dokument(UUID.randomUUID(), null, null, null, Instant.now(), "UPLOAD",
                List.of(), "NORMAL", null, "probe", DokumentStatus.EINGANGSKORB, null, null, null, null,
                false, null, 0, null, false, null, null, null, null, null, null, null, null, null, null,
                null, null, null, bereitgestelltAm);

        var einzelabruf = DokumentResource.dto(dokument, new Benutzer("probe", Rolle.INHABER), JSON, List.of(),
                new BigDecimal("0.5"), List.of(), Map.of(), List.of());
        var eingangskorb = DokumentResource.dtoImEingangskorb(dokument,
                new Benutzer("probe", Rolle.INHABER), JSON, List.of(), new BigDecimal("0.5"), Map.of(),
                List.of(), List.of(), List.of(), ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand.WARTET);

        assertThat(einzelabruf.lokalBereitgestelltAm()).isNull();
        assertThat(einzelabruf.lokalerKlassifizierungszustand()).isNull();
        assertThat(eingangskorb.lokalBereitgestelltAm()).isEqualTo(bereitgestelltAm);
        assertThat(eingangskorb.lokalerKlassifizierungszustand())
                .isEqualTo(ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand.WARTET);
    }

    @Test
    void steuerVorschlaegeNurMitSteuerrechtInDokumentUndEingangskorb() {
        Dokument dokument = new Dokument(UUID.randomUUID(), null, null, null, Instant.now(), "UPLOAD",
                List.of(), "NORMAL", null, "probe", DokumentStatus.EINGANGSKORB, null, null, null, null,
                false, null, 0, null, false, null, null, null,
                "{\"titel\":\"Beleg\",\"qrCode\":{\"referenztyp\":\"QRR\"},"
                        + "\"steuerVorschlaege\":[{\"kategorieCode\":\"TEST\",\"betrag\":42}]}",
                "{\"titel\":1,\"steuerVorschlaege\":0}", null, null, null, null, null, null, null);
        for (Rolle rolle : Rolle.values()) {
            Benutzer benutzer = new Benutzer("probe", rolle);
            var detail = DokumentResource.dto(dokument, benutzer, JSON, List.of(), new BigDecimal("0.5"),
                    List.of(), Map.of(), List.of());
            var korb = DokumentResource.dtoImEingangskorb(dokument, benutzer, JSON, List.of(),
                    new BigDecimal("0.5"), Map.of(), List.of(), List.of());
            for (var antwort : List.of(detail, korb)) {
                assertThat(antwort.vorschlag().path("titel").asText()).isEqualTo("Beleg");
                assertThat(antwort.vorschlag().has("qrCode")).isFalse();
                assertThat(antwort.unsicher()).doesNotContain("qrCode");
                assertThat(antwort.vorschlag().has("steuerVorschlaege")).isEqualTo(rolle == Rolle.INHABER);
                assertThat(antwort.unsicher().contains("steuerVorschlaege")).isEqualTo(rolle == Rolle.INHABER);
            }
            assertThat(dokument.kiVorschlag()).contains("\"qrCode\"");
        }
    }

    @Test
    void webseitenFilterEntferntSteuerdatenOhneDenUrsprungZuAendern() throws Exception {
        JsonNode original = JSON.readTree("{\"titel\":\"Beleg\",\"steuerVorschlaege\":[{\"betrag\":42}]}");
        JsonNode bereinigt = SteuerVorschlagFilter.ohneSteuerdaten(original);
        assertThat(bereinigt.path("titel").asText()).isEqualTo("Beleg");
        assertThat(bereinigt.has("steuerVorschlaege")).isFalse();
        assertThat(original.has("steuerVorschlaege")).isTrue();
        JsonNode ungueltig = JSON.readTree("[]");
        assertThatThrownBy(() -> SteuerVorschlagFilter.ohneSteuerdaten(ungueltig))
                .isInstanceOf(IllegalStateException.class);
        assertThat(SteuerVorschlagFilter.ohneSteuerdaten(null)).isNull();
    }
}
