package ch.urinet.archiv.integration;

import io.restassured.builder.ResponseBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OeffentlicherChatSchritteTest {
    @Test
    void entferntNurDieZufaelligeGespraechsIdAusDerGeprueftenAntwort() {
        String sauber = """
                data:{"gespraechId":"79bccd1d-0879-429d-a65c-e9ea500fcc3c","meldung":"Nicht verfügbar"}
                """;
        assertThat(OeffentlicherChatSchritte.ohneZufaelligeKennungen(sauber)).doesNotContain("500");

        String antwort = """
                data:{"gespraechId":"79bccd1d-0879-429d-a65c-e9ea500fcc3c","meldung":"HTTP 500: simuliert"}
                """;
        assertThat(OeffentlicherChatSchritte.ohneZufaelligeKennungen(antwort))
                .contains("\"gespraechId\":\"-\"")
                .contains("HTTP 500: simuliert")
                .doesNotContain("79bccd1d-0879-429d-a65c-e9ea500fcc3c");
    }

    @Test
    void fehlermeldungNenntNurRundeUndStreamzustand() {
        var antwort = new ResponseBuilder().setStatusCode(200)
                .setBody("Frage privat; Antwort privat; Schlüssel privat; event:fehler").build();

        assertThatThrownBy(() -> OeffentlicherChatSchritte.pruefeParalleleAntwort(antwort, 3))
                .hasMessageContaining("Runde 3")
                .hasMessageContaining("Streamzustand")
                .satisfies(e -> assertThat(e.getMessage())
                        .doesNotContain("Frage privat", "Antwort privat", "Schlüssel privat"));
    }

    @Test
    void fehlermeldungZumHttpStatusEnthaeltKeinenAntwortinhalt() {
        var antwort = new ResponseBuilder().setStatusCode(503)
                .setBody("Frage privat; Antwort privat; Schlüssel privat").build();

        assertThatThrownBy(() -> OeffentlicherChatSchritte.pruefeParalleleAntwort(antwort, 4))
                .hasMessageContaining("Runde 4")
                .hasMessageContaining("HTTP-Status")
                .satisfies(e -> assertThat(e.getMessage())
                        .doesNotContain("Frage privat", "Antwort privat", "Schlüssel privat"));
    }
}
