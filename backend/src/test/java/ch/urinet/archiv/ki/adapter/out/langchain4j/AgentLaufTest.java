package ch.urinet.archiv.ki.adapter.out.langchain4j;

import ch.urinet.archiv.ki.application.chat.ChatAbbruch;
import ch.urinet.archiv.ki.application.chat.ChatAnfrage;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.ChatRolle;
import ch.urinet.archiv.ki.domain.chat.VerlaufEintrag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.request.json.JsonStringSchema;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stand eines Durchgangs: Gesprächsspeicher aus dem Verlauf, Tokens, genau ein Ende, nichts nach Abbruch. */
class AgentLaufTest {

    private final List<ChatEreignis> ereignisse = new ArrayList<>();
    private final ChatAbbruch abbruch = new ChatAbbruch();

    private AgentLauf lauf(List<VerlaufEintrag> verlauf, int fenster) {
        Benutzer benutzer = new Benutzer("u1", Rolle.INHABER);
        ChatAnfrage anfrage = new ChatAnfrage(new MandantCode("urinet"), benutzer, Sichtregel.fuer(benutzer),
                Optional.empty(), "UriNet", "Frage", verlauf);
        return new AgentLauf(UUID.randomUUID(), anfrage, ereignisse::add, abbruch, fenster);
    }

    private static List<VerlaufEintrag> verlauf(int nachrichten) {
        List<VerlaufEintrag> liste = new ArrayList<>();
        for (int i = 0; i < nachrichten; i++) {
            liste.add(new VerlaufEintrag(i % 2 == 0 ? ChatRolle.BENUTZER : ChatRolle.ASSISTENT, "N" + i));
        }
        return liste;
    }

    @Test
    void speicherBeginntMitDemVerlaufNurFragenUndAntworten() {
        List<ChatMessage> nachrichten = lauf(verlauf(4), 10).speicher().messages();
        assertThat(nachrichten).hasSize(4);
        assertThat(nachrichten.get(0)).isInstanceOf(UserMessage.class);
        assertThat(nachrichten.get(1)).isInstanceOf(AiMessage.class);
        assertThat(((AiMessage) nachrichten.get(1)).hasToolExecutionRequests()).isFalse();
    }

    @Test
    void hoechstensDasFensterDerLetztenNachrichtenUndBeginntMitEinerFrage() {
        // 14 Nachrichten, Fenster 10: die letzten 10 sind N4 (Frage) bis N13 (Antwort)
        List<ChatMessage> nachrichten = lauf(verlauf(14), 10).speicher().messages();
        assertThat(nachrichten).hasSize(10);
        assertThat(((UserMessage) nachrichten.getFirst()).singleText()).isEqualTo("N4");
        // 13 Nachrichten, Fenster 10: die letzten 10 beginnen mit einer Antwort (N3), die entfällt
        assertThat(lauf(verlauf(13), 10).speicher().messages()).hasSize(9);
    }

    @Test
    void endeMeldetDieSummeUndNurEinmal() {
        AgentLauf lauf = lauf(List.of(), 10);
        lauf.tokens(100, 20);
        lauf.tokens(150, 30);
        lauf.ende();
        lauf.ende();
        lauf.ausfall("Spaet");
        lauf.melden(new ChatEreignis.Text("zu spät"));
        assertThat(ereignisse).containsExactly(new ChatEreignis.Ende(250, 50));
    }

    @Test
    void nachEinemAusfallKeinEndeUndKeinText() {
        AgentLauf lauf = lauf(List.of(), 10);
        lauf.ausfall("IOException");
        lauf.ende();
        lauf.melden(new ChatEreignis.Text("zu spät"));
        assertThat(ereignisse).containsExactly(new ChatEreignis.Ausfall("IOException"));
    }

    @Test
    void nachDemAbbruchMeldetNichtsMehrUndWartenEndet() throws Exception {
        AgentLauf lauf = lauf(List.of(), 10);
        abbruch.setzen();
        lauf.melden(new ChatEreignis.Text("x"));
        lauf.ende();
        lauf.warten(Duration.ofSeconds(5));
        assertThat(ereignisse).isEmpty();
    }

    @Test
    void wartenEndetMitAusfallNachDerGesamtfrist() throws Exception {
        AgentLauf lauf = lauf(List.of(), 10);
        lauf.warten(Duration.ofMillis(100));
        assertThat(ereignisse).containsExactly(new ChatEreignis.Ausfall("Zeitueberschreitung"));
    }

