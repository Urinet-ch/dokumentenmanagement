package ch.urinet.archiv.dokumentart.application;

import ch.urinet.archiv.dokumentart.domain.AufbewahrungAb;
import ch.urinet.archiv.dokumentart.domain.Aufbewahrungsregel;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.application.KonfigurationVerwaltung;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DokumentartVerwaltungLoeschenTest {

    private static final String CODE = "PROBE";
    private static final int VERSION = 7;

    @Test
    void dokumenteVerhindernDasLoeschen() {
        Testfall testfall = testfall(1, false);

        ablehnungWegenVerwendung(testfall);
    }

    @Test
    void dateinamenregelOderAliasVerhindertDasLoeschen() {
        Testfall testfall = testfall(0, true);

        ablehnungWegenVerwendung(testfall);
    }

    @Test
    void verweiseAndererArtenVerhindernDasLoeschen() {
        ablehnungWegenVerwendung(testfall(0, false, art("QUELLE", CODE, null)));
        ablehnungWegenVerwendung(testfall(0, false, art("QUELLE", null, CODE)));
    }

    @Test
    void unverwendeteDokumentartWirdGeloescht() {
        Testfall testfall = testfall(0, false);

        testfall.verwaltung().loeschen(CODE, VERSION, "test:inhaber", "synthetischer Grund");

        assertThat(testfall.repository().geloeschteCodes).containsExactly(CODE);
        assertThat(testfall.repository().finden(CODE)).isEmpty();
        assertThat(testfall.konfiguration().gestarteteVersion).isEqualTo(VERSION);
        assertThat(testfall.konfiguration().speicheraufrufe).isEqualTo(1);
    }

    private static void ablehnungWegenVerwendung(Testfall testfall) {
        assertThatThrownBy(() ->
                testfall.verwaltung().loeschen(CODE, VERSION, "test:inhaber", "synthetischer Grund"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.DOKUMENTART_IN_GEBRAUCH));

        assertThat(testfall.repository().geloeschteCodes).isEmpty();
        assertThat(testfall.konfiguration().speicheraufrufe).isZero();
    }

    private static Testfall testfall(long dokumente, boolean dateinamenregelOderAlias, Dokumentart... referenzen) {
        TestRepository repository = new TestRepository(art(CODE, null, null));
        for (Dokumentart referenz : referenzen) {
            repository.anlegen(referenz);
        }
        repository.dateinamenregelOderAlias = dateinamenregelOderAlias;
        TestKonfiguration konfiguration = new TestKonfiguration();
        DokumentartVerwaltung verwaltung = new DokumentartVerwaltung(repository, null, null,
                code -> code.equals(CODE) ? dokumente : 0, null, konfiguration);
        return new Testfall(verwaltung, repository, konfiguration);
    }

    private static Dokumentart art(String code, String fremdbelegArt, String ohneZahlungsdatenArt) {
        return new Dokumentart(code, "Probe", null, List.of(), List.of(), Dokumentart.OHNE_ZUSATZ,
                Vertraulichkeit.NORMAL, new Aufbewahrungsregel(10, AufbewahrungAb.GESCHAEFTSJAHR), false, true,
                false, List.of(), fremdbelegArt, ohneZahlungsdatenArt, true, List.of(), null, 0);
    }

    private record Testfall(DokumentartVerwaltung verwaltung, TestRepository repository,
                            TestKonfiguration konfiguration) {
    }

    private static final class TestKonfiguration extends KonfigurationVerwaltung {
        private int gestarteteVersion;
        private int speicheraufrufe;

        private TestKonfiguration() {
            super(null, null, null, null, null, null, null, null, null, null, null);
        }

        @Override
        public void aenderungStarten(int erwarteteVersion) {
            gestarteteVersion = erwarteteVersion;
        }

        @Override
        public int aenderungSpeichern(String wer, String grund) {
            speicheraufrufe++;
            return gestarteteVersion + 1;
        }
    }

    private static final class TestRepository implements DokumentartRepository {
        private final Map<String, Dokumentart> arten = new HashMap<>();
        private final List<String> geloeschteCodes = new ArrayList<>();
        private boolean dateinamenregelOderAlias;

        private TestRepository(Dokumentart art) {
            anlegen(art);
        }

        @Override
        public List<Dokumentart> alle() {
            return List.copyOf(arten.values());
        }

        @Override
        public Optional<Dokumentart> finden(String code) {
            return Optional.ofNullable(arten.get(code));
        }

        @Override
        public boolean existiert(String code) {
            return arten.containsKey(code);
        }

        @Override
        public boolean hatDateinamenRegelOderAlias(String code) {
            return dateinamenregelOderAlias;
        }

        @Override
        public void anlegen(Dokumentart art) {
            arten.put(art.code(), art);
        }

        @Override
        public void speichern(Dokumentart art) {
            arten.put(art.code(), art);
        }

        @Override
        public void loeschen(String code) {
            geloeschteCodes.add(code);
            arten.remove(code);
        }
    }
}
