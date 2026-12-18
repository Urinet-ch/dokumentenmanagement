package ch.urinet.archiv.ki.adapter.in.kommando;

import ch.urinet.archiv.ki.application.KiProbelaufVerwaltung;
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
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "urinet", "--wer", "test-betreiber",
                "--max", "20"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("auswerten", "urinet", "--lauf", "kein-uuid"))).isEmpty();
        assertThat(KiProbelaufKommando.lesen(List.of("starten", "unbekannt!", "--wer", "test-betreiber",
                "--max", "20", "--bis", "2026-12-19T00:00:00Z"))).isEmpty();
    }

    @Test
    void warntVorBetriebsstartBisDerProbeMarkerImEingangskorbSichtbarIst() {
        UUID laufId = UUID.randomUUID();
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        String warnung = "Bis Aufgabe 18.7 keinen Probelauf im Betrieb starten";
        KiProbelaufVerwaltung verwaltung = new KiProbelaufVerwaltung(null, null) {
            @Override
            public UUID starten(int maxDokumente, Instant ablauf, String wer, Instant jetzt) {
                assertThat(ausgabe.toString()).contains(warnung);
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
        assertThat(ausgabe.toString()).contains("WARNUNG", warnung, laufId.toString());
    }
}
