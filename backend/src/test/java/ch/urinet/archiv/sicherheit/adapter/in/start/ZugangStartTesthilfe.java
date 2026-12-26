package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort.Aenderung;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class ZugangStartTesthilfe {

    private ZugangStartTesthilfe() {
    }

    public static Ergebnis notausStarten(int anzahl) {
        return starten(anzahl, true, "ein");
    }

    public static Ergebnis landsperreStarten(int anzahl, String landsperre) {
        return starten(anzahl, false, landsperre);
    }

    public static Ergebnis starten(int anzahl, boolean notaus, String landsperre) {
        return starten(anzahl, notaus, landsperre, true, true);
    }

    public static Ergebnis startenOhneCommit() {
        return starten(1, true, "ein", true, false);
    }

    public static Ergebnis startenMitZustellungsfehler() {
        return starten(1, true, "aus", true, false, befund -> befund.gegenstand().equals("tailnet"));
    }

    public static Ergebnis betreiberNichtAktivStarten() {
        return starten(1, true, "ein", false, true);
    }

    private static Ergebnis starten(int anzahl, boolean notaus, String landsperre,
                                    boolean betreiberAktiv, boolean commit) {
        return starten(anzahl, notaus, landsperre, betreiberAktiv, commit, befund -> false);
    }

    private static Ergebnis starten(int anzahl, boolean notaus, String landsperre,
                                    boolean betreiberAktiv, boolean commit,
                                    Predicate<Befund> zustellungsfehler) {
        ZugangEinstellungPort einstellungen = new ZugangEinstellungPort() {
            @Override
            public ZugangEinstellung lesen() {
                return new ZugangEinstellung(3, true, false, Optional.empty(), Instant.EPOCH);
            }

            @Override
            public Aenderung aendern(int erwarteteVersion, boolean nurTailnet, boolean ausnahmeWebseiten,
                                     String benutzer) {
                throw new UnsupportedOperationException();
            }
        };
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen, notaus);
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        List<Befund> alarme = new ArrayList<>();
        TestTransaktionsRegistrierung transaktionen = new TestTransaktionsRegistrierung();
        InhaberBenachrichtigung zustellung = benachrichtigung(alarme, true, zustellungsfehler);
        ZugangZustandStart start = new ZugangZustandStart(cache, protokoll, zustellung,
                new TestAlarmSpeicher(), register(betreiberAktiv), transaktionen,
                "urinet", landsperre, "api", true);

        for (int i = 0; i < anzahl; i++) {
            start.beimStart(null);
            if (commit) {
                transaktionen.committieren();
            }
        }

        return new Ergebnis(cache, protokoll, alarme,
                transaktionen::committieren, transaktionen::zurueckrollen);
    }

    public static void apiStart(ZugangZustandCache cache, ZugriffProtokoll protokoll,
                                InhaberBenachrichtigung benachrichtigung, AlarmSpeicher alarme,
                                MandantRegister register) {
        ZugangZustandStart start = new ZugangZustandStart(cache, protokoll, benachrichtigung, alarme,
                register, new TestTransaktionsRegistrierung(), "urinet", "ein", "api", true);
        start.beimStart(null);
    }

    private static MandantRegister register(boolean aktiv) {
        return new MandantRegister() {
            public boolean existiert(MandantCode code) { return true; }
            public void eintragen(Mandant mandant) { throw new UnsupportedOperationException(); }
            public List<Mandant> aktive() {
                return aktiv ? List.of(new Mandant(new MandantCode("urinet"), "", "", "", null, true)) : List.of();
            }
            public Optional<Instant> erstellt(MandantCode code) { return Optional.empty(); }
        };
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

    private static final class TestAlarmSpeicher implements AlarmSpeicher {
        private final Set<String> gemeldet = new HashSet<>();

        public void abgleichen(MandantCode mandant, Befund.Quelle quelle, Collection<Befund> befunde) {
            Set<String> aktuell = new HashSet<>();
            befunde.forEach(b -> aktuell.add(b.schluessel()));
            gemeldet.retainAll(aktuell);
        }

        @Override
        public void vormerken(MandantCode mandant, Befund befund) {
            gemeldet.add(befund.schluessel());
        }

        public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
            return gemeldet.add(befund.schluessel()) ? Optional.of(Instant.EPOCH) : Optional.empty();
        }

        public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) { }

        public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
            gemeldet.remove(befund.schluessel());
        }
    }

    static InhaberBenachrichtigung benachrichtigung(List<Befund> alarme) {
        return benachrichtigung(alarme, true);
    }

    static InhaberBenachrichtigung benachrichtigung(List<Befund> alarme, boolean zustellen) {
        return benachrichtigung(alarme, zustellen, befund -> false);
    }

    private static InhaberBenachrichtigung benachrichtigung(List<Befund> alarme, boolean zustellen,
                                                            Predicate<Befund> fehler) {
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
                if (fehler.test(befund)) {
                    throw new IllegalStateException("Testfehler der Zustellung");
                }
                alarme.add(befund);
                return zustellen;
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

    public record Ergebnis(ZugangZustandCache cache, InMemoryZugriffProtokoll protokoll, List<Befund> alarme,
                           Runnable commit, Runnable rollback) {
        public void committieren() {
            commit.run();
        }

        public void zurueckrollen() {
            rollback.run();
        }
    }
}
