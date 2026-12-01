package ch.urinet.archiv.stapel.adapter.out.pdf;

import ch.urinet.archiv.stapel.application.StapelPdfAuszug;
import ch.urinet.archiv.stapel.application.StapelPdfSeitenzahl;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Erstellt eine nicht gerasterte PDF-Kopie der ausgewählten Originalseiten. */
@ApplicationScoped
public class PdfBoxStapelPdfAuszug implements StapelPdfAuszug, StapelPdfSeitenzahl {
    private static final long MAX_ZWISCHENABLAGE = 512L * 1024 * 1024;

    @Override
    public void erzeugen(Path original, List<Integer> seiten, Path ziel) throws IOException {
        Objects.requireNonNull(original, "original");
        List<Integer> auswahl = List.copyOf(seiten);
        Objects.requireNonNull(ziel, "ziel");
        if (auswahl.isEmpty()) {
            throw new IllegalArgumentException("Dokument ohne Inhaltsseiten");
        }
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_ZWISCHENABLAGE)
                .setTempDir(ziel.toAbsolutePath().getParent().toFile());
        try (PDDocument quelle = Loader.loadPDF(original.toFile(), cache.streamCache);
             PDDocument auszug = new PDDocument(cache.streamCache)) {
            int anzahl = quelle.getNumberOfPages();
            for (int nummer : auswahl) {
                if (nummer < 1 || nummer > anzahl) {
                    throw new IOException("Seitenbereich des Stapels ist ungültig");
                }
                auszug.importPage(quelle.getPage(nummer - 1));
            }
            auszug.save(ziel.toFile());
        }
    }

    @Override
    public int lesen(Path original) throws IOException {
        Objects.requireNonNull(original, "original");
        var cache = MemoryUsageSetting.setupTempFileOnly(MAX_ZWISCHENABLAGE)
                .setTempDir(original.toAbsolutePath().getParent().toFile());
        try (PDDocument dokument = Loader.loadPDF(original.toFile(), cache.streamCache)) {
            return dokument.getNumberOfPages();
        }
    }
}
