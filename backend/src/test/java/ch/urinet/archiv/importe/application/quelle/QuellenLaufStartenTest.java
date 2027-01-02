package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuellenLaufStartenTest {

    private static final String CODE = "probe";
    private static final Quelle QUELLE = new Quelle(UUID.randomUUID(), CODE, "Probe", QuellenTyp.ORDNER, "{}",
            QuellenStatus.OFFEN, Optional.empty(), false, Optional.empty(), 1, Optional.empty());

    @Test
    void automatischeLaufartWirdAbgelehnt() {
        RegisterAttrappe register = new RegisterAttrappe(Optional.empty());
        QuellenVerwaltung verwaltung = verwaltung(register);

        assertThatThrownBy(() -> verwaltung.laufStarten(CODE, "AUTOMATISCH", Optional.empty()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
        assertThat(register.aufrufe).isEmpty();
    }

    @Test
    void laufenderAutomatischerLaufWirdVorManuellemStartBeendet() {
        QuellLauf automatisch = lauf(UUID.randomUUID(), LaufArt.AUTOMATISCH, Optional.empty());
        RegisterAttrappe register = new RegisterAttrappe(Optional.of(automatisch));

        QuellLauf gestartet = verwaltung(register).laufStarten(CODE, "ECHT", Optional.of("synthetisch"));

        assertThat(register.beendigungen).containsExactly(new Beendigung(automatisch.id(), QuellLaufStatus.FERTIG,
                Optional.empty(), 0, List.of()));
        assertThat(gestartet).isEqualTo(register.laufend.orElseThrow())
                .extracting(QuellLauf::art, QuellLauf::status, QuellLauf::benutzer)
                .containsExactly(LaufArt.ECHT, QuellLaufStatus.LAEUFT, Optional.of("synthetisch"));
        assertThat(gestartet.id()).isNotEqualTo(automatisch.id());
    }

    private static QuellenVerwaltung verwaltung(RegisterAttrappe register) {
        return new QuellenVerwaltung(register.port(), null, null, null, null, null);
    }

    private static QuellLauf lauf(UUID id, LaufArt art, Optional<String> benutzer) {
        return new QuellLauf(id, QUELLE.id(), CODE, art, QuellLaufStatus.LAEUFT, Zaehler.NULL, List.of(), benutzer,
                Instant.EPOCH, Optional.empty());
    }

    private record Beendigung(UUID id, QuellLaufStatus status, Optional<Zaehler> zaehler, int uebersprungen,
                              List<String> meldungen) {
    }

    private static final class RegisterAttrappe implements InvocationHandler {
        private final List<String> aufrufe = new ArrayList<>();
        private final List<Beendigung> beendigungen = new ArrayList<>();
        private Optional<QuellLauf> laufend;

        RegisterAttrappe(Optional<QuellLauf> laufend) {
            this.laufend = laufend;
        }

        QuellenRegister port() {
            return (QuellenRegister) Proxy.newProxyInstance(QuellenRegister.class.getClassLoader(),
                    new Class<?>[]{QuellenRegister.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method methode, Object[] argumente) {
            aufrufe.add(methode.getName());
            return switch (methode.getName()) {
                case "finde" -> Optional.of(QUELLE);
                case "laufenderLauf" -> laufend;
                case "laufBeenden" -> laufBeenden(argumente);
                case "laufAnlegen" -> laufAnlegen(argumente);
                default -> throw new UnsupportedOperationException(methode.getName());
            };
        }

        private QuellLauf laufBeenden(Object[] argumente) {
            Optional<?> zaehlerArgument = (Optional<?>) argumente[2];
            List<String> meldungen = ((List<?>) argumente[4]).stream().map(String.class::cast).toList();
            Beendigung beendigung = new Beendigung((UUID) argumente[0], (QuellLaufStatus) argumente[1],
                    zaehlerArgument.map(Zaehler.class::cast), (int) argumente[3], meldungen);
            beendigungen.add(beendigung);
            QuellLauf alt = laufend.orElseThrow();
            QuellLauf beendet = new QuellLauf(alt.id(), alt.quelleId(), alt.quelleCode(), alt.art(),
                    beendigung.status(), alt.zaehler(), alt.meldungen(), alt.benutzer(), alt.gestartet(),
                    Optional.of(Instant.EPOCH));
            laufend = Optional.empty();
            return beendet;
        }

        private QuellLauf laufAnlegen(Object[] argumente) {
            Optional<?> benutzer = (Optional<?>) argumente[2];
            laufend = Optional.of(lauf(UUID.randomUUID(), (LaufArt) argumente[1],
                    benutzer.map(String.class::cast)));
            return laufend.orElseThrow();
        }
    }
}
