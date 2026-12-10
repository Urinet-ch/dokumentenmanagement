package ch.urinet.archiv.export.application;

import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.export.domain.Belegliste;
import ch.urinet.archiv.export.domain.ExportDateiname;
import ch.urinet.archiv.export.domain.Geschaeftsjahr;
import ch.urinet.archiv.export.domain.Pruefsummen;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.security.DigestOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Schreibt das ZIP eines Jahresexports stromweise (Spec 02, Req 7.1, 7.4; design.md «Jahresexport»):
 * <ol>
 *     <li>{@code belege/<name>} je Datei der Hauptfassungen des Geschäftsjahres und {@code beilagen/<haupt-id>/...}
 *     für verknüpfte Fassungen und Anhänge (Status {@code ARCHIVIERT}; PDF/A, bei {@code pdfa_fehlt} die Originale),
 *     seitenweise gelesen und je Datei direkt aus dem Object Storage in das ZIP kopiert; weicht die SHA-256 von der
 *     Datenbank ab, bricht der Export ab.</li>
 *     <li>{@code manifeste/<datum>.<teil>}: die Tages-Manifeste vom ersten Tag des Geschäftsjahres oder, falls früher,
 *     vom Tag der ersten Archivierung eines exportierten Belegs bis zum letzten Tag des Geschäftsjahres oder, falls
 *     später, bis zum Tag der letzten Archivierung (Europe/Zurich), damit jeder exportierte Beleg seinen Nachweis hat
 *     (auch einer, der vor Beginn oder nach Ende seines Geschäftsjahres archiviert wurde); je Manifest JSON, Signatur,
 *     Zeitstempel und Prüfdaten, ebenfalls mit Vergleich der SHA-256. Belege, deren Archivierungstag noch kein
 *     Manifest hat (z. B. am Exporttag archiviert, Manifest erst nach Tagesende), zählt {@link Ergebnis#ohneManifest}
 *     nur; der Export bleibt gültig, ihr Nachweis folgt im Archiv.</li>
 *     <li>{@code belegliste.csv} ({@link Belegliste}) und zuletzt {@code pruefsummen.sha256} ({@link Pruefsummen}).</li>
 * </ol>
 * Im Heap liegen nur der Puffer der Kopie, je Datei eine Zeile der Belegliste und der Prüfsummen (rund 300 Byte) und
 * der Puffer des Ziels, nie eine ganze Datei oder das ZIP. Belege komprimiert der Export kaum (PDF), darum
 * {@link Deflater#BEST_SPEED}. Eine Unterbrechung (Zeitgrenze, Herunterfahren) bricht zwischen zwei Dateien ab.
 */
public class ExportSchreiber {

    public static final String BELEGE = "belege/";
    public static final String BEILAGEN = "beilagen/";
    public static final String MANIFESTE = "manifeste/";
    static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final HexFormat HEX = HexFormat.of();

    /** Liest archivierte Belege anhand ihrer gespeicherten Versions-ID. */
    @FunctionalInterface
    public interface Quelle {
        Kopie kopieren(String schluessel, String versionId, OutputStream ziel);

        /** Liest einen Manifest-Teil anhand des Schlüssels und seiner erwarteten SHA-256. */
        default Kopie kopierenManifest(String schluessel, String sha256, OutputStream ziel) {
            throw new UnsupportedOperationException("Manifest-Kopie nach Schlüssel und SHA-256 nicht angebunden");
        }
    }

    /**
     * Ergebnis: Zahl der Hauptfassungen, der Beleg- und Beilagendateien sowie der Dateien unter {@code manifeste/};
     * zusätzlich die Zahl der exportierten Hauptfassungen und Beilagen, deren Archivierungstag (noch) kein
     * Tages-Manifest hat.
     */
    public record Ergebnis(int belege, int belegdateien, int manifestdateien, int ohneManifest) {
    }

    /** Die SHA-256 einer kopierten Datei weicht von der Datenbank ab; nur Schlüssel bzw. Dokument-ID, kein Inhalt. */
    public static final class PruefsummeWeichtAb extends IllegalStateException {
        PruefsummeWeichtAb(String was) {
            super("Prüfsumme weicht ab: " + was);
        }
    }

    private final ExportBelege belege;
    private final Quelle quelle;
    private final int seite;
    private final Optional<Sichtregel> sicht;

    public ExportSchreiber(ExportBelege belege, Quelle quelle, int seite) {
        this(belege, quelle, seite, Optional.empty());
    }

    public ExportSchreiber(ExportBelege belege, Quelle quelle, int seite, Optional<Sichtregel> sicht) {
        if (seite < 1) {
            throw new IllegalArgumentException("Seitengrösse mindestens 1");
        }
        this.belege = Objects.requireNonNull(belege, "belege");
        this.quelle = Objects.requireNonNull(quelle, "quelle");
        this.seite = seite;
        this.sicht = Objects.requireNonNull(sicht, "sicht");
    }

    public Ergebnis schreiben(Geschaeftsjahr jahr, OutputStream ziel, ExportVollstaendigkeit.Dateien bericht)
            throws IOException, InterruptedException {
        Objects.requireNonNull(bericht, "bericht");
        ZipOutputStream zip = new ZipOutputStream(new NichtSchliessend(ziel), StandardCharsets.UTF_8);
        zip.setLevel(Deflater.BEST_SPEED);
        List<Belegliste.Zeile> zeilen = new ArrayList<>();
        List<String[]> summen = new ArrayList<>();
        ExportDateiname.Vergabe namen = new ExportDateiname.Vergabe();
        LocalDate von = jahr.ersterTag();
        LocalDate bis = jahr.letzterTag();
        Map<LocalDate, Integer> archivierungstage = new HashMap<>();
        int anzahl = 0;
        int belegdateien = 0;
        Optional<UUID> nach = Optional.empty();
        while (true) {
            List<ExportBelege.Beleg> liste = belege.seite(jahr.jahr(), nach, seite, sicht);
            for (ExportBelege.Beleg beleg : liste) {
                if (beleg.dateien().isEmpty()) {
                    throw new IllegalStateException("Archiviertes Dokument ohne Datei: " + beleg.id());
                }
                if (!beleg.hauptfassung()) {
                    for (int i = 0; i < beleg.dateien().size(); i++) {
                        unterbrochen();
                        ExportBelege.Datei datei = beleg.dateien().get(i);
                        String name = beleg.id() + (beleg.dateien().size() == 1 ? "" : "-" + (i + 1))
                                + "." + datei.endung();
                        String ordner = beleg.beilageZu() == null ? "zuordnung-offen" : beleg.beilageZu().toString();
                        String pfad = BEILAGEN + ordner + "/" + name;
                        Kopie kopie = eintrag(zip, pfad, beleg.archiviert(), datei.schluessel(), datei.versionId());
                        if (!kopie.sha256().equalsIgnoreCase(datei.sha256())) {
                            throw new PruefsummeWeichtAb("Dokument " + beleg.id() + ", " + datei.schluessel());
                        }
                        summen.add(new String[]{kopie.sha256(), pfad});
                        belegdateien++;
                    }
                    if (beleg.archiviert() != null) {
                        LocalDate archiviert = LocalDate.ofInstant(beleg.archiviert(), ZUERICH);
                        von = archiviert.isBefore(von) ? archiviert : von;
                        bis = archiviert.isAfter(bis) ? archiviert : bis;
                        archivierungstage.merge(archiviert, 1, Integer::sum);
                    }
                    continue;
                }
                LocalDate datum = beleg.datum() != null ? beleg.datum() : LocalDate.ofInstant(beleg.eingang(), ZUERICH);
                boolean mehrere = beleg.dateien().size() > 1;
                for (int i = 0; i < beleg.dateien().size(); i++) {
                    unterbrochen();
                    ExportBelege.Datei datei = beleg.dateien().get(i);
                    String name = namen.vergeben(ExportDateiname.fuer(datum, beleg.art(), beleg.belegnummer(),
                            beleg.id(), beleg.partner(), mehrere ? i + 1 : 0, datei.endung()), beleg.id());
                    String pfad = BELEGE + name;
                    Kopie kopie = eintrag(zip, pfad, beleg.archiviert(), datei.schluessel(), datei.versionId());
                    if (!kopie.sha256().equalsIgnoreCase(datei.sha256())) {
                        throw new PruefsummeWeichtAb("Dokument " + beleg.id() + ", " + datei.schluessel());
                    }
                    zeilen.add(new Belegliste.Zeile(beleg.id(), beleg.art(), beleg.datum(), beleg.partner(),
                            beleg.belegnummer(), beleg.richtung(), beleg.betrag(), beleg.waehrung(), kopie.sha256(),
                            pfad));
                    summen.add(new String[]{kopie.sha256(), pfad});
                    belegdateien++;
                }
                if (beleg.archiviert() != null) {
                    LocalDate archiviert = LocalDate.ofInstant(beleg.archiviert(), ZUERICH);
                    von = archiviert.isBefore(von) ? archiviert : von;
                    bis = archiviert.isAfter(bis) ? archiviert : bis;
                    archivierungstage.merge(archiviert, 1, Integer::sum);
                }
                for (ExportBelege.Beilage beilage : beleg.beilagen()) {
                    if (beilage.dateien().isEmpty()) {
                        throw new IllegalStateException("Verknüpfte Fassung ohne Datei: " + beilage.id());
                    }
                    for (int i = 0; i < beilage.dateien().size(); i++) {
                        unterbrochen();
                        ExportBelege.Datei datei = beilage.dateien().get(i);
                        String name = beilage.id() + (beilage.dateien().size() == 1 ? "" : "-" + (i + 1))
                                + "." + datei.endung();
                        String pfad = BEILAGEN + beleg.id() + "/" + name;
                        Kopie kopie = eintrag(zip, pfad, beilage.archiviert(), datei.schluessel(),
                                datei.versionId());
                        if (!kopie.sha256().equalsIgnoreCase(datei.sha256())) {
                            throw new PruefsummeWeichtAb("Dokument " + beilage.id() + ", " + datei.schluessel());
                        }
                        summen.add(new String[]{kopie.sha256(), pfad});
                        belegdateien++;
                    }
                    if (beilage.archiviert() != null) {
                        LocalDate archiviert = LocalDate.ofInstant(beilage.archiviert(), ZUERICH);
                        von = archiviert.isBefore(von) ? archiviert : von;
                        bis = archiviert.isAfter(bis) ? archiviert : bis;
                        archivierungstage.merge(archiviert, 1, Integer::sum);
                    }
                }
                anzahl++;
            }
            if (liste.size() < seite) {
                break;
            }
            nach = Optional.of(liste.getLast().id());
        }
        int manifestdateien = 0;
        Set<LocalDate> mitManifest = new HashSet<>();
        if (sicht.isEmpty()) {
            for (ExportBelege.Manifestdatei m : belege.manifeste(von, bis)) {
                unterbrochen();
                String pfad = MANIFESTE + m.datum() + "." + m.endung();
                Kopie kopie = manifestEintrag(zip, pfad, m.schluessel(), m.sha256());
                if (!kopie.sha256().equalsIgnoreCase(m.sha256())) {
                    throw new PruefsummeWeichtAb(m.schluessel());
                }
                summen.add(new String[]{kopie.sha256(), pfad});
                manifestdateien++;
                mitManifest.add(m.datum());
            }
        }
        MessageDigest liste = sha256();
        zip.putNextEntry(new ZipEntry(Belegliste.DATEINAME));
        schreiben(zip, liste, Belegliste.BOM);
        schreiben(zip, liste, Belegliste.kopf());
        for (Belegliste.Zeile z : zeilen) {
            schreiben(zip, liste, Belegliste.zeile(z));
        }
        zip.closeEntry();
        summen.add(new String[]{HEX.formatHex(liste.digest()), Belegliste.DATEINAME});
        berichtEintrag(zip, summen, "vollstaendigkeit.json", bericht.json());
        berichtEintrag(zip, summen, "vollstaendigkeit.pdf", bericht.pdf());
        zip.putNextEntry(new ZipEntry(Pruefsummen.DATEINAME));
        for (String[] s : summen) {
            zip.write(Pruefsummen.zeile(s[0], s[1]));
        }
        zip.closeEntry();
        zip.finish();
        zip.flush();
        int ohneManifest = sicht.isPresent() ? 0 : archivierungstage.entrySet().stream()
                .filter(t -> !mitManifest.contains(t.getKey())).mapToInt(Map.Entry::getValue).sum();
        return new Ergebnis(anzahl, belegdateien, manifestdateien, ohneManifest);
    }

    private static void berichtEintrag(ZipOutputStream zip, List<String[]> summen, String name,
                                       ExportVollstaendigkeit.Datei datei) throws IOException {
        MessageDigest digest = sha256();
        zip.putNextEntry(new ZipEntry(name));
        datei.schreiben(new DigestOutputStream(new NichtSchliessend(zip), digest));
        zip.closeEntry();
        summen.add(new String[]{HEX.formatHex(digest.digest()), name});
    }

    private Kopie eintrag(ZipOutputStream zip, String pfad, Instant zeit, String schluessel, String versionId)
            throws IOException {
        ZipEntry eintrag = new ZipEntry(pfad);
        if (zeit != null) {
            eintrag.setTimeLocal(LocalDateTime.ofInstant(zeit, ZUERICH));
        }
        zip.putNextEntry(eintrag);
        Kopie kopie = quelle.kopieren(schluessel, versionId, zip);
        zip.closeEntry();
        return kopie;
    }

    private Kopie manifestEintrag(ZipOutputStream zip, String pfad, String schluessel, String sha256)
            throws IOException {
        zip.putNextEntry(new ZipEntry(pfad));
        Kopie kopie = quelle.kopierenManifest(schluessel, sha256, zip);
        zip.closeEntry();
        return kopie;
    }

    private static void schreiben(OutputStream aus, MessageDigest digest, byte[] daten) throws IOException {
        digest.update(daten);
        aus.write(daten);
    }

    private static void unterbrochen() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Jahresexport unterbrochen");
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Das Ziel bleibt offen: Abschluss oder Abbruch entscheidet der Aufrufer ({@code Exportziel}). */
    private static final class NichtSchliessend extends FilterOutputStream {
        NichtSchliessend(OutputStream aus) {
            super(aus);
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
