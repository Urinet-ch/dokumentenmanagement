package ch.urinet.archiv.suche.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.KlassifikationWert;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.domain.Hybridergebnis;
import ch.urinet.archiv.suche.domain.Hybridtreffer;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SuchfacettenTest {

    private static Suchanfrage anfrage(String code, String... werte) {
        return new Suchanfrage(null, null, null, null, null, null, null, null, null, null, null, null, null,
                0, 20, null, null, Map.of(code, List.of(werte)));
    }

    private static Suchanfrage anfrage() {
        return new Suchanfrage(null, null, null, null, null, null, null, null, null, null, null, null, null,
                0, 20, null, null, Map.of());
    }

    private static Suchfacetten facetten(Klassifikation klassifikation) {
        Konfiguration abbild = new Konfiguration(1, null, List.of(), List.of(klassifikation));
        return new Suchfacetten(null, () -> abbild);
    }

    private static Stream<Arguments> benutzerMitErwarteterSicht() {
        return Stream.of(
                Arguments.of(new Benutzer("synthetisch-inhaber", Rolle.INHABER),
                        new Sichtregel("synthetisch-inhaber", Sichtregel.Unbestaetigt.ALLE, true, true,
                                Sichtregel.Personal.ALLE, false)),
                Arguments.of(new Benutzer("synthetisch-mitarbeiter", Rolle.MITARBEITER),
                        new Sichtregel("synthetisch-mitarbeiter", Sichtregel.Unbestaetigt.ERFASSTE, true, false,
                                Sichtregel.Personal.NUR_EIGENE, true)));
    }

    @ParameterizedTest
    @MethodSource("benutzerMitErwarteterSicht")
    void volltextsucheUebergibtAnfrageUndRollenspezifischeSichtregelAnPort(Benutzer benutzer,
                                                                           Sichtregel erwarteteSicht) {
        FakePort port = new FakePort();
        Suchfacetten suchfacetten = new Suchfacetten(port, null);
        Suchanfrage anfrage = anfrage();

        assertThat(suchfacetten.suchen(benutzer, anfrage)).isEmpty();

        assertThat(port.volltextAufrufe).isEqualTo(1);
        assertThat(port.hybridAufrufe).isZero();
        assertThat(port.anfrage).isEqualTo(anfrage);
        assertThat(port.sichtregel).isEqualTo(erwarteteSicht);
        assertThat(port.mitDateiname).isTrue();
    }

    @ParameterizedTest
    @MethodSource("benutzerMitErwarteterSicht")
    void hybrideSucheUebergibtRollenspezifischeSichtregelUndTrefferIdsAnPort(Benutzer benutzer,
                                                                             Sichtregel erwarteteSicht) {
        FakePort port = new FakePort();
        Suchfacetten suchfacetten = new Suchfacetten(port, null);
        Suchanfrage anfrage = anfrage();
        UUID ersterId = UUID.fromString("aaaa0000-0000-0000-0000-000000000001");
        UUID zweiterId = UUID.fromString("aaaa0000-0000-0000-0000-000000000002");
        Hybridergebnis ergebnis = new Hybridergebnis(List.of(
                new Hybridtreffer(treffer(ersterId), null),
                new Hybridtreffer(treffer(zweiterId), null)), false);

        assertThat(suchfacetten.suchen(benutzer, anfrage, ergebnis)).isEmpty();

        assertThat(port.hybridAufrufe).isEqualTo(1);
        assertThat(port.volltextAufrufe).isZero();
        assertThat(port.anfrage).isEqualTo(anfrage);
        assertThat(port.sichtregel).isEqualTo(erwarteteSicht);
        assertThat(port.trefferIds).containsExactly(ersterId, zweiterId);
    }

    @Test
    void filterMuessenAktiveSuchbareKlassifikationenUndWerteTreffen() {
        Klassifikation konfiguration = new Klassifikation("fachgebiet", "Fachgebiet", null, List.of(
                new KlassifikationWert("bau", "Bau", null, 0, true),
                new KlassifikationWert("alt", "Alt", null, 1, false)),
                true, false, true, false, true);

        assertThatCode(() -> facetten(konfiguration).pruefen(anfrage("fachgebiet", "bau")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> facetten(konfiguration).pruefen(anfrage("fachgebiet", "alt")))
                .isInstanceOf(FachFehler.class);
        assertThatThrownBy(() -> facetten(konfiguration).pruefen(anfrage("unbekannt", "bau")))
                .isInstanceOf(FachFehler.class);

        Klassifikation ohneSuchfilter = new Klassifikation("fachgebiet", "Fachgebiet", null,
                konfiguration.werte(), true, false, false, false, true);
        assertThatThrownBy(() -> facetten(ohneSuchfilter).pruefen(anfrage("fachgebiet", "bau")))
                .isInstanceOf(FachFehler.class);
    }

    @Test
    void filterFuerInaktiveKlassifikationWerdenAbgelehnt() {
        Klassifikation inaktiv = new Klassifikation("fachgebiet", "Fachgebiet", null,
                List.of(new KlassifikationWert("bau", "Bau", null, 0, true)),
                true, false, true, false, false);

        assertThatThrownBy(() -> facetten(inaktiv).pruefen(anfrage("fachgebiet", "bau")))
                .isInstanceOf(FachFehler.class);
    }

    private static Suchtreffer treffer(UUID id) {
        return new Suchtreffer(id, null, null, null, null, null, null, List.of(), null, null, null, null, null,
                null, null, List.of(), null);
    }

    private static final class FakePort implements SuchfacettenPort {
        private Suchanfrage anfrage;
        private Sichtregel sichtregel;
        private boolean mitDateiname;
        private List<UUID> trefferIds;
        private int volltextAufrufe;
        private int hybridAufrufe;

        @Override
        public List<Facette> facetten(Suchanfrage anfrage, Sichtregel sichtregel, boolean mitDateiname) {
            this.anfrage = anfrage;
            this.sichtregel = sichtregel;
            this.mitDateiname = mitDateiname;
            volltextAufrufe++;
            return List.of();
        }

        @Override
        public List<Facette> facetten(Suchanfrage anfrage, Sichtregel sichtregel, List<UUID> trefferIds) {
            this.anfrage = anfrage;
            this.sichtregel = sichtregel;
            this.trefferIds = List.copyOf(trefferIds);
            hybridAufrufe++;
            return List.of();
        }
    }
}
