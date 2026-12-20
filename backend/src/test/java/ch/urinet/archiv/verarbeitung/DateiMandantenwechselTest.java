package ch.urinet.archiv.verarbeitung;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.DateiRolle;
import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.mandant.application.MandantBucket;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.VerarbeitungTestHilfe.Quelle;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.OcrTestdateien;
import ch.urinet.archiv.verarbeitung.adapter.out.ocr.WerkzeugImageTestRessource;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.common.TestResourceScope;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
@Tag("start-4")
@TestProfile(AuftragSchemaNachFehlerTest.EineVerbindung.class)
@WithTestResource(value = WerkzeugImageTestRessource.class, scope = TestResourceScope.MATCHING_RESOURCES)
class DateiMandantenwechselTest {
    private record Dokument(String mandant, UUID id, byte[] original, String text) {
    }

    @Inject AuftragTestHilfe auftraege;
    @Inject VerarbeitungTestHilfe verarbeitung;
    @Inject MandantBucket buckets;
    @Inject AblagePort ablage;
    @Inject AgroalDataSource datenbank;
    @ConfigProperty(name = "archiv.ablage.bucket-praefix") String bucketPraefix;

    private final List<Dokument> dokumente = new ArrayList<>();

    @BeforeEach
    void vorbereiten() throws Exception {
        auftraege.vorbereiten();
        for (String code : List.of("urinet", "vhf-gsk")) {
            buckets.einrichten(new MandantCode(code).bucket(bucketPraefix));
        }
    }

    @AfterEach
    void aufraeumen() throws Exception {
        for (Dokument dokument : dokumente) {
            for (String typ : List.of("VERARBEITEN", "KI_VORSCHLAG")) {
                AuftragRestPruefung.loeschen(datenbank, verarbeitung.auftraege(typ, dokument.id()));
            }
            MandantCode mandant = new MandantCode(dokument.mandant());
            ablage.loeschenEingang(mandant, VerarbeitungTestHilfe.JAHR, dokument.id());
            ablage.abgeleiteteBereinigen(mandant, VerarbeitungTestHilfe.JAHR, dokument.id(), List.of());
            Testdokumente.loeschen(datenbank, dokument.mandant(), List.of(dokument.id()));
        }
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-1.6")
    void verarbeiteteDateienBleibenBeimWechselImJeweiligenMandanten() throws Exception {
        for (String code : List.of("urinet", "vhf-gsk", "urinet")) {
            String text = "Synthetische Seite " + code + " " + UUID.randomUUID();
            byte[] original = OcrTestdateien.textPdf(text);
            UUID id = verarbeitung.anlegen(code, "UPLOAD",
                    List.of(new Quelle(DateiRolle.ORIGINAL, 1, "pdf", "application/pdf", original)));
            dokumente.add(new Dokument(code, id, original, text));
            verarbeitung.einreihen(code, id);
        }

        for (Dokument dokument : dokumente) {
            auftraege.einenStarten().get(5, TimeUnit.MINUTES);
            assertThat(verarbeitung.auftragStatus("VERARBEITEN", dokument.id())).containsExactly("FERTIG");
            assertThat(verarbeitung.dokument(dokument.mandant(), dokument.id()))
                    .containsEntry("status", dokument.mandant().equals("urinet") ? "VERARBEITUNG" : "EINGANGSKORB");
            assertThat((String) verarbeitung.dokument(dokument.mandant(), dokument.id()).get("volltext"))
                    .contains(dokument.text());
            String[] original = verarbeitung.dateien(dokument.mandant(), dokument.id()).get("ORIGINAL-1");
            Path heruntergeladen = verarbeitung.herunterladen(dokument.mandant(), original[1], original[2]);
            try {
                assertThat(Files.readAllBytes(heruntergeladen)).isEqualTo(dokument.original());
            } finally {
                Files.deleteIfExists(heruntergeladen);
            }
            String anderer = dokument.mandant().equals("urinet") ? "vhf-gsk" : "urinet";
            assertThat(verarbeitung.dateien(anderer, dokument.id())).isEmpty();
            assertThat(verarbeitung.versionen(anderer, VerarbeitungTestHilfe.eingangOrdner(dokument.id()))).isEmpty();
            assertThat(verarbeitung.versionen(anderer, VerarbeitungTestHilfe.vorschauOrdner(dokument.id()))).isEmpty();
            assertThat(verarbeitung.objektversionen(dokument.mandant(),
                    VerarbeitungTestHilfe.vorschauOrdner(dokument.id()))).isNotEmpty();
        }
    }
}
