package ch.urinet.archiv.importe.application;

import ch.urinet.archiv.importe.domain.ImportLauf;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import jakarta.transaction.TransactionManager;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvUebernehmenHandlerTest {

    private static final UUID LAUF_ID = UUID.fromString("6a62ca5a-f5ec-4e16-9423-e5fd19080de1");
    private static final Auftrag AUFTRAG = new Auftrag(17, new MandantCode("urinet"),
            CsvUebernehmenHandler.TYP, new Nutzlast(Map.of(CsvUebernehmenHandler.LAUF_ID, LAUF_ID)), 0);

    @Test
    void setztZeitgrenzeVorDerUebernahmeUndSetztSieAuchBeiAusnahmeZurueck() throws Exception {
        List<Integer> zeitgrenzen = new ArrayList<>();
        CsvUebernehmenHandler handler = handler(new SpeichernStub(Optional.of(new ImportLauf.Bilanz(1, 2, 3, 4))),
                transaktionen(zeitgrenzen), Duration.ofSeconds(12), Duration.ofSeconds(3), Duration.ofSeconds(4));

        handler.ausfuehren(AUFTRAG);

        assertThat(zeitgrenzen).containsExactly(12, 0);

        zeitgrenzen.clear();
        CsvUebernehmenHandler fehlerhaft = handler(new SpeichernStub(new IllegalStateException("synthetischer Fehler")),
                transaktionen(zeitgrenzen), Duration.ofSeconds(12), Duration.ofSeconds(3), Duration.ofSeconds(4));
        assertThatThrownBy(() -> fehlerhaft.ausfuehren(AUFTRAG))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetischer Fehler");
        assertThat(zeitgrenzen).containsExactly(12, 0);
    }

    @Test
    void lehntZeitgrenzenAbDieNichtUnterDerTransaktionsgrenzeLiegen() {
        assertThatIllegalArgumentException().isThrownBy(() -> handler(new SpeichernStub(Optional.empty()),
                transaktionen(new ArrayList<>()), Duration.ofSeconds(5), Duration.ofSeconds(5),
                Duration.ofSeconds(1)));
        assertThatIllegalArgumentException().isThrownBy(() -> handler(new SpeichernStub(Optional.empty()),
                transaktionen(new ArrayList<>()), Duration.ofSeconds(5), Duration.ofSeconds(1),
                Duration.ofSeconds(5)));
        assertThatIllegalArgumentException().isThrownBy(() -> handler(new SpeichernStub(Optional.empty()),
                transaktionen(new ArrayList<>()), Duration.ZERO, Duration.ZERO, Duration.ZERO));
    }

    @Test
    void fehlendeLaufIdBeendetDenAuftragVorAenderungDerZeitgrenze() {
        List<Integer> zeitgrenzen = new ArrayList<>();
        CsvUebernehmenHandler handler = handler(new SpeichernStub(Optional.empty()), transaktionen(zeitgrenzen),
                Duration.ofSeconds(12), Duration.ofSeconds(3), Duration.ofSeconds(4));
        Auftrag ohneLaufId = new Auftrag(17, new MandantCode("urinet"), CsvUebernehmenHandler.TYP,
                new Nutzlast(Map.of()), 0);

        assertThatThrownBy(() -> handler.ausfuehren(ohneLaufId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(CsvUebernehmenHandler.LAUF_ID);

        assertThat(zeitgrenzen).isEmpty();
    }

    private static CsvUebernehmenHandler handler(CsvUebernehmenSpeichern speichern,
                                                  TransactionManager transaktionen, Duration zeitgrenze,
                                                  Duration anweisung, Duration sperre) {
        return new CsvUebernehmenHandler(speichern, transaktionen, zeitgrenze, anweisung, sperre);
    }

    private static TransactionManager transaktionen(List<Integer> zeitgrenzen) {
        return (TransactionManager) Proxy.newProxyInstance(TransactionManager.class.getClassLoader(),
                new Class<?>[]{TransactionManager.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("setTransactionTimeout")) {
                        zeitgrenzen.add((Integer) argumente[0]);
                        return null;
                    }
                    throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
                });
    }

    private static final class SpeichernStub extends CsvUebernehmenSpeichern {
        private final Optional<ImportLauf.Bilanz> bilanz;
        private final RuntimeException fehler;

        private SpeichernStub(Optional<ImportLauf.Bilanz> bilanz) {
            super(null, null, null);
            this.bilanz = bilanz;
            this.fehler = null;
        }

        private SpeichernStub(RuntimeException fehler) {
            super(null, null, null);
            this.bilanz = Optional.empty();
            this.fehler = fehler;
        }

        @Override
        public Optional<ImportLauf.Bilanz> uebernehmen(Auftrag auftrag, UUID laufId) {
            if (fehler != null) {
                throw fehler;
            }
            assertThat(auftrag).isSameAs(AUFTRAG);
            assertThat(laufId).isEqualTo(LAUF_ID);
            return bilanz;
        }
    }
}
