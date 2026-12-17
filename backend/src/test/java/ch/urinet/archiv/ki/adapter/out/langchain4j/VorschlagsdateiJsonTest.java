package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.adapter.out.vorschlag.VorschlagsdateiJson;
import ch.urinet.archiv.ki.domain.ArtEintrag;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.steuer.domain.SteuerBereich;
import ch.urinet.archiv.steuer.domain.SteuerKategorie;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VorschlagsdateiJsonTest {
    private static final String HASH = "a".repeat(64);
    private static final String DATEI = """
            {"format":"urinet-vorschlag-v1","sha256":"%s","modell":"test",
             "felder":{"art":{"wert":"LIEFERANTENBELEG","sicherheit":0.95},"tags":{"wert":["a"]},
             "zusatz.beispiel":{"wert":5},"klassifikationen.thema":{"wert":["a"],"sicherheit":null}}}
            """.formatted(HASH);

    @Test
    void modellantwortUndDateiErgebenDenselbenRohvorschlag() {
        ArtEintrag art = new ArtEintrag("LIEFERANTENBELEG", "Beleg", null, "NORMAL", List.of("finanz"),
                false, true, List.of(), null, null, List.of(), null, 0,
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}",
                Map.of(), List.of(), Map.of());
        var steuerkategorien = List.of(new SteuerKategorie("AKTIV", "Aktiv", SteuerBereich.PRIVAT, "v1"));
        assertThat(ErfassungAntwortSchema.json(List.of(art), List.of(), steuerkategorien))
                .contains("steuerVorschlaege");
        assertThat(ErfassungAntwortSchema.json(List.of(art), List.of(), List.of()))
                .doesNotContain("steuerVorschlaege");
        Rohvorschlag roh = LangChain4jKiAdapter.roh("""
                {"art":"LIEFERANTENBELEG","titel":"Beleg","datum":"2026-01-01","partnerName":"Beispiel",
                 "partnerUid":"CHE-000.000.000","partnerIban":"CH0000000000000000000","partnerEmail":"a@example.test",
                 "belegnummer":"F0003","richtung":"AUSGABE","betrag":12.50,"waehrung":"CHF",
                 "faelligkeit":null,"qrReferenz":"123","vertraulichkeit":"NORMAL","tags":["a"],
                 "zusatz.beispiel":5,"zusatz.zahl":0.12345678901234567,"klassifikationen.thema":["a"],
                 "sicherheit":{"art":0.95,"titel":0.8,"partnerName":0.7,"zusatz.beispiel":0.6,
                 "klassifikationen.thema":0.4}}
                """);
        byte[] datei = VorschlagsdateiJson.schreiben(Vorschlagsdatei.aus(HASH, "test", roh));
        assertThat(VorschlagsdateiJson.lesen(datei).rohvorschlag()).isEqualTo(roh);
    }

    @Test
    void fehlendeUndNullwerteSindZulaessig() {
        var datei = VorschlagsdateiJson.lesen(DATEI.getBytes(StandardCharsets.UTF_8));
        assertThat(datei.rohvorschlag().art()).isEqualTo("LIEFERANTENBELEG");
        assertThat(datei.rohvorschlag().dynamischeWerte()).containsEntry("zusatz.beispiel", 5);
        assertThat(datei.rohvorschlag().dynamischeSicherheit()).isEmpty();
        assertThat(VorschlagsdateiJson.lesen(VorschlagsdateiJson.schreiben(datei)).rohvorschlag())
                .isEqualTo(datei.rohvorschlag());
    }

    @Test
    void groessengrenzeGiltFuerUtf8Bytes() {
        String basis = DATEI.replace("\"test\"", "\"é\"");
        byte[] inhalt = basis.getBytes(StandardCharsets.UTF_8);
        String passend = basis + " ".repeat(Vorschlagsdatei.MAX_BYTES - inhalt.length);
        assertThat(passend.getBytes(StandardCharsets.UTF_8)).hasSize(Vorschlagsdatei.MAX_BYTES);
        assertThat(VorschlagsdateiJson.lesen(passend.getBytes(StandardCharsets.UTF_8)).modell()).isEqualTo("é");
        assertThatThrownBy(() -> VorschlagsdateiJson.lesen((passend + " ").getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dezimalwerteBleibenGenauUndEinZeichenAlsModellIstGueltig() {
        String json = DATEI.replace("\"test\"", "\" \"")
                .replace("\"sicherheit\":0.95", "\"sicherheit\":0.1234567890123456789")
                .replace("\"art\":", "\"betrag\":{\"wert\":0.1234567890123456789},\"art\":");
        var roh = VorschlagsdateiJson.lesen(json.getBytes(StandardCharsets.UTF_8)).rohvorschlag();
        assertThat(roh.betrag()).isEqualByComparingTo("0.1234567890123456789");
        assertThat(roh.sicherheit().get(Feld.ART)).isEqualByComparingTo("0.1234567890123456789");
    }

    @Test
    void unzulaessigeSicherheitenGehenBeimSchreibenNichtVerloren() {
        var roh = new Rohvorschlag(null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, List.of(), Map.of(Feld.QR_REFERENZ, BigDecimal.ONE));
        assertThatThrownBy(() -> Vorschlagsdatei.aus(HASH, "test", roh))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fehlerhafteFormateWerdenOhneInhalteAbgelehnt() {
        List<String> ungueltig = List.of(
                DATEI.replace("urinet-vorschlag-v1", "v2"),
                DATEI.replace(HASH, "A".repeat(64)),
                DATEI.replace("\"modell\":\"test\"", "\"modell\":\"\""),
                DATEI.replace("\"modell\":\"test\"", "\"modell\":\"" + "x".repeat(101) + "\""),
                DATEI.replace("\"felder\":", "\"fremd\":1,\"felder\":"),
                DATEI.replace("\"felder\":", "\"modell\":\"test\",\"felder\":"),
                DATEI.replace("\"art\":", "\"fremd\":{},\"art\":"),
                DATEI.replace("\"art\":", "\"zusatz.BAD\":{},\"art\":"),
                DATEI.replace("\"wert\":\"LIEFERANTENBELEG\"", "\"wert\":42"),
                DATEI.replace("\"sicherheit\":0.95", "\"sicherheit\":\"\""),
                DATEI.replace("\"sicherheit\":0.95", "\"sicherheit\":1.01"),
                DATEI.replace("\"sicherheit\":0.95", "\"sicherheit\":-0.01"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"tags\":{\"wert\":[\"a\"],\"sicherheit\":0.5}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"tags\":{\"wert\":[\"a\"],\"sicherheit\":null}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"tags\":{\"wert\":[3]}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"partnerIban\":{\"wert\":\"a\",\"sicherheit\":0}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"partnerUid\":{\"sicherheit\":0}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"partnerEmail\":{\"sicherheit\":0}"),
                DATEI.replace("\"tags\":{\"wert\":[\"a\"]}", "\"qrReferenz\":{\"sicherheit\":0}"),
                DATEI.replace("\"wert\":\"LIEFERANTENBELEG\"", "\"wert\":\"LIEFERANTENBELEG\",\"extra\":1"),
                DATEI + "{}",
                "x".repeat(Vorschlagsdatei.MAX_BYTES + 1));
        for (String json : ungueltig) {
            assertThatThrownBy(() -> VorschlagsdateiJson.lesen(json.getBytes(StandardCharsets.UTF_8)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("Vorschlagsdatei ungültig:")
                    .hasMessageNotContaining("LIEFERANTENBELEG");
        }
        assertThatThrownBy(() -> VorschlagsdateiJson.lesen(new byte[]{(byte) 0xff}))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Zeichencodierung");
    }
}
