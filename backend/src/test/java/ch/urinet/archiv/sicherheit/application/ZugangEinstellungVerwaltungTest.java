package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ZugangEinstellungVerwaltungTest {

    @Test
    void verwendetDenGesperrtenAltzustandUndVeroeffentlichtErstNachCommit() {
        ZugangEinstellung vorher = einstellung(7, false, false);
        ZugangEinstellung aktuell = einstellung(8, true, true);
        TestTransaktionsRegistrierung transaktionen = new TestTransaktionsRegistrierung();
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        TestAlarmSpeicher alarme = new TestAlarmSpeicher();
        ZugangEinstellungPort einstellungen = port(new Aenderung(vorher, aktuell));
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen);
        cache.veroeffentlichen(vorher);
        ZugangEinstellungVerwaltung verwaltung = new ZugangEinstellungVerwaltung(
                einstellungen, cache, protokoll, alarme, transaktionen, "urinet");

        assertThat(verwaltung.aendern(7, true, true, true, true, "benutzer")).isEqualTo(aktuell);

        assertThat(protokoll.eintraege()).singleElement().satisfies(eintrag ->
                assertThat(eintrag.eintrag().details().grund())
                        .isEqualTo("NUR_TAILNET=false->true;AUSNAHME_WEBSEITEN=false->true"));
        assertThat(alarme.vorgemerkt()).singleElement()
                .satisfies(befund -> assertThat(befund.gegenstand()).isEqualTo("version-8"));
        assertThat(cache.stand()).contains(vorher);

        transaktionen.committieren();

        assertThat(cache.stand()).contains(aktuell);
    }

    @Test
    void veroeffentlichtDenGeaendertenZustandNichtNachRollback() {
        ZugangEinstellung vorher = einstellung(7, false, false);
        ZugangEinstellung aktuell = einstellung(8, true, true);
        TestTransaktionsRegistrierung transaktionen = new TestTransaktionsRegistrierung();
        ZugangZustandCache cache = new ZugangZustandCache(port(new Aenderung(vorher, aktuell)));
        cache.veroeffentlichen(vorher);
        ZugangEinstellungVerwaltung verwaltung = new ZugangEinstellungVerwaltung(
                port(new Aenderung(vorher, aktuell)), cache,
                new InMemoryZugriffProtokoll(eintrag -> { }), new TestAlarmSpeicher(),
                transaktionen, "urinet");

        verwaltung.aendern(7, true, true, true, true, "benutzer");
        transaktionen.zurueckrollen();

        assertThat(cache.stand()).contains(vorher);
    }

    @Test
    void noOpAendertWederProtokollAlarmNochCache() {
        ZugangEinstellung stand = einstellung(7, false, false);
        TestTransaktionsRegistrierung transaktionen = new TestTransaktionsRegistrierung();
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        TestAlarmSpeicher alarme = new TestAlarmSpeicher();
        ZugangEinstellungPort einstellungen = port(new Aenderung(stand, stand));
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen);
        cache.veroeffentlichen(stand);
        ZugangEinstellungVerwaltung verwaltung = new ZugangEinstellungVerwaltung(
                einstellungen, cache, protokoll, alarme, transaktionen, "urinet");

        assertThat(verwaltung.aendern(7, false, false, true, true, "benutzer")).isEqualTo(stand);

        assertThat(protokoll.eintraege()).isEmpty();
        assertThat(alarme.vorgemerkt()).isEmpty();
        assertThat(transaktionen.anzahl()).isZero();
        assertThat(cache.stand()).contains(stand);
    }

    private static ZugangEinstellungPort port(Aenderung aenderung) {
        return new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                throw new AssertionError("Altzustand darf nicht ungesperrt gelesen werden");
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet,
                                     boolean ausnahmeWebseiten, String benutzer) {
                return aenderung;
            }
        };
    }

    private static ZugangEinstellung einstellung(int version, boolean nurTailnet, boolean ausnahmeWebseiten) {
        return new ZugangEinstellung(version, nurTailnet, ausnahmeWebseiten, Optional.empty(), Instant.EPOCH);
    }

    private static final class TestAlarmSpeicher implements AlarmSpeicher {
        private final List<Befund> vorgemerkt = new ArrayList<>();

        @Override
        public void abgleichen(MandantCode mandant, Befund.Quelle quelle, Collection<Befund> befunde) {
        }

        @Override
        public void vormerken(MandantCode mandant, Befund befund) {
            vorgemerkt.add(befund);
        }

        @Override
        public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
            return Optional.empty();
        }

        @Override
        public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) {
        }

        @Override
        public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
        }

        private List<Befund> vorgemerkt() {
            return List.copyOf(vorgemerkt);
        }
    }

    private static final class TestTransaktionsRegistrierung implements TransactionSynchronizationRegistry {
        private final List<Synchronization> synchronisationen = new ArrayList<>();
        private final Map<Object, Object> ressourcen = new HashMap<>();

        @Override
        public Object getTransactionKey() {
            return this;
        }

        @Override
        public void putResource(Object schluessel, Object wert) {
            ressourcen.put(schluessel, wert);
        }

        @Override
        public Object getResource(Object schluessel) {
            return ressourcen.get(schluessel);
        }

        @Override
        public void registerInterposedSynchronization(Synchronization synchronisation) {
            synchronisationen.add(synchronisation);
        }

        @Override
        public void setRollbackOnly() {
        }

        @Override
        public boolean getRollbackOnly() {
            return false;
        }

        @Override
        public int getTransactionStatus() {
            return Status.STATUS_ACTIVE;
        }

        private int anzahl() {
            return synchronisationen.size();
        }

        private void committieren() {
            abschliessen(Status.STATUS_COMMITTED);
        }

        private void zurueckrollen() {
            abschliessen(Status.STATUS_ROLLEDBACK);
        }

        private void abschliessen(int status) {
            List<Synchronization> abgeschlossen = List.copyOf(synchronisationen);
            synchronisationen.clear();
            abgeschlossen.forEach(synchronisation -> {
                if (status == Status.STATUS_COMMITTED) {
                    synchronisation.beforeCompletion();
                }
                synchronisation.afterCompletion(status);
            });
        }
    }
}
