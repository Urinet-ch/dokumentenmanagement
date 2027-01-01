package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.gemeinsam.application.WiederholungsRegister;
import ch.urinet.archiv.gemeinsam.application.WiederholungsSchutz;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsAnfrage;
import ch.urinet.archiv.gemeinsam.domain.WiederholungsEintrag;
import ch.urinet.archiv.ki.application.WissenschatZugang;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.sicherheit.application.Verweigerung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Spec 04, Requirement 21.1 und 21.7: Frage in einem Gespräch im Modus WISSEN. Ohne A15 antwortet 403 vor dem 429 des
 * Budgets; weder Modell noch Speicher (über die Sperren hinaus) werden berührt.
 */
class ChatFragenModusTest {

    private static final Benutzer BENUTZER = new Benutzer("b", Rolle.MITARBEITER);
    private final List<String> speicherAufrufe = new ArrayList<>();
    private final List<String> ereignisse = new ArrayList<>();

    private WiederholungsSchutz wiederholungen;

    private ChatFragen fragen(boolean a15, boolean budgetErschoepft) {
        ChatSpeicher speicher = (ChatSpeicher) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ChatSpeicher.class}, (p, m, args) -> {
                    speicherAufrufe.add(m.getName());
                    return switch (m.getName()) {
                        case "benutzerSperren" -> null;
                        case "gespraechSperren" -> Optional.of(Chatmodus.WISSEN);
                        case "wiederholteAntwort" -> Optional.empty();
                        default -> throw new AssertionError("Speicher berührt: " + m.getName());
                    };
                });
        WissenschatZugang zugang = new WissenschatZugang() {
            @Override
            public boolean freigeschaltet(ch.urinet.archiv.mandant.domain.MandantCode mandant) {
                return true;
            }

            @Override
            public boolean freigeschaltet() {
                return true;
            }

            @Override
            public void rechtPruefen(Benutzer benutzer) {
                ereignisse.add("A15");
                if (!a15) {
                    throw new Verweigerung(Verweigerung.Grund.NICHT_ERLAUBT);
                }
            }

            @Override
            public void budgetPruefen() {
                ereignisse.add("budget");
                if (budgetErschoepft) {
                    throw new FachFehler(Fehlercode.BUDGET);
                }
            }
        };
        ChatAgentPort agent = (anfrage, ausgabe, abbruch) -> {
            throw new AssertionError("Modell darf nicht aufgerufen werden");
        };
        return new ChatFragen(agent, speicher, new ChatGrenzen(1, 1), null, null, zugang, null, null, wiederholungen, 100);
    }

    @Test
    void ohneA15KommtDas403VorDem429DesBudgets() {
        ChatFragen fragen = fragen(false, true);
        assertThatThrownBy(() -> fragen.annehmen(BENUTZER, new MandantCode("urinet"), Optional.empty(), "Frage?",
                Optional.of(UUID.randomUUID()), Optional.empty()))
                .isInstanceOfSatisfying(Verweigerung.class,
                        e -> assertThat(e.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
        assertThat(ereignisse).containsExactly("A15");
        assertThat(speicherAufrufe).containsExactly("benutzerSperren", "gespraechSperren");
    }

    @Test
    void ohneA15KommtDas403VorDerPruefungDesIdempotenzschluessels() {
        // ohne WiederholungsSchutz: Ein Zugriff darauf ergäbe eine andere Ausnahme
        ChatFragen fragen = fragen(false, false);
        assertThatThrownBy(() -> fragen.annehmen(BENUTZER, new MandantCode("urinet"), Optional.empty(), "Frage?",
                Optional.of(UUID.randomUUID()), Optional.of(UUID.randomUUID())))
                .isInstanceOfSatisfying(Verweigerung.class,
                        e -> assertThat(e.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));
    }

    @Test
    void mitA15UndErschoepftemBudgetKommtDas429OhneWeitereSpeicherzugriffe() {
        ChatFragen fragen = fragen(true, true);
        assertThatThrownBy(() -> fragen.annehmen(BENUTZER, new MandantCode("urinet"), Optional.empty(), "Frage?",
                Optional.of(UUID.randomUUID()), Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class, e -> assertThat(e.code()).isEqualTo(Fehlercode.BUDGET));
        assertThat(ereignisse).containsExactly("A15", "budget");
        assertThat(speicherAufrufe).containsExactly("benutzerSperren", "gespraechSperren");
    }

    @Test
    void eineWiederholungPrueftDasBudgetNicht() {
        wiederholungen = new WiederholungsSchutz(new WiederholungsRegister() {
            @Override
            public WiederholungsEintrag reservieren(WiederholungsAnfrage anfrage, Instant abgelaufenVor) {
                return new WiederholungsEintrag(anfrage.inhaltSha256(), UUID.randomUUID(), false);
            }

            @Override
            public int abgelaufeneLoeschen(Instant grenze) {
                throw new AssertionError("nicht erwartet");
            }

            @Override
            public void inhaltErsetzen(UUID ergebnisId, String inhaltSha256) {
                throw new AssertionError("nicht erwartet");
            }
        });
        ChatFragen fragen = fragen(true, true);
        assertThatThrownBy(() -> fragen.annehmen(BENUTZER, new MandantCode("urinet"), Optional.empty(), "Frage?",
                Optional.of(UUID.randomUUID()), Optional.of(UUID.randomUUID())))
                .isInstanceOfSatisfying(FachFehler.class,
                        e -> assertThat(e.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThat(ereignisse).containsExactly("A15");
    }
}
