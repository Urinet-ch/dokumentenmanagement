package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.ki.domain.chat.ChatAusgabe;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class ChatSteuerDurchgangTest {
    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final Benutzer BENUTZER = new Benutzer("test", Rolle.INHABER);

    @Test
    void steuerdurchgangWirdNichtGespeichertUndHatKeineBewertbareNachricht() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) -> {
            ausgabe.accept(new ChatEreignis.WerkzeugStart("steuer_uebersicht"));
            ausgabe.accept(new ChatEreignis.Text("Synthetische Steuerantwort"));
            ausgabe.accept(new ChatEreignis.Ende(2, 1));
        }, aufrufe, false);
        assertThat(aufrufe).containsExactly("steuerwerkzeugVormerken");
        assertThat(ausgaben).last().isInstanceOfSatisfying(ChatAusgabe.FertigOhneNachricht.class,
                fertig -> assertThat(fertig.laufId()).isNotNull());
    }

    @Test
    void steuerergebnisOhneStartMeldetDieSperreVorWeiteremText() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) -> {
            ausgabe.accept(new ChatEreignis.WerkzeugErgebnis("steuer_uebersicht", Map.of(), List.of(), Optional.empty()));
            ausgabe.accept(new ChatEreignis.Text("Antwort"));
            ausgabe.accept(new ChatEreignis.Ende(2, 1));
        }, aufrufe, false);
        assertThat(aufrufe).containsExactly("steuerwerkzeugVormerken");
        assertThat(ausgaben).hasSize(4);
        assertThat(ausgaben.getFirst()).isEqualTo(new ChatAusgabe.Werkzeug("steuer_uebersicht"));
        assertThat(ausgaben.get(1)).isEqualTo(new ChatAusgabe.Text("Antwort"));
        assertThat(ausgaben.getLast()).isInstanceOf(ChatAusgabe.FertigOhneNachricht.class);
    }

    @Test
    void steuerergebnisOhneStartBeiFehlgeschlagenerVormerkungWirdNichtGemeldet() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) ->
            ausgabe.accept(new ChatEreignis.WerkzeugErgebnis("steuer_uebersicht", Map.of(), List.of(), Optional.empty())),
                aufrufe, true);
        assertThat(aufrufe).containsExactly("steuerwerkzeugVormerken");
        assertThat(ausgaben).singleElement().isInstanceOf(ChatAusgabe.Fehler.class);
    }

    @Test
    void fehlerBeiVormerkungFuehrtNieZurPersistenz() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) -> {
            ausgabe.accept(new ChatEreignis.WerkzeugStart("steuer_uebersicht"));
            throw new AssertionError("Werkzeug darf nicht ausgeführt werden");
        }, aufrufe, true);
        assertThat(aufrufe).containsExactly("steuerwerkzeugVormerken");
        assertThat(ausgaben).last().isInstanceOf(ChatAusgabe.Fehler.class);
    }

    @Test
    void erneuterWerkzeugstartNachFehlgeschlagenerVormerkungBleibtGesperrt() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) -> {
            try {
                ausgabe.accept(new ChatEreignis.WerkzeugStart("steuer_uebersicht"));
            } catch (IllegalStateException erwartet) {
                // Ein Agent darf einen fehlgeschlagenen Werkzeugstart nicht umgehen.
            }
            ausgabe.accept(new ChatEreignis.WerkzeugStart("steuer_uebersicht"));
            throw new AssertionError("Werkzeug darf nicht ausgeführt werden");
        }, aufrufe, true);
        assertThat(aufrufe).containsExactly("steuerwerkzeugVormerken", "steuerwerkzeugVormerken");
        assertThat(ausgaben).last().isInstanceOf(ChatAusgabe.Fehler.class);
    }

    @Test
    void normalerDurchgangWirdNachAbschlussGespeichert() throws Exception {
        List<String> aufrufe = new ArrayList<>();
        List<ChatAusgabe> ausgaben = ausfuehren((anfrage, ausgabe, abbruch) -> {
            assertThat(aufrufe).isEmpty();
            ausgabe.accept(new ChatEreignis.Text("Antwort"));
            ausgabe.accept(new ChatEreignis.Ende(2, 1));
        }, aufrufe, false);
        assertThat(aufrufe).containsExactly("durchgangSpeichern");
        assertThat(ausgaben).last().isInstanceOf(ChatAusgabe.Fertig.class);
    }

    private List<ChatAusgabe> ausfuehren(ChatAgentPort agent, List<String> aufrufe, boolean vormerkungScheitert)
            throws Exception {
        ChatSpeicher speicher = (ChatSpeicher) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ChatSpeicher.class}, (proxy, methode, args) -> {
                    aufrufe.add(methode.getName());
                    if (vormerkungScheitert && methode.getName().equals("steuerwerkzeugVormerken")) {
                        throw new IllegalStateException("Test");
                    }
                    return switch (methode.getName()) {
                        case "steuerwerkzeugVormerken" -> null;
                        case "durchgangSpeichern" -> 42L;
                        default -> throw new AssertionError(methode.getName());
                    };
                });
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                assertThat(code).isEqualTo(MANDANT);
                return arbeit.get();
            }
        };
        ChatGrenzen grenzen = new ChatGrenzen(1, 1);
        ChatFragen fragen = new ChatFragen(agent, speicher, grenzen, kontext, null, null, null, null, null, 100);
        ChatAnfrage anfrage = new ChatAnfrage(MANDANT, BENUTZER, Sichtregel.fuer(BENUTZER), Optional.empty(),
                "Test", "Synthetische Frage", List.of());
        var annahme = new ChatFragen.Annahme(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), anfrage,
                grenzen.belegen(MANDANT, BENUTZER.id()).orElseThrow(), List.of(), null);
        List<ChatAusgabe> ausgaben = new ArrayList<>();
        CompletableFuture<Void> fertig = new CompletableFuture<>();
        try {
            fragen.starten(annahme, ausgabe -> {
                if (ausgabe instanceof ChatAusgabe.Werkzeug) {
                    assertThat(aufrufe).contains("steuerwerkzeugVormerken");
                }
                ausgaben.add(ausgabe);
                if (ausgabe.letzte()) fertig.complete(null);
            }, new ChatAbbruch());
            fertig.get(10, TimeUnit.SECONDS);
            return ausgaben;
        } finally {
            fragen.beenden();
        }
    }
}
