package ch.urinet.archiv.mandant.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Kopie;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.wissen.application.WissenOkfExportPort;

import java.io.BufferedWriter;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.DigestOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Schreibt den Vollexport als ZIP mit begrenztem Heap und einer dateibasierten Prüfsummenliste. */
public class MandantVollexportSchreiber {

    private static final int SEITE = 200;
    private static final HexFormat HEX = HexFormat.of();
    private static final String METADATEN_JSON = "metadaten.json";
    private static final String METADATEN_CSV = "metadaten.csv";
    private static final String MANIFESTE_CSV = "manifeste.csv";
    private static final String WISSENSBASIS = "wissensbasis.zip";
    private static final String PRUEFSUMMEN = "pruefsummen.sha256";
    private static final int PROTOKOLL_SEITE = 500;

    private final MandantVollexportDaten daten;
    private final AblagePort ablage;
    private final WissenOkfExportPort wissen;
    private final MandantVollexportKonfiguration konfiguration;

    public MandantVollexportSchreiber(MandantVollexportDaten daten, AblagePort ablage, WissenOkfExportPort wissen) {
        this(daten, ablage, wissen, MandantVollexportKonfiguration.leer());
    }

    public MandantVollexportSchreiber(MandantVollexportDaten daten, AblagePort ablage, WissenOkfExportPort wissen,
                                      MandantVollexportKonfiguration konfiguration) {
        this.daten = Objects.requireNonNull(daten, "daten");
        this.ablage = Objects.requireNonNull(ablage, "ablage");
        this.wissen = Objects.requireNonNull(wissen, "wissen");
        this.konfiguration = Objects.requireNonNull(konfiguration, "konfiguration");
    }

    public int schreiben(MandantCode mandant, UUID exportId, Path arbeitsverzeichnis, OutputStream ziel)
            throws IOException, InterruptedException {
        return schreiben(mandant, exportId, arbeitsverzeichnis, ziel, Instant.now());
    }

    public int schreiben(MandantCode mandant, UUID exportId, Path arbeitsverzeichnis, OutputStream ziel,
                         Instant exportzeit)
            throws IOException, InterruptedException {
        Files.createDirectories(arbeitsverzeichnis);
        Path pruefsummenDatei = Files.createTempFile(arbeitsverzeichnis, "mandant-vollexport-", ".sha256");
        try {
            return schreibenMitPruefsummen(mandant, exportId, pruefsummenDatei, ziel, exportzeit);
        } finally {
            Files.deleteIfExists(pruefsummenDatei);
        }
    }

    private int schreibenMitPruefsummen(MandantCode mandant, UUID exportId, Path pruefsummenDatei,
                                        OutputStream ziel, Instant exportzeit) throws IOException, InterruptedException {
        MandantVollexportKonfiguration.Version aktuell = konfiguration.aktuell();
        ZipOutputStream zip = new ZipOutputStream(new NichtSchliessend(ziel), StandardCharsets.UTF_8);
        zip.setLevel(Deflater.BEST_SPEED);
        try (BufferedWriter pruefsummen = Files.newBufferedWriter(pruefsummenDatei, StandardCharsets.UTF_8)) {
            schreibeAktuelleKonfiguration(zip, pruefsummen, aktuell);
            aktuell = null;
            schreibeKonfigurationsversionen(zip, pruefsummen);
            schreibeMetadatenJson(zip, pruefsummen);
            schreibeMetadatenCsv(zip, pruefsummen);
            int dokumente = schreibeDateien(mandant, zip, pruefsummen);
            schreibeManifeste(mandant, zip, pruefsummen);
            schreibeZugriffProtokoll(zip, pruefsummen, exportzeit);
            schreibeBenutzerVerzeichnis(zip, pruefsummen, exportzeit);
            schreibeProtokollBlaetter(zip, pruefsummen);
            zip.putNextEntry(new ZipEntry(WISSENSBASIS));
            MessageDigest wissenDigest = sha256();
            wissen.schreiben(mandant, new DigestOutputStream(zip, wissenDigest));
            zip.closeEntry();
            pruefsumme(pruefsummen, wissenDigest.digest(), WISSENSBASIS);
            pruefsummen.flush();
            zip.putNextEntry(new ZipEntry(PRUEFSUMMEN));
            Files.copy(pruefsummenDatei, zip);
            zip.closeEntry();
            zip.finish();
            zip.flush();
            return dokumente;
        }
    }

