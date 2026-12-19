package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.WerkzeugAufruf;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Abbildung eines Werkzeugaufrufs auf {@link ChatEreignis.WerkzeugErgebnis}: Name, Parameter, Dokumente, Datenstand. */
class WerkzeugErgebnisseTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Instant JETZT = Instant.parse("2026-11-14T10:00:00Z");
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static ChatEreignis.WerkzeugErgebnis abbilden(String name, String argumente, String antwort) {
        return WerkzeugErgebnisse.abbilden(JSON, name, argumente, antwort, () -> JETZT);
    }

    @Test
    void suchtreffer() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("dokumente_suchen", "{\"frage\":\"Gondel\",\"anzahl\":5,\"neueste\":null}",
                "{\"treffer\":[{\"id\":\"" + A + "\",\"titel\":\"Rechnung A\",\"seiten\":\"7-8\","
                        + "\"aehnlichkeit\":0.87,\"auszug\":\"GEHEIMER TEXT\"},"
                        + "{\"id\":\"" + B + "\",\"titel\":\"Rechnung B\"}],\"gesamt\":2}");
        assertThat(e.name()).isEqualTo("dokumente_suchen");
        assertThat(e.parameter()).containsEntry("frage", "Gondel").containsEntry("anzahl", 5).doesNotContainKey("neueste");
        assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::id).containsExactly(A, B);
        assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::titel).containsExactly("Rechnung A", "Rechnung B");
        assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::seite).containsExactly("7-8", null);
        assertThat(WerkzeugAufruf.aus(e).aehnlichkeiten()).containsEntry(A, 0.87);
        assertThat(e.datenstand()).isEmpty();
        assertThat(e.suchweg()).isEqualTo("HYBRID");
        assertThat(e.toString()).doesNotContain("GEHEIMER TEXT");
    }

    @Test
    void suchwegSpiegeltVolltextRueckfallUndNeuesteSuche() {
        assertThat(abbilden("dokumente_suchen", "{\"neueste\":true}", "{\"treffer\":[]}")
                .suchweg()).isEqualTo("VOLLTEXT");
        assertThat(abbilden("dokumente_suchen", "{}", "{\"treffer\":[],\"degradiert\":true}")
                .suchweg()).isEqualTo("VOLLTEXT");
        assertThat(abbilden("wissen_index", "{}", "{\"treffer\":[]}")
                .suchweg()).isEqualTo("WISSENSSEITEN");
    }

    @Test
    void kontextstufeVerwendetAlleGeliefertenDokumenteUndSeiten() {
        var suche = abbilden("dokumente_suchen", "{}", """
                {"treffer":[{"id":"00000000-0000-0000-0000-000000000001","titel":"A","vertraulichkeit":"NORMAL"},
                {"id":"00000000-0000-0000-0000-000000000002","titel":"B","vertraulichkeit":"INTERN"}]}
                """);
        assertThat(WerkzeugAufruf.aus(suche).kontextstufe()).contains(ChatEreignis.Kontextstufe.INTERN);
        assertThat(abbilden("wissen_index", "{}", """
                {"treffer":[{"vertraulichkeit":"NORMAL"},{"vertraulichkeit":"INTERN"}]}
                """).kontextstufe()).contains(ChatEreignis.Kontextstufe.INTERN);
        assertThat(abbilden("wissen_seite_zeigen", "{}", """
                {"pfad":"konzepte/a","titel":"A","stand":"2026-11-14T10:00:00Z","quellen":[],"vertraulichkeit":"INTERN"}
                """).kontextstufe()).contains(ChatEreignis.Kontextstufe.INTERN);
        assertThat(abbilden("dokument_zeigen", "{}", """
                {"id":"00000000-0000-0000-0000-000000000001","titel":"A","vertraulichkeit":"PERSONAL"}
                """).kontextstufe()).contains(ChatEreignis.Kontextstufe.PERSONAL);
    }

    @Test
    void fehlendeOderUnbekannteStufeIstKeinVollstaendigerKontextnachweis() {
        assertThat(abbilden("dokumente_suchen", "{}", "{\"treffer\":[{\"id\":\"" + A + "\"}]}")
                .kontextstufe()).isEmpty();
        assertThat(abbilden("wissen_index", "{}", "{\"treffer\":[{\"vertraulichkeit\":\"UNBEKANNT\"}]}")
                .kontextstufe()).isEmpty();
        assertThat(abbilden("dokument_zeigen", "{}", "kein json").kontextstufe()).isEmpty();
        assertThat(abbilden("dokument_zeigen", "{}", "{\"fehler\":\"nicht gefunden\"}").kontextstufe())
                .contains(ChatEreignis.Kontextstufe.NORMAL);
        assertThat(abbilden("dokument_zeigen", "{}", "{\"fehler\":\"x\",\"inhalt\":\"Text\"}").kontextstufe())
                .isEmpty();
        assertThat(abbilden("wissen_seite_zeigen", "{}", "{\"vertraulichkeit\":\"NORMAL\"}").kontextstufe())
                .isEmpty();
        assertThat(abbilden("wissen_index", "{}", "{\"treffer\":[]}").kontextstufe())
                .contains(ChatEreignis.Kontextstufe.NORMAL);
    }

    @Test
    void seiteNurImGeprueftenFormatUebernehmen() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("dokumente_suchen", "{}",
                "{\"treffer\":[{\"id\":\"" + A + "\",\"titel\":\"A\",\"seiten\":\"7-8\"},"
                        + "{\"id\":\"" + B + "\",\"titel\":\"B\",\"seiten\":\"http://example.test\"}]}");

        assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::seite).containsExactly("7-8", null);
    }

    @Test
    void dokumentZeigen() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("dokument_zeigen", "{\"id\":\"" + A + "\"}",
                "{\"id\":\"" + A + "\",\"titel\":\"Rechnung A\",\"inhalt\":\"GEHEIMER TEXT\"}");
        assertThat(e.dokumente()).singleElement().satisfies(d -> {
            assertThat(d.id()).isEqualTo(A);
            assertThat(d.titel()).isEqualTo("Rechnung A");
        });
        assertThat(e.toString()).doesNotContain("GEHEIMER TEXT");
    }

    @Test
    void wissensseiteVerwendetMeistzitierteDirekteDokumenteOhneInhalt() {
        StringBuilder quellen = new StringBuilder();
        for (int i = 1; i <= 6; i++) {
            if (i > 1) quellen.append(',');
            quellen.append("{\"dokumentId\":\"00000000-0000-0000-0000-00000000000")
                    .append(i).append("\",\"titel\":\"Quelle ").append(i)
                    .append("\",\"seiten\":\"2-3\",\"anzahl\":").append(i).append('}');
        }
        quellen.append(",{\"dokumentId\":\"00000000-0000-0000-0000-000000000001\",")
                .append("\"titel\":\"Quelle 1\",\"seiten\":\"2-3\",\"anzahl\":10},")
                .append("{\"seite\":\"konzepte/anderes\",\"anzahl\":100}");
        var e = abbilden("wissen_seite_zeigen", "{}", "{\"pfad\":\"konzepte/a\",\"titel\":\"Wissen\","
                + "\"stand\":\"2026-11-14T10:00:00Z\",\"inhalt\":\"GEHEIMER TEXT\",\"quellen\":["
                + quellen + "]}");
        assertThat(e.wissen()).hasValueSatisfying(w -> {
            assertThat(w.pfad()).isEqualTo("konzepte/a");
            assertThat(w.stand()).isEqualTo(JETZT);
            assertThat(w.dokumente()).extracting(ChatEreignis.QuellDokument::titel)
                    .containsExactly("Quelle 1", "Quelle 6", "Quelle 5", "Quelle 4", "Quelle 3");
            assertThat(w.dokumente()).allSatisfy(d -> assertThat(d.seite()).isEqualTo("2-3"));
        });
        assertThat(WerkzeugAufruf.aus(e).dokumentIds()).containsExactly(
                new UUID(0, 1), new UUID(0, 2), new UUID(0, 3),
                new UUID(0, 4), new UUID(0, 5), new UUID(0, 6));
        assertThat(e.toString()).doesNotContain("GEHEIMER TEXT");
    }

    @Test
    void fristenMitDatenstandAusDemFormatDesWerkzeugs() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("fristen", "{\"von\":\"2071-01-01\",\"bis\":\"2071-12-31\"}",
                "{\"fristen\":[{\"datum\":\"31.03.2071\",\"dokument\":{\"id\":\"" + A + "\",\"titel\":\"Offerte\"}},"
                        + "{\"datum\":\"01.04.2071\",\"dokument\":{\"id\":\"" + A + "\",\"titel\":\"Offerte\"}}],"
                        + "\"gesamt\":2,\"datenstand\":{\"zeitpunkt\":\"14.11.2026 11:15\",\"anzahl\":2}}");
        assertThat(e.dokumente()).hasSize(1);
        assertThat(e.datenstand()).hasValueSatisfying(d -> {
            assertThat(d.belege()).isEqualTo(2);
            assertThat(d.zeitpunkt()).isEqualTo(Instant.parse("2026-11-14T10:15:00Z"));
        });
    }

    @Test
    void steueruebersichtLiefertDokumenteUndDatenstand() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("steuer_uebersicht", "{\"steuerjahr\":2025}",
                "{\"treffer\":[{\"id\":\"" + A + "\",\"titel\":\"Beleg\"}],"
                        + "\"datenstand\":{\"zeitpunkt\":\"14.11.2026 11:15\",\"anzahl\":1}}");
        assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::id).containsExactly(A);
        assertThat(e.datenstand()).hasValueSatisfying(d -> assertThat(d.belege()).isEqualTo(1));
    }

    @Test
    void finanzwerkzeugeErfassenBelegeNurBeiVollstaendigerSicht() throws Exception {
        for (String werkzeug : new String[]{"kennzahl", "offene_posten"}) {
            var e = FinanzWerkzeugTesthilfe.ergebnis(werkzeug, A);
            assertThat(e.dokumente()).extracting(ChatEreignis.QuellDokument::id).containsExactly(A);
            assertThat(e.sichtVollstaendig()).isTrue();
            assertThat(WerkzeugAufruf.aus(e).sichtVollstaendig()).isTrue();
        }
        assertThat(abbilden("kennzahl", "{}", """
                {"belegIds":[],"datenstand":{"anzahl":51},"fremdwaehrungAusgeschlossen":0}
                """).sichtVollstaendig()).isFalse();
        assertThat(abbilden("kennzahl", "{}", """
                {"belegIds":[],"datenstand":{"anzahl":0},"fremdwaehrungAusgeschlossen":1}
                """).sichtVollstaendig()).isFalse();
        assertThat(abbilden("kennzahl", "{}", """
                {"belegIds":[],"datenstand":{"anzahl":0},"fremdwaehrungAusgeschlossen":0}
                """).sichtVollstaendig()).isTrue();
        assertThat(abbilden("kennzahl", "{}", """
                {"belegIds":["ungueltig"],"datenstand":{"anzahl":1},"fremdwaehrungAusgeschlossen":0}
                """).sichtVollstaendig()).isFalse();
        assertThat(abbilden("offene_posten", "{}", """
                {"posten":[],"gesamt":51}
                """).sichtVollstaendig()).isFalse();
        assertThat(abbilden("offene_posten", "{}", """
                {"posten":[],"gesamt":0}
                """).sichtVollstaendig()).isTrue();
        assertThat(abbilden("offene_posten", "{}", """
                {"posten":[{"id":"ungueltig"}],"gesamt":1}
                """).sichtVollstaendig()).isFalse();
        assertThat(abbilden("kennzahl", "{}", "{\"fehler\":\"unbekannt\"}").sichtVollstaendig()).isFalse();
    }

    @Test
    void ungueltigerZeitpunktNimmtDieUhrDesAufrufs() {
        ChatEreignis.WerkzeugErgebnis e = abbilden("fristen", "{}", "{\"fristen\":[],\"datenstand\":{\"zeitpunkt\":\"?\",\"anzahl\":0}}");
        assertThat(e.datenstand()).hasValueSatisfying(d -> assertThat(d.zeitpunkt()).isEqualTo(JETZT));
    }

    @Test
    void fehlerUndKaputtesJsonErgebenKeineDokumente() {
        assertThat(abbilden("dokument_zeigen", "{\"id\":\"x\"}", "{\"fehler\":\"nicht gefunden\"}").dokumente()).isEmpty();
        assertThat(abbilden("fristen", "kein json", "kein json").dokumente()).isEmpty();
        assertThat(abbilden("fristen", "kein json", "kein json").parameter()).isEmpty();
        assertThat(abbilden("dokumente_suchen", "", "{\"treffer\":[{\"id\":\"keine-uuid\",\"titel\":\"X\"}]}").dokumente())
                .isEmpty();
    }
}
