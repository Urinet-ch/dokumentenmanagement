package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ZugangZustandStartTest {

    @Test
    @Tag("spec-16")
    @Tag("req-10.2")
    @Tag("req-10.3")
    void jederStartMitNotausSchreibtProtokollUndLoestAlarmAus() {
        ZugangEinstellungPort einstellungen = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return new ZugangEinstellung(3, true, false, Optional.empty(), Instant.EPOCH);
            }

            @Override
            public ZugangEinstellung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                              String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen, true);
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        List<Befund> alarme = new ArrayList<>();
        InhaberBenachrichtigung benachrichtigung = benachrichtigung(alarme);
        ZugangZustandStart start = new ZugangZustandStart(cache, protokoll, benachrichtigung, "urinet");

        start.beimStart(null);
        start.beimStart(null);

        assertThat(cache.nurTailnet()).isFalse();
        assertThat(protokoll.eintraege()).hasSize(2).allSatisfy(eintrag -> {
            assertThat(eintrag.mandant()).contains(new MandantCode("urinet"));
            assertThat(eintrag.eintrag().benutzer()).contains(Benutzerangaben.SYSTEM_KOMMANDO);
            assertThat(eintrag.eintrag().aktion()).isEqualTo(ProtokollAktion.ZUGANG_NOTFALL);
            assertThat(eintrag.eintrag().ip()).isEmpty();
        });
        assertThat(alarme).extracting(Befund::status).containsExactly(Befund.ZUGANG_NOTFALL, Befund.ZUGANG_NOTFALL);
    }

    private static InhaberBenachrichtigung benachrichtigung(List<Befund> alarme) {
        return new InhaberBenachrichtigung() {
            @Override
            public void archivierungGescheitert(MandantCode mandant, UUID dokumentId, UUID fehlerId) {
            }

            @Override
            public void prueflaufAbweichungen(MandantCode mandant, UUID laufId, PrueflaufRegister.Zaehler zaehler,
                                               List<PrueflaufRegister.Abweichung> erste) {
            }

            @Override
            public void prueflaufAbgebrochen(MandantCode mandant, UUID laufId, int teil,
                                              PrueflaufRegister.Fortsetzung stand,
                                              PrueflaufRegister.Zaehler bisher,
                                              List<PrueflaufRegister.Abweichung> erste, UUID fehlerId) {
            }

            @Override
            public boolean alarm(MandantCode mandant, Befund befund) {
                alarme.add(befund);
                return true;
            }

            @Override
            public boolean mailAbrufGestoert(MandantCode mandant, int fehlschlaege) {
                return false;
            }

            @Override
            public boolean mailNachrichtenGestoert(MandantCode mandant, int fehlschlaege) {
                return false;
            }

            @Override
            public boolean sammelpostfachGestoert(int fehlschlaege) {
                return false;
            }

            @Override
            public boolean sammelpostfachNachrichtenGestoert(int fehlschlaege) {
                return false;
            }
        };
    }
}
