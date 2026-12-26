package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZugangZustandStartTest {

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    @Tag("req-10.3")
    void jederStartMitNotausSchreibtProtokollUndLoestAlarmAus() {
        ZugangStartTesthilfe.Ergebnis ergebnis = ZugangStartTesthilfe.notausStarten(2);

        assertThat(ergebnis.cache().nurTailnet()).isFalse();
        assertThat(ergebnis.protokoll().eintraege()).hasSize(2).allSatisfy(eintrag -> {
            assertThat(eintrag.mandant()).contains(new MandantCode("urinet"));
            assertThat(eintrag.eintrag().benutzer()).contains(Benutzerangaben.SYSTEM_KOMMANDO);
            assertThat(eintrag.eintrag().aktion()).isEqualTo(ProtokollAktion.ZUGANG_NOTFALL);
            assertThat(eintrag.eintrag().ip()).isEmpty();
        });
        assertThat(ergebnis.alarme()).extracting(Befund::status)
                .containsExactly(Befund.ZUGANG_NOTFALL);
    }

    @Test
    void notfallMailWirdErstNachErfolgreichemCommitVersendet() {
        var ergebnis = ZugangStartTesthilfe.startenOhneCommit();

        assertThat(ergebnis.alarme()).isEmpty();
        ergebnis.committieren();
        assertThat(ergebnis.alarme()).extracting(Befund::status).containsExactly(Befund.ZUGANG_NOTFALL);
    }

    @Test
    void notfallMailWirdNachRollbackNichtVersendet() {
        var ergebnis = ZugangStartTesthilfe.startenOhneCommit();

        ergebnis.zurueckrollen();

        assertThat(ergebnis.alarme()).isEmpty();
    }

    @Test
    void fehlerBeiEinerZustellungVerhindertDieUebrigenNicht() {
        var ergebnis = ZugangStartTesthilfe.startenMitZustellungsfehler();

        ergebnis.committieren();

        assertThat(ergebnis.alarme()).extracting(Befund::gegenstand).containsExactly("landsperre");
    }

    @Test
    void inaktiverBetreiberMandantVerhindertNotfallProtokollierungOhneDenStartScheiternZuLassen() {
        var ergebnis = ZugangStartTesthilfe.betreiberNichtAktivStarten();

        assertThat(ergebnis.protokoll().eintraege()).isEmpty();
        assertThat(ergebnis.alarme()).isEmpty();
    }

    @Test
    @Tag("spec-16")
    @Tag("req-10.1")
    void landsperreAusProtokolliertJedenStartUndDrosseltDenAlarm() {
        var ergebnis = ZugangStartTesthilfe.landsperreStarten(2, "aus");
        assertThat(ergebnis.protokoll().eintraege()).hasSize(2).allSatisfy(eintrag -> {
            assertThat(eintrag.eintrag().aktion()).isEqualTo(ProtokollAktion.ZUGANG_NOTFALL);
            assertThat(eintrag.eintrag().details().grund()).isEqualTo("ARCHIV_LANDSPERRE");
        });
        assertThat(ergebnis.alarme()).singleElement().satisfies(befund -> {
            assertThat(befund.status()).isEqualTo(Befund.ZUGANG_NOTFALL);
            assertThat(befund.gegenstand()).isEqualTo("landsperre");
        });
    }

    @Test
    void landsperreEinLoestKeinenNotfallAusUndUngueltigerWertBrichtAb() {
        var ergebnis = ZugangStartTesthilfe.landsperreStarten(1, "ein");
        assertThat(ergebnis.protokoll().eintraege()).isEmpty();
        assertThat(ergebnis.alarme()).isEmpty();
        assertThatThrownBy(() -> ZugangStartTesthilfe.landsperreStarten(1, "ungueltig"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ARCHIV_LANDSPERRE");
    }

    @Test
    void auchLeereUndLeeraumwerteDerUmgebungWerdenAbgelehnt() {
        for (String wert : new String[] {"", " "}) {
            var config = new SmallRyeConfigBuilder()
                    .withSources(new PropertiesConfigSource(Map.of("ARCHIV_LANDSPERRE", wert), "test"))
                    .build();
            var roh = config.getConfigValue("ARCHIV_LANDSPERRE");
            assertThatThrownBy(() -> ZugangZustandStart.landsperreAus("ein", roh))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("ARCHIV_LANDSPERRE");
        }
    }

    @Test
    void beideNotfallschalterWerdenGetrenntErfasst() {
        var ergebnis = ZugangStartTesthilfe.starten(1, true, "aus");
        assertThat(ergebnis.protokoll().eintraege()).hasSize(2);
        assertThat(ergebnis.alarme()).extracting(Befund::gegenstand).containsExactly("tailnet", "landsperre");
    }
}
