package ch.urinet.archiv.verarbeitung.adapter.in.kennzahlen;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.DokumentUeberwachung;
import ch.urinet.archiv.verarbeitung.application.Kennzahlen;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.OptionalDouble;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Gauges eines Mandanten ohne Stand verschwinden, statt den letzten Wert zu behalten (Req 16.4, Review PR #91). */
class MicrometerKennzahlenTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");

    private final List<MandantCode> aktiv = new ArrayList<>(List.of(URINET, VHF));
    private final Set<MandantCode> scheitert = new HashSet<>();
    private final Set<MandantCode> kiBeispielScheitert = new HashSet<>();
    private final Set<MandantCode> fragenScheitern = new HashSet<>();
    private final Set<MandantCode> klassifizierungScheitert = new HashSet<>();
    private final Map<MandantCode, DokumentUeberwachung.KlassifizierungsKennzahlen> klassifizierungen =
            new HashMap<>(Map.of(
                    URINET, new DokumentUeberwachung.KlassifizierungsKennzahlen(4, 3, 1, 0.25, 2, 5, 120,
                            OptionalDouble.of(2.5), OptionalLong.of(240)),
                    VHF, new DokumentUeberwachung.KlassifizierungsKennzahlen(6, 2, 0, 0, 1, 4, 60,
                            OptionalDouble.empty(), OptionalLong.empty())));
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MicrometerKennzahlen kennzahlen = new MicrometerKennzahlen(new Kennzahlen(register(),
            mandant -> Map.of("FEHLER", 2L), dokumente(), mandant -> {
                if (kiBeispielScheitert.contains(mandant)) {
                    throw new IllegalStateException("Zählen der KI-Beispiele fehlgeschlagen");
                }
                return mandant.equals(URINET) ? 5 : 7;
            }, mandant -> {
                if (fragenScheitern.contains(mandant)) {
                    throw new IllegalStateException("Zählen der Fragen fehlgeschlagen");
                }
                return mandant.equals(URINET) ? 2 : 3;
            }), registry);

    @Test
    void gescheiterteErhebungEntferntDieGaugesDesMandanten() {
        kennzahlen.aktualisieren();
        assertThat(fehler("vhf-gsk")).isEqualTo(3.0);
        assertThat(beispiele("urinet")).isEqualTo(5.0);
        assertThat(beispiele("vhf-gsk")).isEqualTo(7.0);
        assertThat(ohneBeleg("urinet")).isEqualTo(2.0);
        assertThat(ohneBeleg("vhf-gsk")).isEqualTo(3.0);
        assertThat(registry.get("archiv.oeffentliche.fragen.ohne.beleg").tag("mandant", "urinet").gauge()
                .getId().getTags()).extracting(Tag::getKey).containsExactly("mandant");

        scheitert.add(VHF);
        kennzahlen.aktualisieren();

        assertThat(registry.find("archiv.dokumente").tag("mandant", "vhf-gsk").gauges()).isEmpty();
        assertThat(registry.find("archiv.eingangskorb").tag("mandant", "vhf-gsk").gauges()).isEmpty();
        assertThat(registry.find("archiv.ki.beispiele").tag("mandant", "vhf-gsk").gauges()).isEmpty();
        assertThat(registry.find("archiv.oeffentliche.fragen.ohne.beleg").tag("mandant", "vhf-gsk").gauges())
                .isEmpty();
        assertThat(fehler("urinet")).isEqualTo(3.0);

        scheitert.clear();
        kennzahlen.aktualisieren();
        assertThat(fehler("vhf-gsk")).as("nach erfolgreicher Erhebung wieder da").isEqualTo(3.0);
        assertThat(beispiele("vhf-gsk")).isEqualTo(7.0);
    }

    @Test
    void fehlerBeimZaehlenUnbelegterFragenEntferntNurDerenGauge() {
        kennzahlen.aktualisieren();
        fragenScheitern.add(URINET);

        kennzahlen.aktualisieren();

        assertThat(registry.find("archiv.oeffentliche.fragen.ohne.beleg").tag("mandant", "urinet").gauges())
                .isEmpty();
        assertThat(ohneBeleg("vhf-gsk")).isEqualTo(3.0);
        assertThat(fehler("urinet")).isEqualTo(3.0);

        fragenScheitern.clear();
        kennzahlen.aktualisieren();
        assertThat(ohneBeleg("urinet")).isEqualTo(2.0);
    }

    @Test
    void nichtMehrAktiverMandantVerliertSeineGauges() {
        kennzahlen.aktualisieren();

        aktiv.remove(VHF);
        kennzahlen.aktualisieren();

        assertThat(registry.find("archiv.auftraege").tag("mandant", "vhf-gsk").gauges()).isEmpty();
        assertThat(registry.find("archiv.ki.beispiele").tag("mandant", "vhf-gsk").gauges()).isEmpty();
        assertThat(registry.find("archiv.auftraege").tag("mandant", "urinet").gauges()).isNotEmpty();
    }

    @Test
    void fehlerBeimKiBeispielZaehlenEntferntNurDessenGauge() {
        kennzahlen.aktualisieren();
        kiBeispielScheitert.add(URINET);

        kennzahlen.aktualisieren();

        assertThat(registry.find("archiv.auftraege").tag("mandant", "urinet").gauges()).isNotEmpty();
        assertThat(registry.find("archiv.dokumente").tag("mandant", "urinet").gauges()).isNotEmpty();
        assertThat(registry.find("archiv.eingangskorb").tag("mandant", "urinet").gauges()).isNotEmpty();
        assertThat(registry.find("archiv.ki.beispiele").tag("mandant", "urinet").gauges()).isEmpty();
        assertThat(beispiele("vhf-gsk")).isEqualTo(7.0);

        kiBeispielScheitert.clear();
        kennzahlen.aktualisieren();
        assertThat(beispiele("urinet")).isEqualTo(5.0);
    }

    @Test
    void lokaleKlassifizierungskennzahlenWerdenAktualisiertUndBeiFehlerIsoliertEntfernt() {
        kennzahlen.aktualisieren();
        assertThat(gauge("archiv.klassifizierung.lokal.vorschlaege", "urinet")).isEqualTo(4.0);
        assertThat(gauge("archiv.klassifizierung.online.nach.lokal", "urinet")).isEqualTo(1.0);
        assertThat(gauge("archiv.klassifizierung.online.nach.lokal.anteil", "urinet")).isEqualTo(0.25);
        assertThat(gauge("archiv.klassifizierung.dauer.millisekunden", "urinet")).isEqualTo(2_500.0);
        assertThat(gauge("archiv.klassifizierung.tokens.eingespart", "urinet")).isEqualTo(240.0);

        klassifizierungScheitert.add(URINET);
        kennzahlen.aktualisieren();

        assertThat(registry.find("archiv.klassifizierung.lokal.vorschlaege").tag("mandant", "urinet").gauge())
                .isNull();
        assertThat(registry.find("archiv.klassifizierung.tokens.eingespart").tag("mandant", "urinet").gauge())
                .isNull();
        assertThat(registry.find("archiv.klassifizierung.online.nach.lokal.anteil").tag("mandant", "urinet").gauge())
                .isNull();
        assertThat(gauge("archiv.klassifizierung.lokal.vorschlaege", "vhf-gsk")).isEqualTo(6.0);
        assertThat(fehler("urinet")).isEqualTo(3.0);

        klassifizierungScheitert.clear();
        klassifizierungen.put(URINET, new DokumentUeberwachung.KlassifizierungsKennzahlen(5, 4, 2, 0.4, 1, 3, 90,
                OptionalDouble.empty(), OptionalLong.empty()));
        kennzahlen.aktualisieren();
        assertThat(gauge("archiv.klassifizierung.lokal.vorschlaege", "urinet")).isEqualTo(5.0);
        assertThat(gauge("archiv.klassifizierung.online.nach.lokal.anteil", "urinet")).isEqualTo(0.4);
        assertThat(registry.find("archiv.klassifizierung.dauer.millisekunden").tag("mandant", "urinet").gauge())
                .isNull();
        assertThat(registry.find("archiv.klassifizierung.tokens.eingespart").tag("mandant", "urinet").gauge())
                .isNull();
    }

    private double gauge(String name, String mandant) {
        return registry.get(name).tag("mandant", mandant).gauge().value();
    }

    private double fehler(String mandant) {
        return registry.get("archiv.dokumente").tag("mandant", mandant).tag("status", "FEHLER").gauge().value();
    }

    private double beispiele(String mandant) {
        return registry.get("archiv.ki.beispiele").tag("mandant", mandant).gauge().value();
    }

    private double ohneBeleg(String mandant) {
        return registry.get("archiv.oeffentliche.fragen.ohne.beleg").tag("mandant", mandant).gauge().value();
    }

    private DokumentUeberwachung dokumente() {
        return new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                if (scheitert.contains(mandant)) {
                    throw new IllegalStateException("Schema gesperrt");
                }
                return Map.of("FEHLER", 3L);
            }

            @Override
            public Optional<KlassifizierungsKennzahlen> klassifizierungsKennzahlen(MandantCode mandant) {
                if (klassifizierungScheitert.contains(mandant)) {
                    throw new IllegalStateException("Zählen der lokalen Klassifizierung fehlgeschlagen");
                }
                return Optional.ofNullable(klassifizierungen.get(mandant));
            }
        };
    }

    private MandantRegister register() {
        return new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return aktiv.contains(code);
            }

            @Override
            public void eintragen(Mandant mandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return aktiv.stream().map(c -> new Mandant(c, c.wert(), c.schema(), "b-" + c.wert(),
                        Geschaeftsjahresende.STANDARD, true)).toList();
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
