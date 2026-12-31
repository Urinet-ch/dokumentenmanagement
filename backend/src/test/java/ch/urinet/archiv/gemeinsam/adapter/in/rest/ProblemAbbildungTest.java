package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.BestaetigungNoetig;
import ch.urinet.archiv.gemeinsam.domain.EntwurfBefunde;
import ch.urinet.archiv.gemeinsam.domain.RegelVerletzt;
import ch.urinet.archiv.gemeinsam.domain.StepUpNoetig;
import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.PersistenceException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.PSQLState;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("spec-01")
@Tag("req-10.7")
class ProblemAbbildungTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final ProblemAbbildung abbildung =
            new ProblemAbbildung(new AnfragelimitEreignisMelder(registry));

    @Test
    void anmeldungHatEinheitlicheAntwort() {
        try (Response fachfehler = abbildung.fachFehler(new FachFehler(Fehlercode.NICHT_ANGEMELDET));
             Response anmeldung = abbildung.nichtAngemeldet(new io.quarkus.security.AuthenticationFailedException())) {
            assertThat(fachfehler.getStatus()).isEqualTo(401).isEqualTo(anmeldung.getStatus());
            assertThat(fachfehler.getHeaders()).isEqualTo(anmeldung.getHeaders());
            assertThat(fachfehler.getHeaderString("WWW-Authenticate")).isEqualTo("Bearer");
            assertThat(fachfehler.getEntity()).isEqualTo(anmeldung.getEntity());
        }
    }

    @Test
    void deadlockIstEinStatuskonflikt() {
        pruefen(new PSQLException("synthetischer Deadlock", PSQLState.DEADLOCK_DETECTED),
                409, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void deadlockInHibernateUrsachenketteIstEinStatuskonflikt() {
        SQLException deadlock = new PSQLException("synthetischer Deadlock", PSQLState.DEADLOCK_DETECTED);
        pruefen(new PersistenceException("synthetischer Persistenzfehler",
                new IllegalStateException("synthetischer Adapterfehler", deadlock)),
                409, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void abgelaufeneSperrzeitIstEinStatuskonflikt() {
        pruefen(new SQLException("synthetische Sperrzeit", "55P03"), 409, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void fremderSqlStateBleibtEinInternerFehler() {
        pruefen(new SQLException("synthetischer Constraint-Fehler", "23505"),
                500, Fehlercode.INTERNER_FEHLER);
    }

    @Test
    void ungueltigerNumerischerParameterIstEineUngueltigeAnfrage() {
        try (Response antwort = abbildung.framework(new NotFoundException(new NumberFormatException("synthetisch")))) {
            assertThat(antwort.getStatus()).isEqualTo(400);
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"ANFRAGE_UNGUELTIG\"")
                    .doesNotContain("synthetisch", "NumberFormatException");
        }
    }

    @Test
    void fehlendeRessourceBleibtEinNichtGefundenFehler() {
        try (Response antwort = abbildung.framework(new NotFoundException())) {
            assertThat(antwort.getStatus()).isEqualTo(404);
            assertThat(antwort.getHeaderString("Content-Disposition")).isNull();
            assertThat(antwort.getEntity()).asString().contains("\"fehlercode\":\"NICHT_GEFUNDEN\"");
        }
    }

    @Test
    void identitaetsdienstFehlerWerdenMitRetryAfterAbgebildet() {
        try (Response nichtErreichbar = abbildung.fachFehler(
                new ch.urinet.archiv.gemeinsam.domain.FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR));
             Response ueberlastet = abbildung.fachFehler(
                     new ch.urinet.archiv.gemeinsam.domain.FachFehler(Fehlercode.UEBERLASTET))) {
            assertThat(nichtErreichbar.getStatus()).isEqualTo(503);
            assertThat(nichtErreichbar.getHeaderString("Retry-After")).isEqualTo("1");
            assertThat(ueberlastet.getStatus()).isEqualTo(503);
            assertThat(ueberlastet.getHeaderString("Retry-After")).isEqualTo("1");
            assertThat(registry.get(AnfragelimitEreignisMelder.METRIK)
                    .tag("grund", "UEBERLASTET").counter().count()).isEqualTo(1);
        }

        try (Response fehler = abbildung.fachFehler(
                new ch.urinet.archiv.gemeinsam.domain.FachFehler(Fehlercode.IDENTITAETSDIENST_FEHLER))) {
            assertThat(fehler.getStatus()).isEqualTo(502);
            assertThat(fehler.getHeaderString("Retry-After")).isNull();
        }
    }

    @Test
    void websseitenGrenzeLiefertRetryAfterUndGrund() {
        try (Response antwort = abbildung.fachFehler(
                new ZuVieleAnfragen(ZuVieleAnfragen.Grund.UPLOADS, 37))) {
            assertThat(antwort.getStatus()).isEqualTo(429);
            assertThat(antwort.getHeaderString("Retry-After")).isEqualTo("37");
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"ZU_VIELE_ANFRAGEN\"")
                    .contains("\"grund\":\"UPLOADS\"");
        }
    }

    @Test
    void jedeAnfragelimitAblehnungErhoehtDenZaehlerMitFestemGrund() {
        for (ZuVieleAnfragen.Grund grund : ZuVieleAnfragen.Grund.values()) {
            try (Response antwort = abbildung.fachFehler(new ZuVieleAnfragen(grund, 1))) {
                assertThat(antwort.getStatus()).isEqualTo(429);
            }
            assertThat(registry.get(AnfragelimitEreignisMelder.METRIK)
                    .tag("grund", grund.name()).counter().count()).isEqualTo(1);
        }
    }

    @Test
    void budgetAblehnungWirdEinmalGezaehlt() {
        var zaehler = registry.get(AnfragelimitEreignisMelder.METRIK).tag("grund", "BUDGET").counter();
        assertThat(zaehler.count()).isZero();
        try (Response antwort = abbildung.fachFehler(
                new ch.urinet.archiv.gemeinsam.domain.FachFehler(Fehlercode.BUDGET))) {
            assertThat(antwort.getStatus()).isEqualTo(429);
            assertThat(antwort.getHeaderString("Retry-After")).isNull();
        }
        assertThat(zaehler.count()).isEqualTo(1);
    }

    @Test
    void speicherplatzfehlerEnthaeltDieVorgeschriebeneWartezeit() {
        try (Response antwort = abbildung.fachFehler(new FachFehler(Fehlercode.SPEICHERPLATZ_FEHLT))) {
            assertThat(antwort.getStatus()).isEqualTo(503);
            assertThat(antwort.getHeaderString("Retry-After")).isEqualTo("30");
        }
    }

    @Test
    void anfragelimitMeldungenSindJeGrundGedrosselt() {
        AnfragelimitEreignisMelder melder = new AnfragelimitEreignisMelder(new SimpleMeterRegistry());
        try (LogMitschnitt log = LogMitschnitt.starten()) {
            melder.abgelehnt(ZuVieleAnfragen.Grund.ANFRAGEN);
            melder.abgelehnt(ZuVieleAnfragen.Grund.ANFRAGEN);
            assertThat(log.eintraege()).filteredOn(
                    eintrag -> eintrag.getLoggerName().equals(AnfragelimitEreignisMelder.class.getName()))
                    .hasSize(1);
        }
    }

    @Test
    void stepUpFordertErneuteAnmeldungMitDerZulaessigenDauer() {
        try (Response antwort = abbildung.fachFehler(new StepUpNoetig(450))) {
            assertThat(antwort.getStatus()).isEqualTo(401);
            assertThat(antwort.getHeaderString("WWW-Authenticate"))
                    .contains("insufficient_user_authentication", "max_age=\"450\"");
            assertThat(antwort.getEntity()).asString().contains("\"fehlercode\":\"STEP_UP_NOETIG\"");
        }
    }

    @Test
    void regelverletzungEnthaeltNurDieRegelcodesUndMeldungen() {
        var fehler = new RegelVerletzt(java.util.List.of(
                new RegelVerletzt.Befund("datum_pflicht", "Belegdatum fehlt.")));
        try (Response antwort = abbildung.fachFehler(fehler)) {
            assertThat(antwort.getStatus()).isEqualTo(422);
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"REGEL_VERLETZT\"")
                    .contains("\"regeln\":[{\"code\":\"datum_pflicht\",\"meldung\":\"Belegdatum fehlt.\"}]");
        }
    }

    @Test
    void entwurfsbefundNenntDieBefundcodes() {
        try (Response antwort = abbildung.fachFehler(new EntwurfBefunde(java.util.List.of("STUFE_UEBERBLICK")))) {
            assertThat(antwort.getStatus()).isEqualTo(422);
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"ENTWURF_BEFUND\"")
                    .contains("\"befunde\":[\"STUFE_UEBERBLICK\"]");
        }
    }

    @Test
    void ungueltigeKonfigurationNenntDieBefunde() {
        var fehler = new ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig(java.util.List.of(
                new ch.urinet.archiv.gemeinsam.domain.KonfigurationUngueltig.Befund("/arten/0", "required",
                        "Die Datei verletzt das Schema.")));
        try (Response antwort = abbildung.fachFehler(fehler)) {
            assertThat(antwort.getStatus()).isEqualTo(422);
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"KONFIGURATION_UNGUELTIG\"")
                    .contains("\"befunde\":[{\"pfad\":\"/arten/0\",\"code\":\"required\","
                            + "\"meldung\":\"Die Datei verletzt das Schema.\"}]");
        }
    }

    @Test
    void fehlendeBestaetigungNenntAuswirkungen() {
        var fehler = new BestaetigungNoetig(java.util.List.of(
                new BestaetigungNoetig.Auswirkung("chat.aufbewahrungMonate", "Beim nächsten Lauf.", 3L)));
        try (Response antwort = abbildung.fachFehler(fehler)) {
            assertThat(antwort.getStatus()).isEqualTo(409);
            assertThat(antwort.getEntity()).asString()
                    .contains("\"fehlercode\":\"BESTAETIGUNG_NOETIG\"")
                    .contains("\"auswirkung\":[{\"schluessel\":\"chat.aufbewahrungMonate\","
                            + "\"text\":\"Beim nächsten Lauf.\",\"betroffeneDatensaetze\":3}]");
        }
    }

    @Test
    void zyklischeUrsachenketteWirdBegrenzt() {
        Throwable zyklus = new RuntimeException("synthetischer Zyklus") {
            @Override
            public synchronized Throwable getCause() {
                return this;
            }
        };
        pruefen(zyklus, 500, Fehlercode.INTERNER_FEHLER);
    }

    @Test
    void zyklischeUrsachenketteMitDeadlockIstEinStatuskonflikt() {
        SQLException deadlock = new SQLException("synthetischer Deadlock", "40P01");
        Throwable anfang = new RuntimeException("synthetischer Zyklus") {
            @Override
            public synchronized Throwable getCause() {
                return deadlock;
            }
        };
        deadlock.initCause(anfang);
        pruefen(anfang, 409, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void zyklischeUrsachenketteMitFremdemSqlStateBleibtEinInternerFehler() {
        SQLException fremd = new SQLException("synthetischer Constraint-Fehler", "23505");
        Throwable anfang = new RuntimeException("synthetischer Zyklus") {
            @Override
            public synchronized Throwable getCause() {
                return fremd;
            }
        };
        fremd.initCause(anfang);
        pruefen(anfang, 500, Fehlercode.INTERNER_FEHLER);
    }

    private void pruefen(Throwable fehler, int status, Fehlercode code) {
        try (Response antwort = abbildung.unerwartet(fehler)) {
            assertThat(antwort.getStatus()).isEqualTo(status);
            assertThat(antwort.getEntity()).asString().contains("\"fehlercode\":\"" + code.name() + "\"")
                    .doesNotContain("synthetisch");
        }
    }
}
