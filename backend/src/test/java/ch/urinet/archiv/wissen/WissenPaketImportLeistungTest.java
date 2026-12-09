package ch.urinet.archiv.wissen;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class WissenPaketImportLeistungTest {
    @Inject WissenImportSchritte schritte;

    @BeforeEach
    void vorbereiten() throws Exception {
        schritte.vorbereiten();
    }

    @AfterEach
    void aufraeumen() throws Exception {
        schritte.aufraeumen();
    }

    @RepeatedTest(3)
    @Tag("req-19.18")
    @EnabledIfSystemProperty(named = "archiv.wissen-import-leistung", matches = "true")
    void importMitZweihundertSeitenBleibtUnter60Sekunden(RepetitionInfo wiederholung) throws Exception {
        long dauerMs = schritte.importMitZweihundertSynthetischenSeiten();
        System.out.printf(Locale.ROOT, "Wissenspaketimport: 200 Seiten, Lauf %d/3, HTTP %d ms%n",
                wiederholung.getCurrentRepetition(), dauerMs);
        assertThat(dauerMs)
                .as("HTTP-Antwort mit offenem Entwurf in ms (inklusive Client-Overhead)")
                .isLessThanOrEqualTo(60_000);
    }
}
