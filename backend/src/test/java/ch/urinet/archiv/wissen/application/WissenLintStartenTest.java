package ch.urinet.archiv.wissen.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import ch.urinet.archiv.wissen.FesteWissensfreischaltung;
import ch.urinet.archiv.wissen.application.WissenIngestPort.BudgetReservierung;
import ch.urinet.archiv.wissen.domain.WissensLint;
import ch.urinet.archiv.wissen.domain.Wissensseite;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WissenLintStartenTest {
    private static final Instant TERMIN = Instant.parse("2027-01-01T04:00:00Z");
    private static final UUID LINT_ID = UUID.fromString("00000000-0000-0000-0000-000000000041");
    private static final UUID ENTWURF_ID = UUID.fromString("00000000-0000-0000-0000-000000000042");

    @Test
    @Tag("req-10.1")
    void laufenderAuftragLehntManuellenStartAbUndUeberspringtGeplantenStart() {
        var test = new StartTest(true, true, true);

        assertThatThrownBy(() -> test.starten.manuell("benutzer"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.STATUS_KONFLIKT));
        assertThat(test.starten.geplant(TERMIN)).isEmpty();

        assertThat(test.auftraege.pruefungenOffeneAuftraege).isEqualTo(2);
        assertThat(test.repository.pruefungenDoppeltermin).isEqualTo(1);
        assertThat(test.repository.akteure).isEmpty();
        assertThat(test.speichern.budgetReservierungen).isZero();
        assertThat(test.speichern.budgetFreigaben).isZero();
        assertThat(test.auftraege.eingereiht).isEmpty();
    }

    @Test
    @Tag("req-22.9")
    void gesperrteFreischaltungLehntManuellenStartAbUndUeberspringtGeplantenStart() {
        var test = new StartTest(false, false, true);

        assertThatThrownBy(() -> test.starten.manuell("benutzer"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.WISSEN_NICHT_FREIGESCHALTET));
        assertThat(test.starten.geplant(TERMIN)).isEmpty();

        assertThat(test.auftraege.pruefungenOffeneAuftraege).isZero();
        assertThat(test.repository.pruefungenDoppeltermin).isZero();
        assertThat(test.repository.akteure).isEmpty();
        assertThat(test.speichern.budgetReservierungen).isZero();
        assertThat(test.speichern.budgetFreigaben).isZero();
        assertThat(test.auftraege.eingereiht).isEmpty();
    }

    @Test
    @Tag("req-13.6")
    void erschoepftesBudgetMeldetManuellFehlerUndSchliesstGeplantenLintOhneAuftrag() {
        var test = new StartTest(true, false, false);

        assertThatThrownBy(() -> test.starten.manuell("benutzer"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.BUDGET));
        assertThat(test.starten.geplant(TERMIN)).contains(LINT_ID);

        assertThat(test.auftraege.pruefungenOffeneAuftraege).isEqualTo(2);
        assertThat(test.repository.pruefungenDoppeltermin).isEqualTo(1);
        assertThat(test.repository.akteure).containsExactly("human:benutzer", WissenLintStarten.SYSTEM);
        assertThat(test.repository.abgeschlossen).isNotNull();
        assertThat(test.repository.abgeschlossen.unvollstaendig()).isTrue();
        assertThat(test.repository.abgeschlossen.hinweis()).isEqualTo("Budget erschöpft");
        assertThat(test.repository.abgeschlossen.hatAenderungen()).isFalse();
        assertThat(test.repository.abgeschlossen.fortschritt().befunde())
                .extracting(WissensLint.Befund::code).containsExactly("BUDGET_ERSCHOEPFT");
        assertThat(test.speichern.budgetReservierungen).isEqualTo(2);
        assertThat(test.speichern.budgetFreigaben).isZero();
        assertThat(test.auftraege.eingereiht).isEmpty();
    }

    private static final class StartTest {
        private final StartRepository repository = new StartRepository();
        private final StartSpeichern speichern;
        private final StartAuftraege auftraege;
        private final WissenLintStarten starten;

        private StartTest(boolean freigeschaltet, boolean auftragLaeuft, boolean budgetReserviert) {
            speichern = new StartSpeichern(budgetReserviert);
            auftraege = new StartAuftraege(auftragLaeuft);
            var konfiguration = new WissenKonfiguration("test-modell", 30_000, 15, 60_000, 20_000,
                    12_000, 600_000, 1_000_000);
            starten = new WissenLintStarten(repository, speichern, konfiguration, null, auftraege, "zeitplan",
                    freigeschaltet ? FesteWissensfreischaltung.ein() : FesteWissensfreischaltung.aus());
        }
    }

    private static final class StartRepository implements WissenLintRepository {
        private final List<String> akteure = new ArrayList<>();
        private int pruefungenDoppeltermin;
        private Abgeschlossen abgeschlossen;

        @Override public void budgetsperre() { throw new AssertionError("Unerwarteter Aufruf"); }
        @Override public long lintVerbrauch(UUID entwurfId) { throw new AssertionError("Unerwarteter Aufruf"); }
        @Override public List<Wissensseite> seitenLaden() {
            throw new AssertionError("Unerwarteter Aufruf");
        }
        @Override public UUID anlegen(String akteur, String modell) {
            akteure.add(akteur);
            return LINT_ID;
        }
        @Override public boolean zeitplanBereits(Instant termin) {
            pruefungenDoppeltermin++;
            assertThat(termin).isEqualTo(TERMIN);
            return false;
        }
        @Override public Optional<Lauf> laden(UUID id) {
            assertThat(id).isEqualTo(LINT_ID);
            return Optional.of(new Lauf(id, ENTWURF_ID, akteure.get(akteure.size() - 1), "test-modell",
                    "PLANUNG", 0, 0, Fortschritt.leer()));
        }
        @Override public void fortschritt(UUID id, String schritt, Fortschritt fortschritt, long ein, long aus) {
            throw new AssertionError("Unerwarteter Aufruf");
        }
        @Override public void abschliessen(UUID id, Fortschritt fortschritt, long ein, long aus,
                                            boolean unvollstaendig, String hinweis, boolean hatAenderungen) {
            assertThat(id).isEqualTo(LINT_ID);
            abgeschlossen = new Abgeschlossen(fortschritt, unvollstaendig, hinweis, hatAenderungen);
        }
        @Override public Map<WissensLint.PaarId, Instant> paarZeiten() {
            throw new AssertionError("Unerwarteter Aufruf");
        }
    }

    private static final class StartSpeichern extends WissenLintSpeichern {
        private final boolean budgetReserviert;
        private int budgetReservierungen;
        private int budgetFreigaben;

        private StartSpeichern(boolean budgetReserviert) {
            super(null, null, null, null, null, null, null, 100, 30);
            this.budgetReserviert = budgetReserviert;
        }

        @Override public BudgetReservierung budgetReservieren(UUID entwurfId, long tokens, Instant jetzt) {
            assertThat(entwurfId).isEqualTo(ENTWURF_ID);
            assertThat(tokens).isEqualTo(1);
            budgetReservierungen++;
            return new BudgetReservierung(budgetReserviert ? UUID.randomUUID() : null, !budgetReserviert);
        }

        @Override public void budgetFreigeben(UUID id) {
            budgetFreigaben++;
        }
    }

    private static final class StartAuftraege extends AuftragService {
        private final boolean auftragLaeuft;
        private int pruefungenOffeneAuftraege;
        private final List<Nutzlast> eingereiht = new ArrayList<>();

        private StartAuftraege(boolean auftragLaeuft) {
            super(null, null, null, null);
            this.auftragLaeuft = auftragLaeuft;
        }

        @Override public OptionalLong offen(AuftragTyp typ, Optional<String> schluessel, boolean sperren) {
            assertThat(typ).isEqualTo(WissenLintSpeichern.TYP);
            assertThat(schluessel).isEmpty();
            assertThat(sperren).isTrue();
            pruefungenOffeneAuftraege++;
            return auftragLaeuft ? OptionalLong.of(1) : OptionalLong.empty();
        }

        @Override public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
            assertThat(typ).isEqualTo(WissenLintSpeichern.TYP);
            eingereiht.add(nutzlast);
            return eingereiht.size();
        }
    }

    private record Abgeschlossen(WissenLintRepository.Fortschritt fortschritt, boolean unvollstaendig,
                                 String hinweis, boolean hatAenderungen) {
    }
}