    private static void schreibeAktuelleKonfiguration(ZipOutputStream zip, BufferedWriter pruefsummen,
                                                       MandantVollexportKonfiguration.Version aktuell)
            throws IOException {
        if (aktuell != null) {
            schreibeInhalt(zip, pruefsummen, "konfiguration.json", ziel -> schreiben(ziel, aktuell.json()));
        }
    }

    private void schreibeKonfigurationsversionen(ZipOutputStream zip, BufferedWriter pruefsummen) throws IOException {
        schreibeInhalt(zip, pruefsummen, "konfiguration/versionen.json", ziel -> {
            schreiben(ziel, "[");
            boolean[] erstes = {true};
            konfiguration.versionen((nummer, inhalt) -> {
                if (!erstes[0]) {
                    schreiben(ziel, ",");
                }
                schreiben(ziel, "{\"version\":" + nummer + ",\"inhalt\":");
                inhalt.schreiben(ziel);
                schreiben(ziel, "}");
                erstes[0] = false;
            });
            schreiben(ziel, "]");
        });
    }

    private static void schreibeInhalt(ZipOutputStream zip, BufferedWriter pruefsummen, String pfad,
                                       MandantVollexportKonfiguration.Inhalt inhalt) throws IOException {
        zip.putNextEntry(new ZipEntry(pfad));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        inhalt.schreiben(ausgabe);
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), pfad);
    }

    private void schreibeMetadatenJson(ZipOutputStream zip, BufferedWriter pruefsummen)
            throws IOException, InterruptedException {
        zip.putNextEntry(new ZipEntry(METADATEN_JSON));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        schreiben(ausgabe, "[\n");
        boolean erstes = true;
        Optional<UUID> nach = Optional.empty();
        while (true) {
            unterbrochen();
            List<MandantVollexportDaten.Dokument> seite = daten.seite(nach, SEITE);
            for (MandantVollexportDaten.Dokument dokument : seite) {
                if (!erstes) {
                    schreiben(ausgabe, ",\n");
                }
                schreiben(ausgabe, dokument.metadatenJson());
                erstes = false;
            }
            if (seite.size() < SEITE) {
                break;
            }
            nach = Optional.of(seite.getLast().id());
        }
        schreiben(ausgabe, "\n]\n");
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), METADATEN_JSON);
    }

    private void schreibeMetadatenCsv(ZipOutputStream zip, BufferedWriter pruefsummen)
            throws IOException, InterruptedException {
        zip.putNextEntry(new ZipEntry(METADATEN_CSV));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        schreiben(ausgabe, csvZeile("id", "status", "art", "metadaten_json"));
        Optional<UUID> nach = Optional.empty();
        while (true) {
            unterbrochen();
            List<MandantVollexportDaten.Dokument> seite = daten.seite(nach, SEITE);
            for (MandantVollexportDaten.Dokument dokument : seite) {
                schreiben(ausgabe, csvZeile(dokument.id().toString(), dokument.status(), dokument.art(),
                        dokument.metadatenJson()));
            }
            if (seite.size() < SEITE) {
                break;
            }
            nach = Optional.of(seite.getLast().id());
        }
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), METADATEN_CSV);
    }

    private int schreibeDateien(MandantCode mandant, ZipOutputStream zip, BufferedWriter pruefsummen)
            throws IOException, InterruptedException {
        int dokumente = 0;
        Optional<UUID> nach = Optional.empty();
        while (true) {
            unterbrochen();
            List<MandantVollexportDaten.Dokument> seite = daten.seite(nach, SEITE);
            for (MandantVollexportDaten.Dokument dokument : seite) {
                dokumente++;
                for (MandantVollexportDaten.Datei datei : dokument.dateien()) {
                    kopieren(mandant, zip, pruefsummen, datei.schluessel(), datei.versionId(), datei.sha256(),
                            datei.zipPfad());
                }
            }
            if (seite.size() < SEITE) {
                break;
            }
            nach = Optional.of(seite.getLast().id());
        }
        return dokumente;
    }

    private void schreibeManifeste(MandantCode mandant, ZipOutputStream zip, BufferedWriter pruefsummen)
            throws IOException, InterruptedException {
        List<MandantVollexportDaten.Manifestdatei> manifeste = daten.manifeste().stream()
                .sorted(java.util.Comparator.comparing(MandantVollexportDaten.Manifestdatei::datum)
                        .thenComparing(MandantVollexportDaten.Manifestdatei::schluessel))
                .toList();
        zip.putNextEntry(new ZipEntry(MANIFESTE_CSV));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        schreiben(ausgabe, csvZeile("datum", "endung", "schluessel", "version", "sha256", "zip_pfad"));
        LocalDate datum = null;
        int nummer = 0;
        for (MandantVollexportDaten.Manifestdatei manifest : manifeste) {
            unterbrochen();
            if (!manifest.datum().equals(datum)) {
                datum = manifest.datum();
                nummer = 0;
            }
            String pfad = "manifeste/" + datum + "/" + nummer++ + ".bin";
            schreiben(ausgabe, csvZeile(datum.toString(), manifest.endung(), manifest.schluessel(),
                    manifest.versionId(), manifest.sha256(), pfad));
        }
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), MANIFESTE_CSV);

        datum = null;
        nummer = 0;
        for (MandantVollexportDaten.Manifestdatei manifest : manifeste) {
            unterbrochen();
            if (!manifest.datum().equals(datum)) {
                datum = manifest.datum();
                nummer = 0;
            }
            String pfad = "manifeste/" + datum + "/" + nummer++ + ".bin";
            zip.putNextEntry(new ZipEntry(pfad));
            Kopie kopie = ablage.sicherungsManifestKopie(mandant, manifest.schluessel(), manifest.sha256(), zip);
            zip.closeEntry();
            if (!kopie.sha256().equalsIgnoreCase(manifest.sha256())) {
                throw new IllegalStateException("Prüfsumme weicht ab bei einer Manifestdatei des Vollexports");
            }
            pruefsumme(pruefsummen, HEX.parseHex(kopie.sha256()), pfad);
        }
    }

    private void schreibeZugriffProtokoll(ZipOutputStream zip, BufferedWriter pruefsummen, Instant exportzeit)
            throws IOException, InterruptedException {
        schreibeProtokollZeilen(zip, pruefsummen, "zugriff_protokoll.jsonl",
                (nach, anzahl) -> daten.zugriffProtokoll(nach, anzahl, exportzeit));
    }

    private void schreibeBenutzerVerzeichnis(ZipOutputStream zip, BufferedWriter pruefsummen, Instant exportzeit)
            throws IOException, InterruptedException {
        schreibeProtokollZeilen(zip, pruefsummen, "benutzer_verzeichnis.jsonl",
                (nach, anzahl) -> daten.benutzerVerzeichnis(nach, anzahl, exportzeit));
    }

    private void schreibeProtokollBlaetter(ZipOutputStream zip, BufferedWriter pruefsummen)
            throws IOException, InterruptedException {
        String pfad = "protokoll_blatt.jsonl";
        zip.putNextEntry(new ZipEntry(pfad));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        Optional<MandantVollexportDaten.ProtokollBlattMarke> nach = Optional.empty();
        while (true) {
            unterbrochen();
            List<MandantVollexportDaten.ProtokollBlattZeile> seite =
                    daten.protokollBlaetter(nach, PROTOKOLL_SEITE);
            for (MandantVollexportDaten.ProtokollBlattZeile zeile : seite) {
                schreiben(ausgabe, zeile.json() + "\n");
            }
            if (seite.size() < PROTOKOLL_SEITE) {
                break;
            }
            nach = Optional.of(seite.getLast().marke());
        }
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), pfad);
    }

    private void schreibeProtokollZeilen(ZipOutputStream zip, BufferedWriter pruefsummen, String pfad,
                                         ProtokollSeite quelle)
            throws IOException, InterruptedException {
        zip.putNextEntry(new ZipEntry(pfad));
        MessageDigest digest = sha256();
        OutputStream ausgabe = new DigestOutputStream(zip, digest);
        Optional<Long> nach = Optional.empty();
        while (true) {
            unterbrochen();
            List<MandantVollexportDaten.ProtokollZeile> seite = quelle.lesen(nach, PROTOKOLL_SEITE);
            for (MandantVollexportDaten.ProtokollZeile zeile : seite) {
                schreiben(ausgabe, zeile.json() + "\n");
            }
            if (seite.size() < PROTOKOLL_SEITE) {
                break;
            }
            nach = Optional.of(seite.getLast().id());
        }
        zip.closeEntry();
        pruefsumme(pruefsummen, digest.digest(), pfad);
    }

    @FunctionalInterface
    private interface ProtokollSeite {
        List<MandantVollexportDaten.ProtokollZeile> lesen(Optional<Long> nach, int anzahl);
    }

    private void kopieren(MandantCode mandant, ZipOutputStream zip, BufferedWriter pruefsummen,
                          String schluessel, String versionId, String erwartet, String zipPfad) throws IOException {
        if (zipPfad.startsWith("/") || zipPfad.contains("..") || zipPfad.indexOf('\\') >= 0
                || !zipPfad.matches("[A-Za-z0-9._/-]+")) {
            throw new IllegalStateException("Ungültiger ZIP-Pfad im Vollexport");
        }
        zip.putNextEntry(new ZipEntry(zipPfad));
        Kopie kopie = ablage.sicherungsKopie(mandant, schluessel, versionId, zip);
        zip.closeEntry();
        if (!kopie.sha256().equalsIgnoreCase(erwartet)) {
            throw new IllegalStateException("Prüfsumme weicht ab bei einer Exportdatei des Vollexports");
        }
        pruefsumme(pruefsummen, HEX.parseHex(kopie.sha256()), zipPfad);
    }

    static String csvZeile(String... zellen) {
        StringBuilder zeile = new StringBuilder();
        for (int i = 0; i < zellen.length; i++) {
            if (i > 0) {
                zeile.append(',');
            }
            String wert = Objects.requireNonNullElse(zellen[i], "");
            if (!wert.isEmpty() && "=+-@\t\r".indexOf(wert.charAt(0)) >= 0) {
                wert = "'" + wert;
            }
            zeile.append('"').append(wert.replace("\"", "\"\"")).append('"');
        }
        return zeile.append("\r\n").toString();
    }

    private static void schreiben(OutputStream ausgabe, String text) throws IOException {
        ausgabe.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void pruefsumme(BufferedWriter pruefsummen, byte[] digest, String pfad) throws IOException {
        pruefsummen.write(HEX.formatHex(digest));
        pruefsummen.write("  ");
        pruefsummen.write(pfad);
        pruefsummen.newLine();
    }

    private static void unterbrochen() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Mandanten-Vollexport unterbrochen");
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class NichtSchliessend extends FilterOutputStream {
        private NichtSchliessend(OutputStream ausgabe) {
            super(ausgabe);
        }

        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
