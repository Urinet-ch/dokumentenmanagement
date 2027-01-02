package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.konfiguration.domain.ArtKlassifikation;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.KlassifikationWert;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KlassifikationVerwaltungTest {

    @Test
    void aendernEinesFehlendenWertsMeldetNichtGefundenUndSpeichertNicht() {
        Speicher speicher = new Speicher(klassifikation(wert("bau")));
        KlassifikationVerwaltung verwaltung = verwaltung(speicher);

        assertThatThrownBy(() -> verwaltung.wertAendern("fachgebiet", "elektro",
                new KlassifikationWertAenderung(Set.of("name"), "Elektro", null, null, null),
                1, "inhaber", null))
                .isInstanceOf(FachFehler.class)
                .satisfies(fehler -> assertThat(((FachFehler) fehler).code())
                        .isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(speicher.speichervorgaenge).isZero();
        assertThat(speicher.klassifikation.werte()).containsExactly(wert("bau"));
    }

    @Test
    void loeschenEinesFehlendenWertsMeldetNichtGefundenUndSpeichertNicht() {
        Speicher speicher = new Speicher(klassifikation(wert("bau")));
        KlassifikationVerwaltung verwaltung = verwaltung(speicher);

        assertThatThrownBy(() -> verwaltung.wertLoeschen("fachgebiet", "elektro", 1, "inhaber", null))
                .isInstanceOf(FachFehler.class)
                .satisfies(fehler -> assertThat(((FachFehler) fehler).code())
                        .isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(speicher.speichervorgaenge).isZero();
        assertThat(speicher.klassifikation.werte()).containsExactly(wert("bau"));
    }

    @Test
    void loeschenEinesVerwendetenWertsMeldetInGebrauchUndSpeichertNicht() {
        Speicher speicher = new Speicher(klassifikation(wert("bau")));
        speicher.wertInGebrauch = true;
        KlassifikationVerwaltung verwaltung = verwaltung(speicher);

        assertThatThrownBy(() -> verwaltung.wertLoeschen("fachgebiet", "bau", 1, "inhaber", null))
                .isInstanceOf(FachFehler.class)
                .satisfies(fehler -> assertThat(((FachFehler) fehler).code())
                        .isEqualTo(Fehlercode.KONFIGURATION_IN_GEBRAUCH));

        assertThat(speicher.speichervorgaenge).isZero();
        assertThat(speicher.klassifikation.werte()).containsExactly(wert("bau"));
    }

    @Test
    void unbenutzterWertKannGeloeschtWerden() {
        KlassifikationWert bau = wert("bau");
        KlassifikationWert elektro = wert("elektro");
        Speicher speicher = new Speicher(klassifikation(bau, elektro));
        KlassifikationVerwaltung verwaltung = verwaltung(speicher);

        verwaltung.wertLoeschen("fachgebiet", "bau", 1, "inhaber", null);

        assertThat(speicher.speichervorgaenge).isEqualTo(1);
        assertThat(speicher.klassifikation.werte()).containsExactly(elektro);
    }

    private static KlassifikationVerwaltung verwaltung(Speicher speicher) {
        return new KlassifikationVerwaltung(speicher, null, new KonfigurationStand(speicher));
    }

    private static Klassifikation klassifikation(KlassifikationWert... werte) {
        return new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(werte),
                false, false, true, false, true);
    }

    private static KlassifikationWert wert(String code) {
        return new KlassifikationWert(code, code, null, 0, true);
    }

    private static final class Speicher implements KlassifikationRepository {
        private Klassifikation klassifikation;
        private boolean wertInGebrauch;
        private int speichervorgaenge;

        private Speicher(Klassifikation klassifikation) {
            this.klassifikation = klassifikation;
        }

        @Override
        public List<Klassifikation> alle() {
            return List.of(klassifikation);
        }

        @Override
        public Optional<Klassifikation> finden(String code) {
            return klassifikation.code().equals(code) ? Optional.of(klassifikation) : Optional.empty();
        }

        @Override
        public void anlegen(Klassifikation neu) {
            klassifikation = neu;
        }

        @Override
        public void speichern(Klassifikation neu) {
            klassifikation = neu;
            speichervorgaenge++;
        }

        @Override
        public void loeschen(String code) {
            klassifikation = null;
        }

        @Override
        public boolean inGebrauch(String code) {
            return false;
        }

        @Override
        public boolean wertInGebrauch(String code, String wert) {
            return wertInGebrauch;
        }

        @Override
        public long dokumentAnzahl(String code) {
            return 0;
        }

        @Override
        public long wertDokumentAnzahl(String code, String wert) {
            return 0;
        }

        @Override
        public boolean mehrfachWirdVerletzt(String code) {
            return false;
        }

        @Override
        public List<ArtKlassifikation> zuordnungen(String art) {
            return List.of();
        }

        @Override
        public boolean zugeordnet(String art, String klassifikation) {
            return false;
        }

        @Override
        public void zuordnen(String art, ArtKlassifikation zuordnung) {
        }

        @Override
        public void zuordnungSpeichern(String art, ArtKlassifikation zuordnung) {
        }

        @Override
        public void zuordnungEntfernen(String art, String klassifikation) {
        }
    }

    private static final class KonfigurationStand extends KonfigurationVerwaltung {
        private int version = 1;
        private final Speicher speicher;

        private KonfigurationStand(Speicher speicher) {
            super(null, null, null, null, null, null, null, null, null, null, null);
            this.speicher = speicher;
        }

        @Override
        public Konfiguration aktuell() {
            return new Konfiguration(version, null, List.of(), speicher.alle());
        }

        @Override
        public void aenderungStarten(int erwarteteVersion) {
            if (version != erwarteteVersion) {
                throw new FachFehler(Fehlercode.VERSION_KONFLIKT);
            }
        }

        @Override
        public int aenderungSpeichern(String wer, String grund) {
            return ++version;
        }
    }
}
