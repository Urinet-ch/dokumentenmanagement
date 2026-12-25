package ch.urinet.archiv.sicherheit.adapter.in.start;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.sicherheit.application.ZugangEinstellungPort;
import ch.urinet.archiv.sicherheit.application.ZugangZustandCache;
import ch.urinet.archiv.sicherheit.domain.ZugangEinstellung;
import ch.urinet.archiv.verarbeitung.application.InhaberBenachrichtigung;
import ch.urinet.archiv.verarbeitung.application.AlarmSpeicher;
import ch.urinet.archiv.verarbeitung.application.PrueflaufRegister;
import ch.urinet.archiv.verarbeitung.domain.Befund;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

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
        ZugangZustandCache cache = new ZugangZustandCache(einstellungen, notaus);
        InMemoryZugriffProtokoll protokoll = new InMemoryZugriffProtokoll(eintrag -> { });
        List<Befund> alarme = new ArrayList<>();
        ZugangZustandStart start = new ZugangZustandStart(cache, protokoll, benachrichtigung(alarme),
                new TestAlarmSpeicher(), register(), "urinet", landsperre, "api", true);

        for (int i = 0; i < anzahl; i++) {
            start.beimStart(null);
        }

        return new Ergebnis(cache, protokoll, alarme);
    }

    private static MandantRegister register() {
        return new MandantRegister() {
            public boolean existiert(MandantCode code) { return true; }
            public void eintragen(Mandant mandant) { throw new UnsupportedOperationException(); }
            public List<Mandant> aktive() { return List.of(); }
            public Optional<Instant> erstellt(MandantCode code) { return Optional.empty(); }
        };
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

    public record Ergebnis(ZugangZustandCache cache, InMemoryZugriffProtokoll protokoll, List<Befund> alarme) {
    }
}
