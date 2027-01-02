package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import ch.urinet.archiv.ki.domain.chat.ChatBewertung;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Speichert Bewertungen ausschliesslich über den ChatSpeicher-Port. */
class ChatBewertungenTest {

    private static final long NACHRICHT_ID = 42;
    private static final String BENUTZER = "benutzer-1";

    @Test
    void neueBewertungSetztErstellzeitUndReichtBenutzerUndNachrichtenIdWeiter() {
        AufzeichnenderChatSpeicher speicher = new AufzeichnenderChatSpeicher(true, Optional.empty(),
                OptionalLong.empty());
        Instant vor = Instant.now();

        ChatBewertung gespeichert = new ChatBewertungen(speicher.port())
                .speichern(NACHRICHT_ID, BENUTZER, 4, ChatBewertung.Grund.QUELLE, "Hinweis");

        Instant nach = Instant.now();
        assertThat(gespeichert.erstellt()).isBetween(vor, nach);
        assertThat(gespeichert.geaendert()).isEqualTo(gespeichert.erstellt());
        assertThat(speicher.aufzeichnungen()).containsExactly(
                new Aufruf("bewertbareAntwortSperren", List.of(NACHRICHT_ID, BENUTZER)),
                new Aufruf("bewertungVersuchRegistrieren", List.of(BENUTZER, gespeichert.geaendert(),
                        ChatBewertungen.MAX_JE_STUNDE,
                        gespeichert.geaendert().minus(Duration.ofHours(1)))),
                new Aufruf("bewertung", List.of(NACHRICHT_ID, BENUTZER)),
                new Aufruf("bewertungSpeichern", List.of(gespeichert, BENUTZER)));
    }

    @Test
    void geaenderteBewertungBewahrtErstellzeit() {
        Instant erstellt = Instant.parse("2026-12-01T10:00:00Z");
        ChatBewertung bestehend = new ChatBewertung(NACHRICHT_ID, 2, ChatBewertung.Grund.FALSCH, null,
                erstellt, erstellt);
        AufzeichnenderChatSpeicher speicher = new AufzeichnenderChatSpeicher(true, Optional.of(bestehend),
                OptionalLong.empty());

        ChatBewertung aktualisiert = new ChatBewertungen(speicher.port())
                .speichern(NACHRICHT_ID, BENUTZER, 5, null, null);

        assertThat(aktualisiert.erstellt()).isEqualTo(erstellt);
        assertThat(aktualisiert.geaendert()).isAfter(erstellt);
        assertThat(speicher.aufzeichnungen()).contains(
                new Aufruf("bewertung", List.of(NACHRICHT_ID, BENUTZER)),
                new Aufruf("bewertungSpeichern", List.of(aktualisiert, BENUTZER)));
    }

    @Test
    void nichtBewertbareAntwortWirdNichtGespeichert() {
        AufzeichnenderChatSpeicher speicher = new AufzeichnenderChatSpeicher(false, Optional.empty(),
                OptionalLong.empty());

        assertThatThrownBy(() -> new ChatBewertungen(speicher.port())
                .speichern(NACHRICHT_ID, BENUTZER, 4, null, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(speicher.aufzeichnungen()).containsExactly(
                new Aufruf("bewertbareAntwortSperren", List.of(NACHRICHT_ID, BENUTZER)));
    }

    @Test
    void ungueltigeBewertungWirdNichtGespeichert() {
        AufzeichnenderChatSpeicher speicher = new AufzeichnenderChatSpeicher(true, Optional.empty(),
                OptionalLong.empty());

        assertThatThrownBy(() -> new ChatBewertungen(speicher.port())
                .speichern(NACHRICHT_ID, BENUTZER, 6, null, null))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));

        assertThat(speicher.aufzeichnungen()).containsExactly(
                new Aufruf("bewertbareAntwortSperren", List.of(NACHRICHT_ID, BENUTZER)));
    }

    @Test
    void erreichteAnfragegrenzeVerhindertSpeichern() {
        AufzeichnenderChatSpeicher speicher = new AufzeichnenderChatSpeicher(true, Optional.empty(),
                OptionalLong.of(17));

        assertThatThrownBy(() -> new ChatBewertungen(speicher.port())
                .speichern(NACHRICHT_ID, BENUTZER, 4, null, null))
                .isInstanceOfSatisfying(ZuVieleAnfragen.class, fehler -> {
                    assertThat(fehler.grund()).isEqualTo(ZuVieleAnfragen.Grund.CHAT_BEWERTUNGEN);
                    assertThat(fehler.wartezeitSekunden()).isEqualTo(17);
                });

        assertThat(speicher.aufzeichnungen()).hasSize(2)
                .extracting(Aufruf::methode)
                .containsExactly("bewertbareAntwortSperren", "bewertungVersuchRegistrieren");
        assertThat(speicher.aufzeichnungen().get(1).argumente().get(0)).isEqualTo(BENUTZER);
    }

    private record Aufruf(String methode, List<Object> argumente) {
    }

    private static final class AufzeichnenderChatSpeicher {
        private final boolean bewertbar;
        private final Optional<ChatBewertung> bestehend;
        private final OptionalLong wartezeit;
        private final List<Aufruf> aufzeichnungen = new ArrayList<>();
        private final ChatSpeicher port;

        private AufzeichnenderChatSpeicher(boolean bewertbar, Optional<ChatBewertung> bestehend,
                                          OptionalLong wartezeit) {
            this.bewertbar = bewertbar;
            this.bestehend = bestehend;
            this.wartezeit = wartezeit;
            port = (ChatSpeicher) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {ChatSpeicher.class}, (proxy, methode, argumente) -> {
                        List<Object> werte = argumente == null ? List.of() : Arrays.asList(argumente);
                        aufzeichnungen.add(new Aufruf(methode.getName(), werte));
                        return switch (methode.getName()) {
                            case "bewertbareAntwortSperren" -> this.bewertbar;
                            case "bewertungVersuchRegistrieren" -> this.wartezeit;
                            case "bewertung" -> this.bestehend;
                            case "bewertungSpeichern" -> null;
                            default -> throw new AssertionError("Unerwarteter Speicheraufruf: " + methode.getName());
                        };
                    });
        }

        private ChatSpeicher port() {
            return port;
        }

        private List<Aufruf> aufzeichnungen() {
            return aufzeichnungen;
        }
    }
}
