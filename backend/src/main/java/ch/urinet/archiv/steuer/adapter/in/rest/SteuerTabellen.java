package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class SteuerTabellen {
    private static final String[] SPALTEN = {"Steuerjahr", "Kategoriecode", "Kategorie", "Belegdatum", "Partner",
            "Betrag", "Währung", "Status", "Dokumentreferenz", "Teilbetrag", "Begründung", "Kategoriesumme",
            "Jahressumme"};
    private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.uuuu");

    private SteuerTabellen() {
    }

    public static void csv(OutputStream ziel, List<SteuerExportZeile> zeilen) throws IOException {
        ziel.write(0xEF);
        ziel.write(0xBB);
        ziel.write(0xBF);
        CSVPrinter drucker = new CSVPrinter(new OutputStreamWriter(ziel, StandardCharsets.UTF_8),
                CSVFormat.DEFAULT.builder().setDelimiter(';').setRecordSeparator("\r\n").get());
        drucker.printRecord((Object[]) SPALTEN);
        for (SteuerExportZeile zeile : zeilen) {
            drucker.printRecord(zeile.steuerjahr(), sicher(zeile.kategorieCode()), sicher(zeile.kategorieName()), datum(zeile),
                    sicher(zeile.partner()), zeile.betrag().toPlainString(), sicher(zeile.waehrung()),
                    sicher(zeile.status()), referenz(zeile), zeile.teilbetrag() ? "Ja" : "Nein",
                    sicher(zeile.begruendung()), zeile.kategorieSumme().toPlainString(),
                    zeile.jahresSumme().toPlainString());
        }
        drucker.flush();
    }

    public static void xlsx(OutputStream ziel, List<SteuerExportZeile> zeilen) throws IOException {
        try (Workbook buch = new Workbook(ziel, "UriNet Archiv", "1.0")) {
            Worksheet blatt = buch.newWorksheet("Steuerunterlagen");
            for (int i = 0; i < SPALTEN.length; i++) {
                blatt.inlineString(0, i, SPALTEN[i]);
            }
            int nr = 1;
            for (SteuerExportZeile zeile : zeilen) {
                blatt.value(nr, 0, zeile.steuerjahr());
                blatt.inlineString(nr, 1, sicher(zeile.kategorieCode()));
                blatt.inlineString(nr, 2, sicher(zeile.kategorieName()));
                blatt.inlineString(nr, 3, datum(zeile));
                blatt.inlineString(nr, 4, sicher(zeile.partner()));
                blatt.value(nr, 5, zeile.betrag());
                blatt.style(nr, 5).format("0.00").set();
                blatt.inlineString(nr, 6, sicher(zeile.waehrung()));
                blatt.inlineString(nr, 7, sicher(zeile.status()));
                blatt.inlineString(nr, 8, referenz(zeile));
                blatt.inlineString(nr, 9, zeile.teilbetrag() ? "Ja" : "Nein");
                blatt.inlineString(nr, 10, sicher(zeile.begruendung()));
                blatt.value(nr, 11, zeile.kategorieSumme());
                blatt.style(nr, 11).format("0.00").set();
                blatt.value(nr, 12, zeile.jahresSumme());
                blatt.style(nr, 12).format("0.00").set();
                if (nr % 100 == 0) {
                    blatt.flush();
                }
                nr++;
            }
        }
    }

    private static String datum(SteuerExportZeile zeile) {
        return zeile.datum() == null ? "" : DATUM.format(zeile.datum());
    }

    private static String referenz(SteuerExportZeile zeile) {
        return "/dokument/" + zeile.dokumentId();
    }

    private static String sicher(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return "=+-@\t\r".indexOf(text.charAt(0)) >= 0 ? "'" + text : text;
    }
}
