package ch.urinet.archiv.ki.adapter.in.kommando;

import ch.urinet.archiv.ki.application.KiProbelaufVerwaltung;
import ch.urinet.archiv.ki.domain.KiProbelauf;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class KiProbelaufKommandoTest {

    @Test
    void akzeptiertNurVollstaendigeAufrufeMitMandant() {
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("auswerten", "urinet", "--lauf",
                "7a8a0000-0000-4000-8000-000000000001", "--json"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("abbrechen", "urinet", "--lauf",
                "7a8a0000-0000-4000-8000-000000000001", "--wer", "test-betreiber"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("bereinigen", "urinet"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("bereinigen", "urinet", "--ausfuehren"))).isPresent();
        assertThat(KiProbelaufKommando.lesen(List.of("bereinigen", "urinet", "--ausfuehren", "--ausfuehren")))
                .isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("auswerten", "urinet", "--lauf", "kein-uuid"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "unbekannt!", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"))).isEmpty();
    }

    @Test
    void bereinigtNurAufAusdruecklichenAufrufUndZeigtSchemaUndZaehler() {
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        KiProbelaufVerwaltung verwaltung = new KiProbelaufVerwaltung(null, null) {
            @Override
            public KiProbelauf.Bereinigung probeVorschlaegeBereinigen(boolean ausfuehren) {
                return new KiProbelauf.Bereinigung(ausfuehren ? 2 : 3, ausfuehren ? 0 : 1);
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        KiProbelaufKommando kommando = new KiProbelaufKommando(verwaltung, kontext, new ObjectMapper());
        PrintStream aus = new PrintStream(ausgabe);
        assertThat(kommando.ausfuehren(List.of("bereinigen", "urinet"), aus, aus)).isZero();
        assertThat(ausgabe.toString()).contains("m_urinet", "Trockenlauf", "3", "offene Läufe: 1");
        ausgabe.reset();
        assertThat(kommando.ausfuehren(List.of("bereinigen", "urinet", "--ausfuehren"), aus, aus)).isZero();
        assertThat(ausgabe.toString()).contains("m_urinet", "entfernt", "2");
    }

    @Test
    void kennzeichnetNichtBewertbareFelderInTextUndJson() {
        UUID lauf = UUID.randomUUID();
        var feld = KiProbelauf.FeldAuswertung.auswerten("zusatz.feld", 0, 0, 0, 0);
        var mitVorschlag = KiProbelauf.FeldAuswertung.auswerten("faelligkeit", 0, 0, 20, 0, 20);
        var ergebnis = new KiProbelauf.Auswertung(lauf, KiProbelauf.Status.ABGEBROCHEN,
                20, 0, 0, 1, true, false, false, true, List.of(feld, mitVorschlag));
        KiProbelaufVerwaltung verwaltung = new KiProbelaufVerwaltung(null, null) {
            @Override
            public KiProbelauf.Auswertung auswerten(UUID id) {
                return ergebnis;
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        KiProbelaufKommando kommando = new KiProbelaufKommando(verwaltung, kontext, new ObjectMapper());
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        PrintStream aus = new PrintStream(ausgabe);
        assertThat(kommando.ausfuehren(List.of("auswerten", "urinet", "--lauf", lauf.toString()), aus, aus)).isZero();
        assertThat(ausgabe.toString()).contains("zusatz.feld", "nicht beurteilt", "kein Dokument beurteilbar",
                "faelligkeit", "mit Vorschlag 20", "Vorschlag vorhanden", "abnahmefähig: false");
        ausgabe.reset();
        assertThat(kommando.ausfuehren(List.of("auswerten", "urinet", "--lauf", lauf.toString(), "--json"),
                aus, aus)).isZero();
        assertThat(ausgabe.toString()).contains("\"bewertbar\":false", "\"abnahmeFaehig\":false",
                "\"grundNichtBeurteilt\":\"kein Dokument beurteilbar\"",
                "\"nichtAnwendbarMitVorschlag\":20",
                "\"nichtBeurteilteFelder\":[\"zusatz.feld\"]");
    }

    @Test
    void startMeldetDenProbelaufOhneVeralteteWarnung() {
        UUID laufId = UUID.randomUUID();
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        KiProbelaufVerwaltung verwaltung = new KiProbelaufVerwaltung(null, null) {
            @Override
            public UUID starten(int maxDokumente, Instant ablauf, String wer, Instant jetzt) {
                return laufId;
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        KiProbelaufKommando kommando = new KiProbelaufKommando(verwaltung, kontext, new ObjectMapper());

        int exitCode = kommando.ausfuehren(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"), new PrintStream(ausgabe),
                new PrintStream(new ByteArrayOutputStream()));

        assertThat(exitCode).isZero();
        assertThat(ausgabe.toString()).contains("Probelauf gestartet", laufId.toString())
                .doesNotContain("WARNUNG", "Bis Aufgabe 18.7");
    }
}
