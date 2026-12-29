package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** Ursache zur Fehler-ID ohne Meldungen (Req 16.7, Kann 7 aus dem Review von PR #37). */
class ProblemAntwortTest {

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-43")
    void fehlerantwortEnthaeltKeineUrsachenwerte() {
        var fehler = new IllegalArgumentException("probe-inhalt", new SQLException("probe-betrag", "23505"));
        var antwort = ProblemAntwort.fuer(Fehlercode.INTERNER_FEHLER, fehler);
        assertThat(antwort.json()).doesNotContain("probe-inhalt", "probe-betrag", "SQLException", "23505");
        assertThat(antwort.json()).contains(antwort.fehlerId(), Fehlercode.INTERNER_FEHLER.name());
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-43")
    void anmeldungHatEineEinheitlicheAntwortUndIndividuelleLogkennung() {
        try (var log = LogMitschnitt.starten()) {
            var erste = ProblemAntwort.fuer(Fehlercode.NICHT_ANGEMELDET);
            var zweite = ProblemAntwort.fuer(Fehlercode.NICHT_ANGEMELDET, new IllegalStateException());
            assertThat(erste.json()).isEqualTo(zweite.json());
            assertThat(erste.fehlerId()).isNotEqualTo(zweite.fehlerId());
            assertThat(log.volltext()).contains("Fehler 00000000-0000-0000-0000-000000000000:",
                    "ereignis=" + zweite.fehlerId(), "ursache=java.lang.IllegalStateException");
        }
    }

    @Test
    @Tag("spec-13")
    @Tag("req-5.2")
    @Tag("mf-43")
    void ursachenwerteFehlenAuchImProtokoll() {
        String wert = "synthetischer-fehlerwert";
        var fehler = new IllegalStateException(wert, new SQLException("synthetisches SQL-Detail", "23505"));

        try (var log = LogMitschnitt.starten()) {
            var antwort = ProblemAntwort.fuer(Fehlercode.INTERNER_FEHLER, fehler);

            var passendeEintraege = log.eintraege().stream()
                    .filter(eintrag -> log.nachricht(eintrag).contains("Fehler " + antwort.fehlerId() + ":"))
                    .toList();
            assertThat(antwort.json()).doesNotContain(wert, "synthetisches SQL-Detail", "23505");
            assertThat(antwort.status()).isEqualTo(500);
            assertThat(passendeEintraege).hasSize(1);
            assertThat(log.nachricht(passendeEintraege.getFirst()))
                    .contains("fehlercode=INTERNER_FEHLER", "java.lang.IllegalStateException",
                            "java.sql.SQLException[sqlstate=23505]")
                    .doesNotContain(wert, "synthetisches SQL-Detail");
            assertThat(passendeEintraege.getFirst().getThrown()).isNull();
            assertThat(log.volltext()).doesNotContain(wert, "synthetisches SQL-Detail");
        }
    }

    @Test
    void unterdrueckteUrsachenErscheinenNichtInDerUrsachenkette() {
        var fehler = new IllegalStateException("probe-inhalt");
        fehler.addSuppressed(new IllegalArgumentException("probe-zusatz"));
        assertThat(ProblemAntwort.ursachen(fehler)).isEqualTo("java.lang.IllegalStateException");
    }

    @Test
    void ursachenNennenKlassenUndSqlStateOhneMeldung() {
        SQLException sql = new SQLException("Detail: Key (code)=(GEHEIM-4711) already exists.", "23505");
        RuntimeException fehler = new IllegalStateException("GEHEIM-4711", new RuntimeException(sql));

        assertThat(ProblemAntwort.ursachen(fehler)).isEqualTo("java.lang.IllegalStateException"
                + " <- java.lang.RuntimeException <- java.sql.SQLException[sqlstate=23505]");
    }

    @Test
    void zyklischeUndLangeKettenEnden() {
        Exception a = new Exception("a");
        Exception b = new Exception("b", a);
        a.initCause(b);
        Throwable lang = new Error("x");
        for (int i = 0; i < 50; i++) {
            lang = new RuntimeException(lang);
        }

        assertThat(ProblemAntwort.ursachen(a).split(" <- ")).hasSize(2);
        assertThat(ProblemAntwort.ursachen(lang).split(" <- ")).hasSize(10);
    }
}
