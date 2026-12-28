package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ki.adapter.out.vorschlag.VorschlagsdateiJsonAdapter;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.OcrEingabe;
import ch.urinet.archiv.verarbeitung.domain.OcrErgebnis;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class LokaleVorschlagAuswertungTest {
    @Test
    void bereinigtEinzelneFelderUndBehaeltUebrigeWerte() {
        var format = new VorschlagsdateiJsonAdapter();
        var auswertung = new LokaleVorschlagAuswertung(null, null, format, 3, Duration.ofSeconds(5), 1000);
        Map<String, Vorschlagsdatei.Wert> felder = new LinkedHashMap<>();
        felder.put("titel", new Vorschlagsdatei.Wert("Titel\nzweite Zeile", new BigDecimal("1.2")));
        felder.put("datum", new Vorschlagsdatei.Wert("2026-01-01", new BigDecimal("-0.2")));
        felder.put("zusatz.Gross", new Vorschlagsdatei.Wert("wert", BigDecimal.ONE));
        felder.put("zusatz._name", new Vorschlagsdatei.Wert("wert", BigDecimal.ONE));
        felder.put("zusatz.lang", new Vorschlagsdatei.Wert("x".repeat(1001), new BigDecimal("0.5")));
        felder.put("partnerName", new Vorschlagsdatei.Wert("Muster", null));
        var datei = new Vorschlagsdatei("a".repeat(64), "modell", felder);

        var ergebnis = format.lesen(format.schreiben(auswertung.formatgerecht(datei)));

        assertThat(ergebnis.felder()).containsEntry("titel",
                new Vorschlagsdatei.Wert("Titel zweite Zeile", BigDecimal.ONE));
        assertThat(ergebnis.felder()).containsEntry("datum",
                new Vorschlagsdatei.Wert("2026-01-01", BigDecimal.ZERO));
        assertThat(ergebnis.felder()).doesNotContainKeys("zusatz.Gross", "zusatz._name");
        assertThat(ergebnis.felder()).containsEntry("zusatz.lang",
                new Vorschlagsdatei.Wert(null, new BigDecimal("0.5")));
        assertThat(ergebnis.felder().get("partnerName").wert()).isEqualTo("Muster");
    }

    @Test
    void pdfUndBildNutzenLayoutQrUndBildwegUndErhaltenDenRohvorschlag(@TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        Files.write(ordner.resolve("b.png"), new byte[]{(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10});
        Files.writeString(ordner.resolve("c.txt"), "nicht unterstützt");
        var format = new VorschlagsdateiJsonAdapter();
        var extraktion = new TestExtraktion();
        var ocr = new TestOcr(false);
        var auswertung = new LokaleVorschlagAuswertung(ocr, extraktion, format, 3, Duration.ofSeconds(5), 1000);

        var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell", (nummer, status) -> { });

        assertThat(ergebnis.geschrieben()).isEqualTo(2);
        assertThat(ergebnis.nichtUnterstuetzt()).isEqualTo(1);
        assertThat(ocr.gerendert).containsExactly(false, false, true);
        assertThat(extraktion.eingaben).hasSize(2);
        assertThat(extraktion.eingaben.get(0).text()).isEqualTo("Layout");
        assertThat(extraktion.eingaben.get(0).qr()).isPresent();
        assertThat(extraktion.eingaben.get(0).bild()).isEmpty();
        assertThat(extraktion.eingaben.get(1).qr()).isPresent();
        assertThat(extraktion.eingaben.get(1).bild()).isPresent();
        var datei = format.lesen(Files.readAllBytes(ordner.resolve("a.pdf.vorschlag.json")));
        assertThat(datei.rohvorschlag()).isEqualTo(extraktion.roh);
        assertThat(datei.rohvorschlag().sicherheit()).doesNotContainKey(Feld.DATUM);
    }

    @Test
    void renderfristFaelltAufTextZurueck(@TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        var extraktion = new TestExtraktion();
        var auswertung = new LokaleVorschlagAuswertung(new TestOcr(true), extraktion,
                new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 1000);
        List<LokaleVorschlagAuswertung.Status> status = new ArrayList<>();

        var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell",
                (nummer, wert) -> status.add(wert));

        assertThat(ergebnis.geschrieben()).isEqualTo(1);
        assertThat(status).containsExactly(LokaleVorschlagAuswertung.Status.GESCHRIEBEN_FRIST);
        assertThat(extraktion.eingaben.getFirst().text()).isEqualTo("Layout");
        assertThat(extraktion.eingaben.getFirst().qr()).isEmpty();
        assertThat(extraktion.eingaben.getFirst().bild()).isEmpty();
    }

    @Test
    void schreibfehlerEntferntTemporaereDatei(@TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        Path ziel = Files.createDirectory(ordner.resolve("a.pdf.vorschlag.json"));
        Files.writeString(ziel.resolve("belegt"), "synthetisch");
        var auswertung = new LokaleVorschlagAuswertung(new TestOcr(false), new TestExtraktion(),
                new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 1000);

        var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell", (nummer, status) -> { });

        assertThat(ergebnis.fehler()).isEqualTo(1);
        try (var dateien = Files.list(ordner)) {
            assertThat(dateien.map(p -> p.getFileName().toString()))
                    .containsExactlyInAnyOrder("a.pdf", "a.pdf.vorschlag.json");
        }
    }

    @Test
    void nichtLesbaresOriginalZaehltAlsFehler(@TempDir Path ordner) throws Exception {
        Path datei = Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        Files.setPosixFilePermissions(datei, PosixFilePermissions.fromString("---------"));
        try {
            var auswertung = new LokaleVorschlagAuswertung(new TestOcr(false), new TestExtraktion(),
                    new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 1000);
            List<LokaleVorschlagAuswertung.Status> status = new ArrayList<>();

            var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell",
                    (nummer, wert) -> status.add(wert));

            assertThat(ergebnis.fehler()).isEqualTo(1);
            assertThat(ergebnis.vollstaendig()).isFalse();
            assertThat(status).containsExactly(LokaleVorschlagAuswertung.Status.FEHLER);
        } finally {
            Files.setPosixFilePermissions(datei, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void ocrFehlerErzeugtKeineVorschlagsdatei(@TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        var auswertung = new LokaleVorschlagAuswertung(new TestOcr(false, true), new TestExtraktion(),
                new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 1000);

        var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell", (nummer, status) -> { });

        assertThat(ergebnis.fehler()).isEqualTo(1);
        try (var dateien = Files.list(ordner)) {
            assertThat(dateien.map(p -> p.getFileName().toString())).containsExactly("a.pdf");
        }
    }

    @Test
    void prueftModellportNachOcrUnmittelbarVorAufruf(@TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("a.pdf"), "%PDF-synthetisch", StandardCharsets.US_ASCII);
        var extraktion = new TestExtraktion();
        var auswertung = new LokaleVorschlagAuswertung(new TestOcr(false), extraktion,
                new VorschlagsdateiJsonAdapter(), 3, Duration.ofSeconds(5), 1000);
        var pruefungen = new AtomicInteger();
        List<LokaleVorschlagAuswertung.Status> status = new ArrayList<>();

        var ergebnis = auswertung.auswerten(new MandantCode("probe"), ordner, "modell",
                (nummer, wert) -> status.add(wert), () -> pruefungen.getAndIncrement() == 0);

        assertThat(pruefungen).hasValue(2);
        assertThat(ergebnis.fehler()).isEqualTo(1);
        assertThat(status).containsExactly(LokaleVorschlagAuswertung.Status.FEHLER_KEIN_ZUGANG);
        assertThat(extraktion.eingaben).isEmpty();
        try (var dateien = Files.list(ordner)) {
            assertThat(dateien.map(p -> p.getFileName().toString())).containsExactly("a.pdf");
        }
    }

    private static final class TestExtraktion extends MetadatenExtraktion {
        private final List<Eingabe> eingaben = new ArrayList<>();
        private final Rohvorschlag roh = new Rohvorschlag("ART", "Titel", null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(),
                Map.of(Feld.TITEL, new BigDecimal("0.5")));

        TestExtraktion() {
            super(null, null, null, null, null, null, null, null, Duration.ofSeconds(1));
        }

        @Override
        public Optional<QrDaten> qr(UUID id, List<Path> seiten, Instant ende) {
            return Optional.of(new QrDaten("synthetisch", null, null, null, null, null));
        }

        @Override
        public Optional<Seitenbild> bild(UUID id, List<Path> seiten) {
            return Optional.of(new Seitenbild(new byte[]{1}, 1));
        }

        @Override
        public LokaleAntwort rohvorschlag(Eingabe eingabe) {
            eingaben.add(eingabe);
            return new LokaleAntwort(LokaleAntwort.Status.GUELTIG, roh, "alias");
        }

        @Override
        public LokaleAntwort rohvorschlag(Eingabe eingabe, BooleanSupplier modellPortZulaessig) {
            return modellPortZulaessig.getAsBoolean()
                    ? rohvorschlag(eingabe)
                    : new LokaleAntwort(LokaleAntwort.Status.KEIN_ZUGANG, null, null);
        }
    }

    private static final class TestOcr implements OcrPort {
        private final List<Boolean> gerendert = new ArrayList<>();
        private final boolean timeout;
        private final boolean fehler;

        TestOcr(boolean timeout) {
            this(timeout, false);
        }

        TestOcr(boolean timeout, boolean fehler) {
            this.timeout = timeout;
            this.fehler = fehler;
        }

        @Override
        public <T> T verarbeiten(OcrEingabe eingabe, Verwertung<T> verwertung) throws InterruptedException {
            if (fehler) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, "Test");
            }
            try {
                return verwertung.verwerten(new OcrErgebnis(Optional.of(Path.of("synthetisch.pdf")),
                        Optional.empty(), "Volltext", List.of(), false, false));
            } catch (IOException e) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Test", e);
            }
        }

        @Override
        public String layoutText(Path pdf, Duration zeitgrenze) {
            return "Layout";
        }

        @Override
        public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                throws InterruptedException {
            gerendert.add(render.farbig());
            if (timeout) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.ZEITUEBERSCHREITUNG, "Test");
            }
            try {
                return verwertung.verwerten(List.of(Path.of("synthetisch.png")));
            } catch (IOException e) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Test", e);
            }
        }
    }
}
