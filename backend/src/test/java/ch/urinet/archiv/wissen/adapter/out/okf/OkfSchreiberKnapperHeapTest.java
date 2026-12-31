package ch.urinet.archiv.wissen.adapter.out.okf;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.wissen.domain.Seitentyp;
import ch.urinet.archiv.wissen.domain.Wissensseite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipFile;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "archiv.speicher-test", matches = "true")
class OkfSchreiberKnapperHeapTest {

    private static final int ANZAHL_SEITEN = 6_000;
    private static final String BESCHREIBUNG = "x".repeat(12 * 1024);

    @Test
    void grosserIndexWirdUnterKnappemHeapGeschrieben(@TempDir Path temp) throws Exception {
        Set<String> pfade = IntStream.range(0, ANZAHL_SEITEN)
                .mapToObj(OkfSchreiberKnapperHeapTest::pfad)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        OkfSchreiber.Paket paket = new OkfSchreiber.Paket(new MandantCode("probe"), "human:test", "lokal",
                Instant.EPOCH, "test", pfade);
        Iterable<OkfSchreiber.Seite> seiten = () -> IntStream.range(0, ANZAHL_SEITEN)
                .mapToObj(OkfSchreiberKnapperHeapTest::seite).iterator();
        Path zipPfad = temp.resolve("wissen.zip");
        try (OutputStream ziel = Files.newOutputStream(zipPfad)) {
            OkfSchreiber.schreiben(paket, seiten, java.util.List.of(), ziel);
        }

        try (ZipFile zip = new ZipFile(zipPfad.toFile())) {
            var index = zip.getEntry("index.md");
            assertThat(index).isNotNull();
            assertThat(index.getSize()).isGreaterThan(Runtime.getRuntime().maxMemory());
            try (InputStream inhalt = zip.getInputStream(index)) {
                assertThat(inhalt.transferTo(OutputStream.nullOutputStream())).isEqualTo(index.getSize());
            }
        }
    }

    private static String pfad(int nummer) {
        return "konzepte/seite-" + nummer;
    }

    private static OkfSchreiber.Seite seite(int nummer) {
        String pfad = pfad(nummer);
        Wissensseite seite = new Wissensseite(UUID.nameUUIDFromBytes(pfad.getBytes(StandardCharsets.UTF_8)),
                pfad, Seitentyp.KONZEPT, "Titel", BESCHREIBUNG, List.of(),
                Wissensseite.Status.AKTIV, null, List.of(), Wissensseite.Vertraulichkeit.NORMAL,
                "Kurzer Inhalt.", 1, "human:test", Instant.EPOCH, "human:test", Instant.EPOCH, false, false, null);
        return new OkfSchreiber.Seite(seite, Map.of(), Map.of());
    }
}
