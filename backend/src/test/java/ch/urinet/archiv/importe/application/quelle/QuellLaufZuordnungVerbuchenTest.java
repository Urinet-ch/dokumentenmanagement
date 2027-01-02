package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuellLaufZuordnungVerbuchenTest {

    @Test
    void verbuchtMischungMitZaehlernUndOrdnetNurNeueDokumenteMitIdZu() {
        UUID laufId = UUID.randomUUID();
        UUID neuesDokumentId = UUID.randomUUID();
        UUID nichtZuzuordnendeId = UUID.randomUUID();
        Optional<String> dokumentQuelle = Optional.of("ORDNER");
        List<Zuordnung> zuordnungen = new ArrayList<>();
        AtomicReference<Verbuchen> verbuchung = new AtomicReference<>();
        QuellenRegister register = register(zuordnungen, verbuchung, true);
        QuellLaufZuordnung zuordnung = new QuellLaufZuordnung(register, Clock.systemUTC());

        zuordnung.verbuchen(new QuellLaufZuordnung.Ziel(laufId, dokumentQuelle), List.of(
                new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.NEU, Optional.of(neuesDokumentId)),
                new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.NEU, Optional.empty()),
                new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.DUBLETTE,
                        Optional.of(nichtZuzuordnendeId)),
                new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.ABGELEHNT,
                        Optional.of(UUID.randomUUID()))));

        assertThat(verbuchung.get()).isEqualTo(new Verbuchen(laufId, 2, 1, 1));
        assertThat(zuordnungen).containsExactly(new Zuordnung(neuesDokumentId, laufId, dokumentQuelle));
    }

    @Test
    void meldetStatuskonfliktWennDasRegisterDieVerbuchungAblehnt() {
        UUID laufId = UUID.randomUUID();
        AtomicReference<Verbuchen> verbuchung = new AtomicReference<>();
        List<Zuordnung> zuordnungen = new ArrayList<>();
        QuellLaufZuordnung zuordnung =
                new QuellLaufZuordnung(register(zuordnungen, verbuchung, false), Clock.systemUTC());

        assertThatThrownBy(() -> zuordnung.verbuchen(
                new QuellLaufZuordnung.Ziel(laufId, Optional.empty()), List.of()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));

        assertThat(verbuchung.get()).isEqualTo(new Verbuchen(laufId, 0, 0, 0));
        assertThat(zuordnungen).isEmpty();
    }

    private static QuellenRegister register(List<Zuordnung> zuordnungen, AtomicReference<Verbuchen> verbuchung,
                                            boolean akzeptieren) {
        InvocationHandler handler = (proxy, methode, args) -> switch (methode.getName()) {
            case "dokumentZuordnen" -> {
                Optional<String> dokumentQuelle = ((Optional<?>) args[2]).map(String.class::cast);
                zuordnungen.add(new Zuordnung((UUID) args[0], (UUID) args[1], dokumentQuelle));
                yield null;
            }
            case "verbuchen" -> {
                verbuchung.set(new Verbuchen((UUID) args[0], (int) args[1], (int) args[2], (int) args[3]));
                yield akzeptieren;
            }
            default -> throw new AssertionError(methode.getName());
        };
        return QuellenRegister.class.cast(Proxy.newProxyInstance(QuellenRegister.class.getClassLoader(),
                new Class<?>[]{QuellenRegister.class}, handler));
    }

    private record Zuordnung(UUID dokumentId, UUID laufId, Optional<String> dokumentQuelle) {
    }

    private record Verbuchen(UUID laufId, int neu, int dublette, int fehler) {
    }
}
