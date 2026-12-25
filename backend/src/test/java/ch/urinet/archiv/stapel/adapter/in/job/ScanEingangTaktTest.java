package ch.urinet.archiv.stapel.adapter.in.job;

import ch.urinet.archiv.gemeinsam.LogMitschnitt;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.ScanProfil;
import ch.urinet.archiv.stapel.application.StapelEmpfang;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;

import static org.assertj.core.api.Assertions.assertThat;

class ScanEingangTaktTest {
    @TempDir Path wurzel;

    @Test
    void fehlerablageWirdVorDerPlatzpruefungBereinigt() throws Exception {
        for (String profil : new String[]{"stapel", "einzeln", "glas"}) {
            Files.createDirectories(wurzel.resolve("scan-urinet").resolve(profil));
        }
        List<String> schritte = new ArrayList<>();
        StapelEmpfang empfang = new StapelEmpfang(null, null, null, null, wurzel.toString(), 100) {
            @Override
            public int fehlerAufraeumen() {
                schritte.add("bereinigen");
                return 0;
            }

            @Override
            public void platzPruefen() {
                schritte.add("platz");
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null);
        var takt = new ScanEingangTakt(empfang, kontext, "worker", "A", wurzel.toString(),
                Optional.of("scan-urinet=urinet"), Duration.ofNanos(1), ".*\\.part", 5);

        takt.einmal();

        assertThat(schritte).containsExactly("bereinigen", "platz");
    }

    @Test
    void ersterFehlerNachBeanspruchenWirdProtokolliert() throws Exception {
        for (String profil : new String[]{"stapel", "einzeln", "glas"}) {
            Files.createDirectories(wurzel.resolve("scan-urinet").resolve(profil));
        }
        Path datei = Files.writeString(wurzel.resolve("scan-urinet/stapel/geheim.pdf"), "synthetisch");
        Path claim = Files.createDirectories(wurzel.resolve(".worker/urinet/stapel")).resolve("claim.pdf");
        StapelEmpfang empfang = new StapelEmpfang(null, null, null, null, wurzel.toString(), 100) {
            @Override
            public void annehmen(MandantCode mandant, ScanProfil profil, Path pfad, BasicFileAttributes attribute)
                    throws IOException {
                Files.move(pfad, claim);
                throw new IllegalStateException("geheimer Inhalt");
            }
        };
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public void mit(MandantCode code, Runnable arbeit) {
                arbeit.run();
            }
        };
        var takt = new ScanEingangTakt(empfang, kontext, "worker", "A", wurzel.toString(),
                Optional.of("scan-urinet=urinet"), Duration.ofNanos(1), ".*\\.part", 5);

        try (LogMitschnitt log = LogMitschnitt.starten()) {
            takt.einmal();
            takt.einmal();
            assertThat(log.eintraege()).anySatisfy(eintrag -> {
                assertThat(eintrag.getLevel()).isEqualTo(Level.WARNING);
                assertThat(log.nachricht(eintrag)).contains("Scan-Empfang", "IllegalStateException")
                        .doesNotContain("geheim.pdf", "geheimer Inhalt");
            });
        }
        assertThat(datei).doesNotExist();
        assertThat(claim).exists();
    }
}
