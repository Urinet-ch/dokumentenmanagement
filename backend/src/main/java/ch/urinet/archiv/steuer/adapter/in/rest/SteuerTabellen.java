package ch.urinet.archiv.steuer.adapter.in.rest;

import ch.urinet.archiv.steuer.application.SteuerExportZeile;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

public final class SteuerTabellen {
    private static final String SPREADSHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String OFFICE_REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PACKAGE_REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String CONTENT_TYPES_NS = "http://schemas.openxmlformats.org/package/2006/content-types";
    private static final XMLOutputFactory XML_FACTORY = XMLOutputFactory.newFactory();
    private static final int TEXT_STYLE = 1;
    private static final int BETRAG_STYLE = 2;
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
        ZipOutputStream zip = new ZipOutputStream(ziel, StandardCharsets.UTF_8);
        xmlEintrag(zip, "[Content_Types].xml", SteuerTabellen::inhaltstypen);
        xmlEintrag(zip, "_rels/.rels", SteuerTabellen::paketBeziehungen);
        xmlEintrag(zip, "xl/workbook.xml", SteuerTabellen::arbeitsmappe);
        xmlEintrag(zip, "xl/_rels/workbook.xml.rels", SteuerTabellen::arbeitsmappenBeziehungen);
        xmlEintrag(zip, "xl/styles.xml", SteuerTabellen::stile);
        xmlEintrag(zip, "xl/worksheets/sheet1.xml", xml -> blatt(xml, zeilen));
        zip.finish();
        zip.flush();
    }

    private static void inhaltstypen(XMLStreamWriter xml) throws XMLStreamException {
        wurzel(xml, "Types", CONTENT_TYPES_NS);
        leeresElement(xml, "Default", "Extension", "rels", "ContentType",
                "application/vnd.openxmlformats-package.relationships+xml");
        leeresElement(xml, "Default", "Extension", "xml", "ContentType", "application/xml");
        leeresElement(xml, "Override", "PartName", "/xl/workbook.xml", "ContentType",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml");
        leeresElement(xml, "Override", "PartName", "/xl/worksheets/sheet1.xml", "ContentType",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml");
        leeresElement(xml, "Override", "PartName", "/xl/styles.xml", "ContentType",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml");
        xml.writeEndElement();
    }

    private static void paketBeziehungen(XMLStreamWriter xml) throws XMLStreamException {
        wurzel(xml, "Relationships", PACKAGE_REL_NS);
        beziehung(xml, "rId1", "http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument",
                "xl/workbook.xml");
        xml.writeEndElement();
    }

    private static void arbeitsmappe(XMLStreamWriter xml) throws XMLStreamException {
        xml.writeStartElement("", "workbook", SPREADSHEET_NS);
        xml.writeDefaultNamespace(SPREADSHEET_NS);
        xml.writeNamespace("r", OFFICE_REL_NS);
        xml.writeStartElement("sheets");
        xml.writeEmptyElement("sheet");
        xml.writeAttribute("name", "Steuerunterlagen");
        xml.writeAttribute("sheetId", "1");
        xml.writeAttribute("r", OFFICE_REL_NS, "id", "rId1");
        xml.writeEndElement();
        xml.writeEndElement();
    }

    private static void arbeitsmappenBeziehungen(XMLStreamWriter xml) throws XMLStreamException {
        wurzel(xml, "Relationships", PACKAGE_REL_NS);
        beziehung(xml, "rId1", OFFICE_REL_NS + "/worksheet", "worksheets/sheet1.xml");
        beziehung(xml, "rId2", OFFICE_REL_NS + "/styles", "styles.xml");
        xml.writeEndElement();
    }

    private static void stile(XMLStreamWriter xml) throws XMLStreamException {
        wurzel(xml, "styleSheet", SPREADSHEET_NS);
        xml.writeStartElement("numFmts");
        xml.writeAttribute("count", "1");
        xml.writeEmptyElement("numFmt");
        xml.writeAttribute("numFmtId", "164");
        xml.writeAttribute("formatCode", "0.00");
        xml.writeEndElement();
        xml.writeStartElement("fonts");
        xml.writeAttribute("count", "1");
        xml.writeStartElement("font");
        xml.writeEmptyElement("name");
        xml.writeAttribute("val", "Calibri");
        xml.writeEmptyElement("sz");
        xml.writeAttribute("val", "11");
        xml.writeEndElement();
        xml.writeEndElement();
        xml.writeStartElement("fills");
        xml.writeAttribute("count", "2");
        xml.writeStartElement("fill");
        xml.writeEmptyElement("patternFill");
        xml.writeAttribute("patternType", "none");
        xml.writeEndElement();
        xml.writeStartElement("fill");
        xml.writeEmptyElement("patternFill");
        xml.writeAttribute("patternType", "gray125");
        xml.writeEndElement();
        xml.writeEndElement();
        xml.writeStartElement("borders");
        xml.writeAttribute("count", "1");
        xml.writeStartElement("border");
        for (String seite : List.of("left", "right", "top", "bottom", "diagonal")) {
            xml.writeEmptyElement(seite);
        }
        xml.writeEndElement();
        xml.writeEndElement();
        xml.writeStartElement("cellStyleXfs");
        xml.writeAttribute("count", "1");
        format(xml, 0, false, false);
        xml.writeEndElement();
        xml.writeStartElement("cellXfs");
        xml.writeAttribute("count", "3");
        format(xml, 0, false, true);
        format(xml, 0, true, true);
        format(xml, 164, false, true);
        xml.writeEndElement();
        xml.writeStartElement("cellStyles");
        xml.writeAttribute("count", "1");
        xml.writeEmptyElement("cellStyle");
        xml.writeAttribute("name", "Normal");
        xml.writeAttribute("xfId", "0");
        xml.writeAttribute("builtinId", "0");
        xml.writeEndElement();
        xml.writeEndElement();
    }

    private static void blatt(XMLStreamWriter xml, List<SteuerExportZeile> zeilen) throws XMLStreamException {
        wurzel(xml, "worksheet", SPREADSHEET_NS);
        xml.writeStartElement("sheetViews");
        xml.writeEmptyElement("sheetView");
        xml.writeAttribute("workbookViewId", "0");
        xml.writeEndElement();
        xml.writeEmptyElement("sheetFormatPr");
        xml.writeAttribute("defaultRowHeight", "15");
        xml.writeStartElement("sheetData");
        zeileStarten(xml, 1);
        for (int spalte = 0; spalte < SPALTEN.length; spalte++) {
            textzelle(xml, zellBezug(spalte, 1), SPALTEN[spalte]);
        }
        xml.writeEndElement();
        int nr = 2;
        for (SteuerExportZeile zeile : zeilen) {
            zeileStarten(xml, nr);
            zahlzelle(xml, zellBezug(0, nr), Integer.toString(zeile.steuerjahr()), 0);
            textzelle(xml, zellBezug(1, nr), zeile.kategorieCode());
            textzelle(xml, zellBezug(2, nr), zeile.kategorieName());
            textzelle(xml, zellBezug(3, nr), datum(zeile));
            textzelle(xml, zellBezug(4, nr), zeile.partner());
            betragzelle(xml, zellBezug(5, nr), zeile.betrag());
            textzelle(xml, zellBezug(6, nr), zeile.waehrung());
            textzelle(xml, zellBezug(7, nr), zeile.status());
            textzelle(xml, zellBezug(8, nr), referenz(zeile));
            textzelle(xml, zellBezug(9, nr), zeile.teilbetrag() ? "Ja" : "Nein");
            textzelle(xml, zellBezug(10, nr), zeile.begruendung());
            betragzelle(xml, zellBezug(11, nr), zeile.kategorieSumme());
            betragzelle(xml, zellBezug(12, nr), zeile.jahresSumme());
            xml.writeEndElement();
            nr++;
        }
        xml.writeEndElement();
        xml.writeEndElement();
    }

    private static void xmlEintrag(ZipOutputStream zip, String pfad, XmlSchreiber schreiber) throws IOException {
        ZipEntry eintrag = new ZipEntry(pfad);
        eintrag.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0));
        zip.putNextEntry(eintrag);
        try {
            XMLStreamWriter xml = xmlWriter(zip);
            xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
            schreiber.schreiben(xml);
            xml.writeEndDocument();
            xml.flush();
        } catch (XMLStreamException e) {
            throw new IOException("XLSX-Export konnte nicht erstellt werden", e);
        } finally {
            zip.closeEntry();
        }
    }

    private static XMLStreamWriter xmlWriter(OutputStream output) throws XMLStreamException {
        // XML-Ausgabefactories sind nicht zwingend threadsicher; nur das Erzeugen des Writers wird serialisiert.
        synchronized (XML_FACTORY) {
            return XML_FACTORY.createXMLStreamWriter(output, StandardCharsets.UTF_8.name());
        }
    }

    private static void wurzel(XMLStreamWriter xml, String name, String namespace) throws XMLStreamException {
        xml.writeStartElement("", name, namespace);
        xml.writeDefaultNamespace(namespace);
    }

    private static void leeresElement(XMLStreamWriter xml, String name, String attribut1, String wert1,
                                      String attribut2, String wert2) throws XMLStreamException {
        xml.writeEmptyElement(name);
        xml.writeAttribute(attribut1, wert1);
        xml.writeAttribute(attribut2, wert2);
    }

    private static void beziehung(XMLStreamWriter xml, String id, String typ, String ziel)
            throws XMLStreamException {
        xml.writeEmptyElement("Relationship");
        xml.writeAttribute("Id", id);
        xml.writeAttribute("Type", typ);
        xml.writeAttribute("Target", ziel);
    }

    private static void format(XMLStreamWriter xml, int format, boolean quotePrefix, boolean zellformat)
            throws XMLStreamException {
        xml.writeEmptyElement("xf");
        xml.writeAttribute("numFmtId", Integer.toString(format));
        xml.writeAttribute("fontId", "0");
        xml.writeAttribute("fillId", "0");
        xml.writeAttribute("borderId", "0");
        if (zellformat) {
            xml.writeAttribute("xfId", "0");
        }
        if (format != 0) {
            xml.writeAttribute("applyNumberFormat", "1");
        }
        if (quotePrefix) {
            xml.writeAttribute("quotePrefix", "1");
        }
    }

    private static void zeileStarten(XMLStreamWriter xml, int nr) throws XMLStreamException {
        xml.writeStartElement("row");
        xml.writeAttribute("r", Integer.toString(nr));
    }

    private static void textzelle(XMLStreamWriter xml, String bezug, String text) throws XMLStreamException {
        String wert = xmlText(text);
        xml.writeStartElement("c");
        xml.writeAttribute("r", bezug);
        xml.writeAttribute("t", "inlineStr");
        if (!wert.isEmpty() && "=+-@\t\r".indexOf(wert.charAt(0)) >= 0) {
            xml.writeAttribute("s", Integer.toString(TEXT_STYLE));
        }
        xml.writeStartElement("is");
        xml.writeStartElement("t");
        xml.writeAttribute("xml", "http://www.w3.org/XML/1998/namespace", "space", "preserve");
        textSchreiben(xml, wert);
        xml.writeEndElement();
        xml.writeEndElement();
        xml.writeEndElement();
    }

    // Codepoint-Filterung und CR-Entity liegen bewusst hier; XMLStreamWriter escaped XML-Metazeichen.
    private static String xmlText(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder gueltig = new StringBuilder(text.length());
        text.codePoints().filter(c -> c == '\t' || c == '\n' || c == '\r'
                || c >= 0x20 && c <= 0xD7FF || c >= 0xE000 && c <= 0xFFFD
                || c >= 0x10000 && c <= 0x10FFFF).forEach(gueltig::appendCodePoint);
        return gueltig.toString();
    }

    private static void textSchreiben(XMLStreamWriter xml, String wert) throws XMLStreamException {
        int start = 0;
        for (int i = 0; i < wert.length(); i++) {
            if (wert.charAt(i) == '\r') {
                if (start < i) {
                    xml.writeCharacters(wert.substring(start, i));
                }
                xml.writeEntityRef("#13");
                start = i + 1;
            }
        }
        if (start < wert.length()) {
            xml.writeCharacters(wert.substring(start));
        }
    }

    private static void zahlzelle(XMLStreamWriter xml, String bezug, String wert, int stil)
            throws XMLStreamException {
        xml.writeStartElement("c");
        xml.writeAttribute("r", bezug);
        if (stil != 0) {
            xml.writeAttribute("s", Integer.toString(stil));
        }
        xml.writeStartElement("v");
        xml.writeCharacters(wert);
        xml.writeEndElement();
        xml.writeEndElement();
    }

    private static void betragzelle(XMLStreamWriter xml, String bezug, BigDecimal wert) throws XMLStreamException {
        zahlzelle(xml, bezug, wert.toPlainString(), BETRAG_STYLE);
    }

    private static String zellBezug(int spalte, int zeile) {
        return Character.toString((char) ('A' + spalte)) + zeile;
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

    @FunctionalInterface
    private interface XmlSchreiber {
        void schreiben(XMLStreamWriter xml) throws XMLStreamException;
    }
}
