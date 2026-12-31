package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien.seite;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Zeitüberschreitung mitten in OCRmyPDF (Aufgabe 2.6, Teil b): Der Werkzeug-Dienst beendet den Prozess nach
 * {@code archiv.ocr.zeitgrenze}, der Versuch zählt als Fehlversuch, nichts wird abgelegt oder gespeichert, und der
 * nächste Versuch verarbeitet das Dokument genau einmal. Die Zeitgrenze ist kurz, das erste Dokument lang genug, dass
 * OCRmyPDF sie sicher überschreitet; der Dienst markiert während des Aufrufs das isolierte Auftragsverzeichnis.
 */
@Tag("start-4")
@QuarkusTest
@QuarkusTestResource(value = WerkzeugImageTestRessource.class, restrictToAnnotatedClass = true)
@TestProfile(VerarbeitenZeitgrenzeTest.KurzeZeitgrenze.class)
class VerarbeitenZeitgrenzeTest {

    private static final int SEITEN = 48;
    private static final Path LAUF_BASIS = Path.of("target", "arbeit", "ocr")
            .toAbsolutePath().normalize();

    public static class KurzeZeitgrenze implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("archiv.ocr.zeitgrenze", "PT15S", "archiv.auftrag.zeitgrenze.VERARBEITEN", "PT60S",
                    "archiv.ocr.arbeitsverzeichnis", LAUF_BASIS.toString());
        }
    }

    @Inject
    VerarbeitungTestHilfe hilfe;

    @Inject
    AuftragTestHilfe auftraege;

    @Inject
    AgroalDataSource datenbank;

    @ConfigProperty(name = "archiv.ocr.arbeitsverzeichnis")
    Path arbeitsverzeichnis;

    private Long auftragId;
    private Set<Long> auftraegeVorher = Set.of();

    @BeforeEach
    void vorbereiten() throws Exception {
        hilfe.vorbereiten();
        auftraegeVorher = AuftragRestPruefung.bestand(datenbank);
    }

    @AfterEach
    void aufraeumen() throws Exception {
        if (auftragId != null) {
            AuftragRestPruefung.loeschen(datenbank, List.of(auftragId));
        }
        AuftragRestPruefung.keineNeuen(datenbank, auftraegeVorher);
    }

    @Test
    @DisplayName("SR-B5-02: Wiederholungsverhalten")
    void zeitueberschreitungInOcrMyPdfBeendetAutomatischeWiederholung() throws Exception {
        byte[] pdf = OcrTestdateien.bildPdf(Collections.nCopies(SEITEN, seite(4,
                "Langer Testbeleg", "Zeile mit Text fuer die Texterkennung", "Noch eine Zeile Text")));
        List<Quelle> dateien = List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf", pdf));
        UUID id = hilfe.anlegen("urinet", "SCAN", dateien);
        String[] original = hilfe.dateien("urinet", id).get("ORIGINAL-1");
        assertThat(original).isNotNull();
        List<String> originalVersionen = hilfe.versionen("urinet", original[1]);
        assertThat(originalVersionen).hasSize(1);
        long auftrag = hilfe.einreihen("urinet", id);
        auftragId = auftrag;
        Set<Path> verzeichnisseVorher = verzeichnisse();

        AtomicBoolean ocrmypdfGesehen = new AtomicBoolean();
        AtomicBoolean fertig = new AtomicBoolean();
        CompletableFuture<Void> beobachter = CompletableFuture.runAsync(() -> {
            while (!fertig.get()) {
                if (werkzeugLaeuft().stream().anyMatch(c -> c.equals("ocrmypdf"))) {
                    ocrmypdfGesehen.set(true);
                }
                schlafen();
            }
        });
        try {
            hilfe.abarbeiten();
        } finally {
            fertig.set(true);
            beobachter.get(30, TimeUnit.SECONDS);
        }

        assertThat(ocrmypdfGesehen).as("OCRmyPDF lief beim Abbruch").isTrue();
        assertThat(werkzeugLaeuft()).as("kein Werkzeug-Prozess bleibt zurück").isEmpty();
        assertThat(verzeichnisse()).as("Arbeitsverzeichnisse gelöscht").isEqualTo(verzeichnisseVorher);
        AuftragTestHilfe.Zeile zeile = auftraege.zeile(auftrag);
        assertThat(zeile.status()).isEqualTo("FEHLER");
        assertThat(zeile.versuche()).isEqualTo(1);
        assertThat(zeile.fehler()).startsWith("ocr_zeitgrenze fehler-id=");
        Map<String, Object> dokument = hilfe.dokument("urinet", id);
        assertThat(dokument).containsEntry("status", "FEHLER").containsEntry("s3_pdfa", null)
                .containsEntry("seiten", null).containsEntry("volltext", null);
        assertThat((String) dokument.get("fehler"))
                .contains("Zeitgrenze überschritten")
                .doesNotContain("nach 3 Versuchen");
        assertThat(hilfe.dateien("urinet", id).get("ORIGINAL-1")).containsExactly(original);
        assertThat(hilfe.versionen("urinet", original[1])).containsExactlyElementsOf(originalVersionen);
        assertThat(hilfe.versionen("urinet", VerarbeitungTestHilfe.pdfaSchluessel(id))).isEmpty();
        assertThat(hilfe.versionen("urinet", VerarbeitungTestHilfe.vorschauOrdner(id))).isEmpty();
        assertThat(hilfe.auftraege("KI_VORSCHLAG", id)).isEmpty();
    }

    private List<String> werkzeugLaeuft() {
        if (!Files.isDirectory(arbeitsverzeichnis)) {
            return List.of();
        }
        try (Stream<Path> jobs = Files.list(arbeitsverzeichnis)) {
            return jobs.filter(Files::isDirectory).map(p -> p.resolve(".werkzeug-lauf"))
                    .filter(Files::isRegularFile).map(p -> {
                        try {
                            return Files.readString(p);
                        } catch (NoSuchFileException e) {
                            return "";
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Set<Path> verzeichnisse() throws IOException {
        if (!Files.isDirectory(arbeitsverzeichnis)) {
            return Set.of();
        }
        try (Stream<Path> inhalt = Files.list(arbeitsverzeichnis)) {
            return inhalt.collect(Collectors.toSet());
        }
    }

    private static void schlafen() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
