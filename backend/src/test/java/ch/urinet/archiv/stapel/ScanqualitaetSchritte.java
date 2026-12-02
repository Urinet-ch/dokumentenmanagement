package ch.urinet.archiv.stapel;

import ch.urinet.archiv.dokument.domain.Scanqualitaet;
import ch.urinet.archiv.stapel.adapter.out.pdf.PdfBoxSeitenAnalyse;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import io.cucumber.java.After;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class ScanqualitaetSchritte {
    private Path pdf;
    private List<Scanqualitaet.Vermerk> vermerke;

    @Angenommen("ein synthetischer Stapel enthält Inhaltsseiten mit {int} und {int} dpi sowie eine leere Seite")
    public void stapel(int ersteDpi, int zweiteDpi) throws IOException {
        pdf = Files.createTempFile("scanqualitaet-", ".pdf");
        try (PDDocument dokument = new PDDocument()) {
            for (int dpi : List.of(ersteDpi, zweiteDpi)) {
                PDPage seite = new PDPage(PDRectangle.LETTER);
                dokument.addPage(seite);
                int breite = Math.round(PDRectangle.LETTER.getWidth() * dpi / 72);
                int hoehe = Math.round(PDRectangle.LETTER.getHeight() * dpi / 72);
                BufferedImage bild = new BufferedImage(breite, hoehe, BufferedImage.TYPE_BYTE_GRAY);
                var grafik = bild.createGraphics();
                try {
                    grafik.setColor(Color.WHITE);
                    grafik.fillRect(0, 0, breite, hoehe);
                    grafik.setColor(Color.BLACK);
                    grafik.fillRect(breite / 4, hoehe / 4, breite / 2, hoehe / 4);
                } finally {
                    grafik.dispose();
                }
                try (PDPageContentStream inhalt = new PDPageContentStream(dokument, seite)) {
                    inhalt.drawImage(LosslessFactory.createFromImage(dokument, bild), 0, 0,
                            PDRectangle.LETTER.getWidth(), PDRectangle.LETTER.getHeight());
                } finally {
                    bild.flush();
                }
            }
            dokument.addPage(new PDPage(PDRectangle.LETTER));
            dokument.save(pdf.toFile());
        }
    }

    @Wenn("die aktive Scanqualitätsprüfung den vorhandenen Seitentext auswertet")
    public void pruefen() throws IOException, InterruptedException {
        var analysierte = new PdfBoxSeitenAnalyse().analysieren(pdf, new BigDecimal("0.005"));
        List<Scanqualitaet.Seite> seiten = analysierte.stream().map(s ->
                new Scanqualitaet.Seite(s.nummer(), s.typ() == AnalysierteSeite.Typ.INHALT, s.aufloesungDpi()))
                .toList();
        vermerke = Scanqualitaet.pruefen(seiten, "\f12345678901234567890\f\f", new BigDecimal("290"), 20);
    }

    @Dann("ist nur die erste Inhaltsseite wegen Auflösung und weniger als {int} Zeichen markiert")
    public void markierung(int grenze) {
        assertThat(grenze).isEqualTo(20);
        assertThat(vermerke).extracting(v -> v.seite() + ":" + v.grund())
                .containsExactly("1:AUFLOESUNG", "1:WENIG_ZEICHEN");
    }

    @After
    public void aufraeumen() throws IOException {
        if (pdf != null) {
            Files.deleteIfExists(pdf);
        }
    }
}
