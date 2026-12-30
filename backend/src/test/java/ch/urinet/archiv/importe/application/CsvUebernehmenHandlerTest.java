package ch.urinet.archiv.importe.application;

import ch.urinet.archiv.importe.domain.ImportArt;
import ch.urinet.archiv.importe.domain.ImportFeld;
import ch.urinet.archiv.importe.domain.ImportLauf;
import ch.urinet.archiv.importe.domain.ImportZeile;
import ch.urinet.archiv.importe.domain.Kopfzeile;
import ch.urinet.archiv.importe.domain.LaufStatus;
import ch.urinet.archiv.importe.domain.ZeilenPruefung;
import ch.urinet.archiv.importe.domain.Zuordnung;
import ch.urinet.archiv.kontakt.application.KontaktUebernahme;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.Auftrag;
import ch.urinet.archiv.verarbeitung.application.AuftragSchlange;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import jakarta.transaction.TransactionManager;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    @Test
    void uebernahmeLegtKontaktAnUndSichertAnspruchVorDemAbschluss() throws Exception {
        List<String> schritte = new ArrayList<>();
        ImportLauf lauf = new ImportLauf(LAUF_ID, ImportArt.KONTAKT, false, "kontakte.csv", "0".repeat(64),
                "UTF-8", ';', new Kopfzeile(List.of("Name")), 1, 0, 0, LaufStatus.VORSCHAU, "inhaber",
                Instant.now()).mit(new Zuordnung(null, Map.of(ImportFeld.NAME, 0)));
        ImportZeile zeile = new ImportZeile(2, List.of("Beispiel AG"), ZeilenPruefung.Ergebnis.NEU, null);
        ImportRepository repository = (ImportRepository) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ImportRepository.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "zeitgrenzenSetzen" -> null;
                    case "laufSperren" -> Optional.of(lauf);
                    case "entscheide" -> Map.of();
                    case "breite" -> 1;
                    case "zeilen" -> (int) args[1] == 0 ? List.of(zeile) : List.of();
                    case "uebernahmeAbschliessen" -> {
                        assertThat(args[0]).isEqualTo(LAUF_ID);
                        assertThat(args[1]).isEqualTo(new ImportLauf.Bilanz(1, 0, 0, 0));
                        schritte.add("abschluss");
                        yield null;
                    }
                    default -> throw new AssertionError(methode.getName());
                });
        KontaktUebernahme kontakte = (KontaktUebernahme) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{KontaktUebernahme.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "inaktive" -> Set.of();
                    case "anlegen" -> {
                        schritte.add("anlegen");
                        yield Optional.of(UUID.randomUUID());
                    }
                    default -> throw new AssertionError(methode.getName());
                });
        AuftragSchlange schlange = (AuftragSchlange) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{AuftragSchlange.class}, (proxy, methode, args) -> {
                    if (!methode.getName().equals("anspruchSperren")) {
                        throw new AssertionError(methode.getName());
                    }
                    assertThat(args[0]).isSameAs(AUFTRAG);
                    schritte.add("anspruch");
                    return true;
                });
        var speichern = new CsvUebernehmenSpeichern(repository, kontakte,
                new AuftragService(schlange, null, null, null));

        assertThat(speichern.uebernehmen(AUFTRAG, LAUF_ID))
                .contains(new ImportLauf.Bilanz(1, 0, 0, 0));
        assertThat(schritte).containsExactly("anlegen", "anspruch", "abschluss");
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
