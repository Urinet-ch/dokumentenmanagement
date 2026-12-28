package ch.urinet.archiv.protokoll.adapter.out.persistence;

import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spec 15, Aufgabe 50.4 (Req 6.2, OD-7): Details eines Eintrags {@code SUCHEN} nur mit Modus, Seite und Trefferzahl. */
class SuchenProtokollTest {

    @Test
    void serialisiertNurModusSeiteUndTreffer() throws Exception {
        String text = JdbcZugriffProtokoll.json(ProtokollDetails.suche(new ProtokollDetails.Suche("volltext", 2, 17)));
        var json = new ObjectMapper().readTree(text);
        List<String> felder = new java.util.ArrayList<>();
        json.fieldNames().forEachRemaining(felder::add);
        assertThat(felder).containsExactlyInAnyOrder("modus", "seite", "treffer");
        assertThat(json.path("modus").asText()).isEqualTo("volltext");
        assertThat(json.path("seite").asInt()).isEqualTo(2);
        assertThat(json.path("treffer").asInt()).isEqualTo(17);
    }

    @Test
    void nurBekannteModiUndKeineNegativenZahlen() {
        assertThat(ProtokollDetails.suche(new ProtokollDetails.Suche("hybrid", 0, 0)).leer()).isFalse();
        assertThatThrownBy(() -> new ProtokollDetails.Suche("Rechnung Muster AG", 0, 1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("Muster");
        assertThatThrownBy(() -> new ProtokollDetails.Suche("volltext", -1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.Suche("volltext", 0, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProtokollDetails.suche(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void sucheBleibtBeimKanalErhalten() {
        var suche = new ProtokollDetails.Suche("hybrid", 0, 3);
        assertThat(ProtokollDetails.suche(suche).mitKanal(ProtokollDetails.KANAL_CHAT).suche()).isEqualTo(suche);
    }

    @Test
    void protokolleinsichtEnthaeltNurFilterartenUndTrefferzahl() throws Exception {
        var einsicht = new ProtokollDetails.ProtokollEinsicht(true, false, true, true, false, 2, 17);
        var details = ProtokollDetails.protokollEinsicht(einsicht);
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));
        assertThat(json.size()).isEqualTo(1);
        var filter = json.path("protokollEinsicht");
        assertThat(filter.size()).isEqualTo(8);
        assertThat(filter.path("von").asBoolean()).isTrue();
        assertThat(filter.path("bis").asBoolean()).isFalse();
        assertThat(filter.path("benutzer").asBoolean()).isTrue();
        assertThat(filter.path("dokument").asBoolean()).isTrue();
        assertThat(filter.path("aktion").asBoolean()).isFalse();
        assertThat(filter.path("seite").asInt()).isEqualTo(2);
        assertThat(filter.path("treffer").asLong()).isEqualTo(17);
        assertThat(filter.path("export").asBoolean()).isFalse();
        assertThat(details.mitKanal(ProtokollDetails.KANAL_CHAT).protokollEinsicht()).isEqualTo(einsicht);
        assertThatThrownBy(() -> new ProtokollDetails.ProtokollEinsicht(false, false, false, false, false, -1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ProtokollDetails.ProtokollEinsicht(false, false, false, false, false, 0, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void auskunftIstImProtokollOhneKennungMarkiert() throws Exception {
        var einsicht = new ProtokollDetails.ProtokollEinsicht(false, false, true, false, false, 0, 3, true);
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(ProtokollDetails.protokollEinsicht(einsicht)));
        assertThat(json.path("protokollEinsicht").path("export").asBoolean()).isTrue();
        assertThat(json.toString()).doesNotContain("personenkennung");
    }

    @Test
    void serialisiertProtokolleinsichtUndPruefsummenabfrageGemeinsam() throws Exception {
        var details = new ProtokollDetails(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, new ProtokollDetails.ProtokollEinsicht(true, false, false, false, false, 0, 1),
                new ProtokollDetails.PruefsummenAbfrage(2, 1));

        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));

        assertThat(json.path("protokollEinsicht").path("treffer").asInt()).isEqualTo(1);
        assertThat(json.path("angefragt").asInt()).isEqualTo(2);
        assertThat(json.path("treffer").asInt()).isEqualTo(1);
    }

    @Test
    void tailnetLoginWirdZusammenMitSuchdetailsSerialisiert() throws Exception {
        var details = ProtokollDetails.suche(new ProtokollDetails.Suche("volltext", 0, 1))
                .mitTailnetLogin("probe@example.invalid");
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));
        assertThat(json.path("tailnetLogin").asText()).isEqualTo("probe@example.invalid");
        assertThat(json.path("treffer").asInt()).isEqualTo(1);
        assertThat(details.mitKanal(ProtokollDetails.KANAL_CHAT).tailnetLogin()).isEqualTo("probe@example.invalid");
    }

    @Test
    void tailnetLoginErhaeltPruefsummenangaben() throws Exception {
        var details = ProtokollDetails.pruefsummenAbfrage(2, 1).mitTailnetLogin("probe@example.invalid")
                .mitKanal(ProtokollDetails.KANAL_CHAT);
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));
        assertThat(json.path("tailnetLogin").asText()).isEqualTo("probe@example.invalid");
        assertThat(json.path("angefragt").asInt()).isEqualTo(2);
        assertThat(json.path("treffer").asInt()).isEqualTo(1);
    }

    @Test
    void tailnetLoginErhaeltProtokolleinsicht() throws Exception {
        var einsicht = new ProtokollDetails.ProtokollEinsicht(true, false, false, false, false, 0, 1);
        var details = ProtokollDetails.protokollEinsicht(einsicht).mitTailnetLogin("probe@example.invalid")
                .mitKanal(ProtokollDetails.KANAL_CHAT);
        var json = new ObjectMapper().readTree(JdbcZugriffProtokoll.json(details));
        assertThat(details.protokollEinsicht()).isEqualTo(einsicht);
        assertThat(json.path("protokollEinsicht").path("treffer").asInt()).isEqualTo(1);
        assertThat(json.path("tailnetLogin").asText()).isEqualTo("probe@example.invalid");
    }
}
