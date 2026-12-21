package ch.urinet.archiv.gemeinsam.adapter.in.start;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArbeitsverzeichnisAufraeumenTest {

    private static final Instant JETZT = Instant.now();
    private static final Instant GRENZE = JETZT.minus(Duration.ofHours(1));
    private static final FileTime ALT = FileTime.from(JETZT.minus(Duration.ofHours(2)));
    private static final FileTime JUNG = FileTime.from(JETZT.minus(Duration.ofMinutes(10)));

    @TempDir
    Path wurzel;

    @Test
    void loeschtNurResteAelterAlsDieGrenzeUndBehaeltDieOberstenOrdner() throws IOException {
        Path upload = Files.createDirectories(wurzel.resolve("upload"));
        Path altUpload = datei(upload.resolve("alt"), ALT);
        Path jungUpload = datei(upload.resolve("jung"), JUNG);
        Path altLauf = Files.createDirectories(wurzel.resolve("ocr/lauf-alt"));
        datei(altLauf.resolve("quelle-1.pdf"), ALT);
        Files.setLastModifiedTime(altLauf, ALT);
        Path jungLauf = Files.createDirectories(wurzel.resolve("ocr/lauf-jung"));
        Path jungInJung = datei(jungLauf.resolve("pdfa.pdf"), JUNG);
        Path gemischt = Files.createDirectories(wurzel.resolve("ocr/lauf-gemischt"));
        Path jungInAlt = datei(gemischt.resolve("ausgabe.log"), JUNG);
        datei(gemischt.resolve("quelle-1.pdf"), ALT);
        Files.setLastModifiedTime(gemischt, ALT);
        Files.setLastModifiedTime(upload, ALT);
        Files.setLastModifiedTime(wurzel.resolve("ocr"), ALT);

        var ergebnis = ArbeitsverzeichnisAufraeumen.aufraeumen(wurzel, GRENZE);

        assertThat(altUpload).doesNotExist();
        assertThat(altLauf).doesNotExist();
        assertThat(gemischt.resolve("quelle-1.pdf")).doesNotExist();
        assertThat(jungUpload).exists();
        assertThat(jungInJung).exists();
        assertThat(jungInAlt).exists();
        assertThat(upload).isDirectory();
        assertThat(wurzel.resolve("ocr")).isDirectory();
        assertThat(ergebnis).isEqualTo(new ArbeitsverzeichnisAufraeumen.Ergebnis(4, 0));
    }

    @Test
    void raeumtNurAlteDateienAbgebrochenerMultipartUploadsAuf() throws IOException {
        Path upload = Files.createDirectories(wurzel.resolve("upload"));
        Path alt = datei(upload.resolve("abgebrochen"), ALT);
        Path jung = datei(upload.resolve("aktiv"), JUNG);
        Path andererArbeitsrest = datei(Files.createDirectories(wurzel.resolve("ocr/aktiv")).resolve("quelle"), ALT);

        var ergebnis = ArbeitsverzeichnisAufraeumen.uploadResteAufraeumen(upload, GRENZE);

        assertThat(alt).doesNotExist();
        assertThat(jung).exists();
        assertThat(andererArbeitsrest).exists();
        assertThat(upload).isDirectory();
        assertThat(ergebnis).isEqualTo(new ArbeitsverzeichnisAufraeumen.Ergebnis(1, 0));
    }

    @Test
    void legtDasVerzeichnisAnUndBrichtAbWennEsNichtAnlegbarIst() throws IOException {
        Path neu = wurzel.resolve("a/b/arbeit");
        ArbeitsverzeichnisAufraeumen.bereitstellen(neu);
        assertThat(neu).isDirectory().isEmptyDirectory();

        Path keinOrdner = datei(wurzel.resolve("datei"), JUNG);
        assertThatThrownBy(() -> ArbeitsverzeichnisAufraeumen.bereitstellen(keinOrdner.resolve("arbeit")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("archiv.arbeit.verzeichnis");
    }

    @Test
    void startRaeumtVerwaisteMappenAuchInSeparaterZwischenablageAuf() throws IOException {
        Path arbeit = wurzel.resolve("arbeit");
        Path ablage = Files.createDirectories(wurzel.resolve("separate-ablage"));
        Path alt = Files.createDirectories(ablage.resolve("steuer-mappe-alt/zwischenstand"));
        datei(alt.resolve("beleg.pdf"), ALT);
        Files.setLastModifiedTime(alt, ALT);
        Files.setLastModifiedTime(alt.getParent(), ALT);
        Path jung = Files.createDirectories(ablage.resolve("steuer-mappe-jung"));
        Path aktiveDatei = datei(jung.resolve("beleg.pdf"), JUNG);
        Path andererOrdner = Files.createDirectories(ablage.resolve("anderer-auftrag"));
        Path andereDatei = datei(andererOrdner.resolve("beleg.pdf"), ALT);
        Path andereDateiMitPraefix = datei(ablage.resolve("steuer-mappe-datei"), ALT);
        Path link = Files.createSymbolicLink(ablage.resolve("steuer-mappe-link"), andererOrdner);

        new ArbeitsverzeichnisAufraeumen().beimStart(null, false, arbeit, ablage, Duration.ofHours(1));

        assertThat(alt.getParent()).doesNotExist();
        assertThat(aktiveDatei).exists();
        assertThat(andereDatei).exists();
        assertThat(andereDateiMitPraefix).exists();
        assertThat(link).isSymbolicLink();
        assertThat(arbeit).isDirectory();
    }

    @Test
    void lesekommandoVermeidetAenderungen() throws IOException {
        Path arbeit = Files.createDirectories(wurzel.resolve("arbeit"));
        Path alt = datei(arbeit.resolve("alt"), ALT);
        Path ablage = wurzel.resolve("nicht-vorhanden");
        Path fehlendesArbeit = wurzel.resolve("nicht-anlegen/arbeit");
        Path fehlendeAblage = wurzel.resolve("nicht-anlegen/ablage");

        new ArbeitsverzeichnisAufraeumen().beimStart(null, true, arbeit, ablage, Duration.ofHours(1));
        new ArbeitsverzeichnisAufraeumen().beimStart(null, true, fehlendesArbeit, fehlendeAblage,
                Duration.ofHours(1));

        assertThat(alt).exists();
        assertThat(ablage).doesNotExist();
        assertThat(fehlendesArbeit).doesNotExist();
        assertThat(fehlendeAblage).doesNotExist();
    }

    @Test
    void fehlendeEintraegeWerdenUebersprungenUndAndereIoFehlerGezaehlt() {
        int[] zaehler = new int[2];

        ArbeitsverzeichnisAufraeumen.zaehleFehler(new NoSuchFileException("fehlt"), zaehler);
        assertThat(zaehler[1]).isZero();

        ArbeitsverzeichnisAufraeumen.zaehleFehler(new IOException("nicht lesbar"), zaehler);
        assertThat(zaehler[1]).isEqualTo(1);
    }

    private static Path datei(Path pfad, FileTime zeit) throws IOException {
        Files.writeString(pfad, "x");
        Files.setLastModifiedTime(pfad, zeit);
        return pfad;
    }
}