    @Test
    void rundenZaehlenHoch() {
        AgentLauf lauf = lauf(List.of(), 10);
        assertThat(lauf.runde()).isZero();
        assertThat(lauf.rundeBeginnt()).isEqualTo(1);
        assertThat(lauf.rundeBeginnt()).isEqualTo(2);
        assertThat(lauf.runde()).isEqualTo(2);
        assertThat(lauf.tokens()).containsExactly(0, 0);
    }

    @Test
    void werkzeugAnfragenZaehlenUeberRundenUndLehnenEineZuGrosseAntwortAb() {
        AgentLauf lauf = lauf(List.of(), 10);
        assertThat(lauf.werkzeugAnfragenZulassen(3, 5)).isTrue();
        assertThat(lauf.werkzeugAnfragenZulassen(3, 5)).isFalse();
        assertThat(lauf.werkzeugAnfragenZulassen(2, 5)).isTrue();
        assertThat(lauf.werkzeugAnfragenZulassen(1, 5)).isFalse();
    }

    @Test
    void eingabeschaetzungUmfasstAuchVerlaufUndWerkzeugbeschreibungen() {
        String text = "Zeig mir bitte die letzte passende Offerte für den Kunden «Muster AG».";
        String beschreibung = "Durchsucht veröffentlichte Dokumente anhand von Suchbegriffen und liefert passende Quellen."
                .repeat(4);
        String schemaBeschreibung = "Suchbegriffe und Kontext".repeat(4);
        var schema = JsonObjectSchema.builder()
                .addProperty("frage", JsonStringSchema.builder().description(schemaBeschreibung).build())
                .build();
        var werkzeug = ToolSpecification.builder().name("dokumente_suchen").description(beschreibung)
                .parameters(schema).build();
        var nachrichten = List.<ChatMessage>of(SystemMessage.from("Beantworte Fragen zu veröffentlichten Dokumenten mit Quellen."),
                UserMessage.from(text), AiMessage.from("Ich suche in den freigegebenen Dokumenten."));
        var anfrageOhneWerkzeug = ChatRequest.builder().messages(nachrichten).build();
        var anfrage = ChatRequest.builder().messages(nachrichten)
                .toolSpecifications(List.of(werkzeug)).build();
        long bisherigeSchaetzung = 1024L + 2L * anfrage.toString().getBytes(StandardCharsets.UTF_8).length;
        AgentLauf mitWerkzeug = lauf(List.of(), 10);
        AgentLauf ohneWerkzeug = lauf(List.of(), 10);
        mitWerkzeug.oeffentlicheAbrechnungAktivieren();
        ohneWerkzeug.oeffentlicheAbrechnungAktivieren();

        assertThat(mitWerkzeug.modellGestartet(anfrage)).isTrue();
        assertThat(ohneWerkzeug.modellGestartet(anfrageOhneWerkzeug)).isTrue();
        assertThat(mitWerkzeug.ausstehendeEingabe()).isGreaterThanOrEqualTo(bisherigeSchaetzung);
        assertThat(mitWerkzeug.ausstehendeEingabe() - ohneWerkzeug.ausstehendeEingabe())
                .isGreaterThan(utf8Bytes(werkzeug.name()) + utf8Bytes(beschreibung) + utf8Bytes(schemaBeschreibung));
    }

    private static int utf8Bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    @Test
    void nachDerGesamtfristWirdDerLaufendeModellaufrufBeendetUndDerDurchgangIstBeendet() throws Exception {
        AgentLauf lauf = lauf(List.of(), 10);
        java.util.concurrent.atomic.AtomicInteger abgebrochen = new java.util.concurrent.atomic.AtomicInteger();
        lauf.handle(new dev.langchain4j.model.chat.response.StreamingHandle() {
            @Override
            public void cancel() {
                abgebrochen.incrementAndGet();
            }

            @Override
            public boolean isCancelled() {
                return abgebrochen.get() > 0;
            }
        });
        lauf.warten(Duration.ofMillis(100));
        assertThat(ereignisse).containsExactly(new ChatEreignis.Ausfall("Zeitueberschreitung"));
        assertThat(abgebrochen.get()).isEqualTo(1);
        assertThat(lauf.beendet()).isTrue();
    }
}
