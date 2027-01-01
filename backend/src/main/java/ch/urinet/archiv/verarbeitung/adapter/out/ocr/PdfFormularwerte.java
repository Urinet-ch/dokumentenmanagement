package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget;
import org.apache.pdfbox.pdmodel.interactive.form.PDChoice;
import org.apache.pdfbox.pdmodel.interactive.form.PDField;
import org.apache.pdfbox.pdmodel.interactive.form.PDTextField;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Liest sichtbare Formularwerte aus der Eingabe, ohne deren Formular zu verändern. */
final class PdfFormularwerte {
    record Wert(int seite, String text) {
    }

    static List<Wert> lesen(Path pdf, Path arbeitsverzeichnis, Instant frist, Clock uhr) throws IOException {
        var cache = MemoryUsageSetting.setupTempFileOnly(512L * 1024 * 1024)
                .setTempDir(arbeitsverzeichnis.toFile());
        pruefen(frist, uhr);
        try (PDDocument dokument = Loader.loadPDF(pdf.toFile(), cache.streamCache)) {
            return lesen(dokument, frist, uhr);
        }
    }

    static List<Wert> lesen(PDDocument dokument, Instant frist, Clock uhr) throws IOException {
        pruefen(frist, uhr);
        var formular = dokument.getDocumentCatalog().getAcroForm(null);
        if (formular == null || formular.hasXFA() && formular.xfaIsDynamic()) {
            return List.of();
        }
        Map<COSBase, Integer> seiteJeObjekt = seitenZuordnen(dokument, frist, uhr);
        List<Wert> werte = new ArrayList<>();
        int zeichen = 0;
        int felder = 0;
        for (PDField feld : formular.getFieldTree()) {
            pruefen(frist, uhr);
            if (++felder > 100_000) {
                throw new IOException("Zu viele Formularfelder");
            }
            List<String> texte;
            if (feld instanceof PDTextField text && !text.isPassword()) {
                texte = List.of(text.getValue() == null ? "" : text.getValue());
            } else if (feld instanceof PDChoice auswahl) {
                List<String> export = auswahl.getOptionsExportValues();
                List<String> anzeige = auswahl.getOptionsDisplayValues();
                if (export.size() > 100_000 || anzeige.size() > 100_000) {
                    throw new IOException("Zu viele Auswahlwerte");
                }
                Map<String, String> anzeigeJeExport = new HashMap<>();
                for (int i = 0; i < Math.min(export.size(), anzeige.size()); i++) {
                    pruefen(frist, uhr);
                    anzeigeJeExport.putIfAbsent(export.get(i), anzeige.get(i));
                }
                texte = new ArrayList<>();
                for (String wert : auswahl.getValue()) {
                    pruefen(frist, uhr);
                    texte.add(anzeigeJeExport.getOrDefault(wert, wert));
                    if (texte.size() > 100_000) {
                        throw new IOException("Zu viele ausgewählte Werte");
                    }
                }
            } else {
                continue;
            }
            for (PDAnnotationWidget widget : feld.getWidgets()) {
                pruefen(frist, uhr);
                if (widget.isHidden() || widget.isNoView()) {
                    continue;
                }
                Integer index = seiteJeObjekt.get(widget.getCOSObject());
                if (index != null) {
                    for (String text : texte) {
                        if (text != null && !text.isBlank()) {
                            zeichen = Math.addExact(zeichen, text.length());
                            if (zeichen > 100 * 1024 * 1024) {
                                throw new IOException("Formularwerte zu lang");
                            }
                            werte.add(new Wert(index + 1, text));
                        }
                    }
                }
            }
        }
        return List.copyOf(werte);
    }

    /**
     * Seitenindex je Anmerkung, einmal vorab: Sonst suchte jedes Feld alle Seiten ab. Massgebend ist die
     * Anmerkungsliste der Seite; ein Feld, das dort fehlt, wird auch nicht angezeigt.
     */
    private static Map<COSBase, Integer> seitenZuordnen(PDDocument dokument, Instant frist, Clock uhr)
            throws IOException {
        Map<COSBase, Integer> zuordnung = new IdentityHashMap<>();
        int index = 0;
        for (PDPage seite : dokument.getPages()) {
            pruefen(frist, uhr);
            COSArray anmerkungen = seite.getCOSObject().getCOSArray(COSName.ANNOTS);
            for (int i = 0; anmerkungen != null && i < anmerkungen.size(); i++) {
                COSBase anmerkung = anmerkungen.getObject(i);
                if (anmerkung != null) {
                    zuordnung.putIfAbsent(anmerkung, index);
                }
            }
            index++;
        }
        return zuordnung;
    }

    private static void pruefen(Instant frist, Clock uhr) throws IOException {
        if (Thread.currentThread().isInterrupted() || !uhr.instant().isBefore(frist)) {
            throw new IOException("Formularprüfung unterbrochen oder Zeitgrenze erreicht");
        }
    }

    private PdfFormularwerte() {
    }
}
