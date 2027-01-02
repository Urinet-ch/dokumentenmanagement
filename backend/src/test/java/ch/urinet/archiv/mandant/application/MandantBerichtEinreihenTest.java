package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.mandant.domain.MandantBericht;
import ch.urinet.archiv.mandant.domain.MandantBerichtFenster;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class MandantBerichtEinreihenTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final YearMonth MONAT = YearMonth.of(2026, 3);
    private static final MandantBerichtFenster FENSTER = MandantBerichtFenster.fuer(MONAT);

    @Test
    void ueberspringtMandantenOhneAktivesSchema() {
        AuftraegeStub auftraege = new AuftraegeStub(OptionalLong.empty());
        AtomicReference<YearMonth> gelesenerMonat = new AtomicReference<>();
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(
                auftraege, code -> Optional.empty(), speicher(Optional.empty(), gelesenerMonat));

        assertThat(einreihen.einreihen(MANDANT, FENSTER)).isEmpty();

        assertThat(gelesenerMonat.get()).isNull();
        assertThat(auftraege.offenAufrufe).isZero();
        assertThat(auftraege.einreihungen).isZero();
    }

    @Test
    void ueberspringtBereitsVersandtenBericht() {
        AuftraegeStub auftraege = new AuftraegeStub(OptionalLong.empty());
        AtomicReference<YearMonth> gelesenerMonat = new AtomicReference<>();
        MandantBerichtSpeicher.Eintrag eintrag = new MandantBerichtSpeicher.Eintrag(bericht(), true);
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(
                auftraege, code -> Optional.of(code.schema()), speicher(Optional.of(eintrag), gelesenerMonat));

        assertThat(einreihen.einreihen(MANDANT, FENSTER)).isEmpty();

        assertThat(gelesenerMonat.get()).isEqualTo(MONAT);
        assertThat(auftraege.offenAufrufe).isZero();
        assertThat(auftraege.einreihungen).isZero();
    }

    @Test
    void ueberspringtMonatMitOffenemAuftrag() {
        AuftraegeStub auftraege = new AuftraegeStub(OptionalLong.of(42));
        AtomicReference<YearMonth> gelesenerMonat = new AtomicReference<>();
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(
                auftraege, code -> Optional.of(code.schema()), speicher(Optional.empty(), gelesenerMonat));

        assertThat(einreihen.einreihen(MANDANT, FENSTER)).isEmpty();

        assertThat(gelesenerMonat.get()).isEqualTo(MONAT);
        assertThat(auftraege.offenAufrufe).isEqualTo(1);
        assertThat(auftraege.einreihungen).isZero();
    }

    @Test
    void reihtNochNichtVersandtenBerichtMitDemAngefragtenMonatEin() {
        AuftraegeStub auftraege = new AuftraegeStub(OptionalLong.empty());
        AtomicReference<YearMonth> gelesenerMonat = new AtomicReference<>();
        MandantBerichtSpeicher.Eintrag eintrag = new MandantBerichtSpeicher.Eintrag(bericht(), false);
        MandantBerichtEinreihen einreihen = new MandantBerichtEinreihen(
                auftraege, code -> Optional.of(code.schema()), speicher(Optional.of(eintrag), gelesenerMonat));

        assertThat(einreihen.einreihen(MANDANT, FENSTER)).hasValue(73);

        assertThat(gelesenerMonat.get()).isEqualTo(MONAT);
        assertThat(auftraege.offenAufrufe).isEqualTo(1);
        assertThat(auftraege.einreihungen).isEqualTo(1);
        assertThat(auftraege.eingereihtTyp).isEqualTo(MandantBerichtEinreihen.TYP);
        assertThat(auftraege.nutzlast.werte())
                .containsExactly(Map.entry(MandantBerichtEinreihen.MONAT, MONAT.atDay(1).toEpochDay()));
    }

    private static MandantBericht bericht() {
        return new MandantBericht(MANDANT, MONAT, 0, Map.of(), Map.of(), 0);
    }

    private static MandantBerichtSpeicher speicher(Optional<MandantBerichtSpeicher.Eintrag> eintrag,
                                                    AtomicReference<YearMonth> gelesenerMonat) {
        return new MandantBerichtSpeicher() {
            @Override
            public Optional<Eintrag> lesen(YearMonth monat) {
                gelesenerMonat.set(monat);
                return eintrag;
            }

            @Override
            public Eintrag speichernFallsFehlt(MandantBericht bericht) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void mailVersandt(YearMonth monat) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static final class AuftraegeStub extends AuftragService {
        private final OptionalLong offen;
        private int offenAufrufe;
        private int einreihungen;
        private AuftragTyp eingereihtTyp;
        private Nutzlast nutzlast;

        private AuftraegeStub(OptionalLong offen) {
            super(null, null, null, null);
            this.offen = offen;
        }

        @Override
        public OptionalLong offen(AuftragTyp typ, Optional<String> schluessel, boolean sperren) {
            offenAufrufe++;
            assertThat(typ).isEqualTo(MandantBerichtEinreihen.TYP);
            assertThat(schluessel).contains(MandantBerichtEinreihen.MONAT);
            assertThat(sperren).isTrue();
            return offen;
        }

        @Override
        public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
            einreihungen++;
            eingereihtTyp = typ;
            this.nutzlast = nutzlast;
            return 73;
        }
    }
}
