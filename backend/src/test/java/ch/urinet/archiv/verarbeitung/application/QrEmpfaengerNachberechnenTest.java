package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort.Kandidat;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrDaten;
import ch.urinet.archiv.ki.application.QrLeserPort;
import ch.urinet.archiv.ki.domain.QrDaten;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.OcrFehlgeschlagen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QrEmpfaengerNachberechnenTest {

    @TempDir
    Path tmp;

    @Test
    void fuelltEmpfaengerIdempotentAusDerPdfaNach() throws Exception {
        MandantCode mandant = new MandantCode("probe");
        UUID id = new UUID(0, 1);
        byte[] pdfa = "synthetische PDF/A".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        DateiSchluessel schluessel = DateiSchluessel.pdfa(2026, id);
        Kandidat kandidat = new Kandidat(id, 2026, Ablageort.EINGANG,
                schluessel.pfad(Ablageort.EINGANG), "version", hash(pdfa));
        InMemoryQrDaten daten = new InMemoryQrDaten(kandidat);
        AtomicInteger qrLeseaufrufe = new AtomicInteger();
        QrLeserPort qrLeser = (dokument, seiten, ende) -> {
            qrLeseaufrufe.incrementAndGet();
            return Optional.of(new QrDaten("CH0000000000000000000", new BigDecimal("10.00"), "CHF", "NON",
                    null, "Synthetische Zahlung"));
        };
        OcrPort ocr = new OcrPort() {
            @Override
            public <T> T verarbeiten(ch.urinet.archiv.verarbeitung.domain.OcrEingabe eingabe,
                                     Verwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                try {
                    return verwertung.verwerten(List.of(tmp.resolve("synthetische-seite.png")));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        };
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, ablage(pdfa), ocr, qrLeser,
                3, Duration.ofMinutes(1), 1_000_000, tmp.resolve("arbeit"));

        assertThat(nachberechnen.ausfuehren(mandant)).isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 1, 0));
        SwissQrDaten ersterStand = daten.qrDaten;
        assertThat(ersterStand.qrCode().zahlungsempfaenger()).isEqualTo("Synthetische Zahlung");
        assertThat(nachberechnen.ausfuehren(mandant)).isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(0, 0, 0));
        assertThat(daten.qrDaten).isSameAs(ersterStand);
        assertThat(qrLeseaufrufe).hasValue(1);
        try (var dateien = Files.list(tmp.resolve("arbeit"))) {
            assertThat(dateien.toList()).isEmpty();
        }
    }

    @Test
    void defektesDokumentWirdUebersprungenUndAlsNichtLesbarGezaehlt() throws Exception {
        UUID id = new UUID(0, 2);
        byte[] pdfa = "synthetische PDF/A".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Kandidat kandidat = new Kandidat(id, 2026, Ablageort.EINGANG,
                DateiSchluessel.pdfa(2026, id).pfad(Ablageort.EINGANG), "version",
                hash("andere PDF/A".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        InMemoryQrDaten daten = new InMemoryQrDaten(kandidat);
        QrLeserPort qrLeser = (dokument, seiten, ende) -> {
            throw new AssertionError("Ein defektes Dokument darf nicht gerendert werden");
        };
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, ablage(pdfa), null, qrLeser,
                3, Duration.ofMinutes(1), 1_000_000, tmp.resolve("arbeit"));

        assertThat(nachberechnen.ausfuehren(new MandantCode("probe")))
                .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 0, 1));
        assertThat(daten.qrDaten).isNull();
        try (var dateien = Files.list(tmp.resolve("arbeit"))) {
            assertThat(dateien.toList()).isEmpty();
        }
    }

    /** Review PR #1805, Muss 1: Ein nicht darstellbares PDF zählt als «nicht lesbar», der nächste wird ergänzt. */
    @Test
    void nichtDarstellbaresPdfWirdUebersprungenUndDasNaechsteErgaenzt() throws Exception {
        Kandidat defekt = kandidat(new UUID(0, 3));
        Kandidat gut = kandidat(new UUID(0, 4));
        MehrereQrDaten daten = new MehrereQrDaten(List.of(defekt, gut));
        AtomicInteger renderaufrufe = new AtomicInteger();
        OcrPort ocr = ocr(() -> {
            if (renderaufrufe.incrementAndGet() == 1) {
                throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.WERKZEUG, "pdftoppm endete mit Exit-Code 1");
            }
        });

        assertThat(nachberechnen(daten, ocr).ausfuehren(new MandantCode("probe")))
                .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(2, 1, 1));
        assertThat(daten.ergaenzt).containsOnlyKeys(gut.id());
        try (var dateien = Files.list(tmp.resolve("arbeit"))) {
            assertThat(dateien.toList()).isEmpty();
        }
    }

    @Test
    void zeitUndGrenzenZaehlenAlsNichtLesbar() throws Exception {
        for (OcrFehlgeschlagen.Art art : List.of(OcrFehlgeschlagen.Art.ZEITUEBERSCHREITUNG,
                OcrFehlgeschlagen.Art.SEITEN_GRENZE, OcrFehlgeschlagen.Art.PIXEL_GRENZE,
                OcrFehlgeschlagen.Art.RESSOURCEN_GRENZE)) {
            MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 5))));
            OcrPort ocr = ocr(() -> {
                throw new OcrFehlgeschlagen(art, "Grenze");
            });
            assertThat(nachberechnen(daten, ocr).ausfuehren(new MandantCode("probe"))).as(art.name())
                    .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 0, 1));
        }
    }

    @Test
    void fristablaufDesQrLesersWirdZusatzlichAusgewiesen() throws Exception {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 11))));
        QrLeserPort qrLeser = new QrLeserPort() {
            @Override
            public Optional<QrDaten> lesen(UUID dokument, List<Path> seiten, java.time.Instant ende) {
                return Optional.empty();
            }

            @Override
            public LeseErgebnis lesenMitFrist(UUID dokument, List<Path> seiten, java.time.Instant ende) {
                return new LeseErgebnis(Optional.empty(), true);
            }
        };
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, ablage(PDFA),
                ocr(() -> { }), qrLeser, 3, Duration.ofMinutes(1), 1_000_000, tmp.resolve("arbeit"));

        assertThat(nachberechnen.ausfuehren(new MandantCode("probe")))
                .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 0, 0, 1));
    }

    @Test
    void lesbaresDokumentOhneQrCodeZaehltNichtAlsNichtLesbar() throws Exception {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 13))));
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, ablage(PDFA),
                ocr(() -> { }), (dokument, seiten, ende) -> Optional.empty(), 3, Duration.ofMinutes(1), 1_000_000,
                tmp.resolve("arbeit"));

        assertThat(nachberechnen.ausfuehren(new MandantCode("probe")))
                .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 0, 0, 0));
    }

    @Test
    void lesbareCodesBleibenBeiUnvollstaendigemLeselaufErhalten() throws Exception {
        Kandidat kandidat = kandidat(new UUID(0, 12));
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat));
        QrDaten qr = new QrDaten("CH0000000000000000000", new BigDecimal("10.00"), "CHF", "NON",
                null, "Synthetische Zahlung");
        QrLeserPort qrLeser = new QrLeserPort() {
            @Override
            public Optional<QrDaten> lesen(UUID dokument, List<Path> seiten, java.time.Instant ende) {
                return Optional.of(qr);
            }

            @Override
            public LeseErgebnis lesenMitFrist(UUID dokument, List<Path> seiten, java.time.Instant ende) {
                return new LeseErgebnis(Optional.of(qr), true);
            }
        };
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, ablage(PDFA),
                ocr(() -> { }), qrLeser, 3, Duration.ofMinutes(1), 1_000_000, tmp.resolve("arbeit"));

        assertThat(nachberechnen.ausfuehren(new MandantCode("probe")))
                .isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 1, 0, 1));
        assertThat(daten.ergaenzt).containsKey(kandidat.id());
    }

    @Test
    void unbekannterAblageortZaehltAlsNichtLesbar() throws Exception {
        UUID id = new UUID(0, 6);
        MehrereQrDaten daten = new MehrereQrDaten(List.of(new Kandidat(id, 2026, null, "fremd/" + id, "version",
                hash(PDFA))));

        assertThat(nachberechnen(daten, ocr(() -> {
            throw new AssertionError("nicht rendern");
        })).ausfuehren(new MandantCode("probe"))).isEqualTo(new QrEmpfaengerNachberechnen.Ergebnis(1, 0, 1));
    }

    /** Review PR #1805, Muss 1: Werkzeugdienst nicht erreichbar bricht den Lauf ab (Kommando: Exit 3). */
    @Test
    void nichtErreichbarerWerkzeugdienstBrichtAb() {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 7)), kandidat(new UUID(0, 8))));
        OcrPort ocr = ocr(() -> {
            throw new WerkzeugNichtErreichbar("Werkzeugdienst nicht erreichbar", new IOException("verbindung"));
        });

        assertThatThrownBy(() -> nachberechnen(daten, ocr).ausfuehren(new MandantCode("probe")))
                .isInstanceOf(WerkzeugNichtErreichbar.class);
        assertThat(daten.ergaenzt).isEmpty();
    }

    @Test
    void einAusgabeFehlerDerDarstellungBrichtAb() {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 9))));
        OcrPort ocr = ocr(() -> {
            throw new OcrFehlgeschlagen(OcrFehlgeschlagen.Art.EIN_AUSGABE, "Arbeitsverzeichnis");
        });

        assertThatThrownBy(() -> nachberechnen(daten, ocr).ausfuehren(new MandantCode("probe")))
                .isInstanceOf(OcrFehlgeschlagen.class);
    }

    /** Review PR #1805, Soll 1: volle Platte oder Netzabbruch beim Kopieren ist kein defektes Dokument. */
    @Test
    void ioFehlerBeimKopierenBrichtAb() {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 10))));
        AblagePort abbrechend = (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, method, args) -> {
                    if (method.getName().equals("oeffnen")) {
                        return new ch.urinet.archiv.ablage.domain.DateiStrom(new java.io.InputStream() {
                            @Override
                            public int read() throws IOException {
                                throw new IOException("Netzabbruch");
                            }
                        }, PDFA.length);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(daten, abbrechend,
                ocr(() -> { }), gueltigerLeser(), 3, Duration.ofMinutes(1), 1_000_000, tmp.resolve("arbeit"));

        assertThatThrownBy(() -> nachberechnen.ausfuehren(new MandantCode("probe"))).isInstanceOf(IOException.class);
        assertArbeitsverzeichnisLeer();
    }

    @Test
    void arbeitsverzeichnisWirdNachUnterbruchGeloescht() {
        MehrereQrDaten daten = new MehrereQrDaten(List.of(kandidat(new UUID(0, 14))));
        QrEmpfaengerNachberechnen nachberechnen = nachberechnen(daten, ocr(() -> {
            throw new InterruptedException("synthetischer Abbruch");
        }));

        assertThatThrownBy(() -> nachberechnen.ausfuehren(new MandantCode("probe")))
                .isInstanceOf(InterruptedException.class);
        assertArbeitsverzeichnisLeer();
    }

    private static final byte[] PDFA = "synthetische PDF/A".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private static Kandidat kandidat(UUID id) {
        return new Kandidat(id, 2026, Ablageort.EINGANG, DateiSchluessel.pdfa(2026, id).pfad(Ablageort.EINGANG),
                "version", hash(PDFA));
    }

    private QrEmpfaengerNachberechnen nachberechnen(DokumentQrEmpfaengerPort daten, OcrPort ocr) {
        return new QrEmpfaengerNachberechnen(daten, ablage(PDFA), ocr, gueltigerLeser(), 3, Duration.ofMinutes(1),
                1_000_000, tmp.resolve("arbeit"));
    }

    private static QrLeserPort gueltigerLeser() {
        return (dokument, seiten, ende) -> Optional.of(new QrDaten("CH0000000000000000000", new BigDecimal("10.00"),
                "CHF", "NON", null, "Synthetische Zahlung"));
    }

    /** {@code vorDemLesen} wirft, um eine scheiternde Darstellung zu simulieren. */
    private OcrPort ocr(VorDemLesen vorDemLesen) {
        return new OcrPort() {
            @Override
            public <T> T verarbeiten(ch.urinet.archiv.verarbeitung.domain.OcrEingabe eingabe,
                                     Verwertung<T> verwertung) {
                throw new UnsupportedOperationException();
            }

            @Override
            public String layoutText(Path pdf, Duration zeitgrenze) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T seitenbilder(Path pdf, Render render, Seitenverwertung<T> verwertung)
                    throws InterruptedException {
                vorDemLesen.ausfuehren();
                try {
                    return verwertung.verwerten(List.of(tmp.resolve("synthetische-seite.png")));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        };
    }

    @FunctionalInterface
    private interface VorDemLesen {
        void ausfuehren() throws InterruptedException;
    }

    private void assertArbeitsverzeichnisLeer() {
        try (var dateien = Files.list(tmp.resolve("arbeit"))) {
            assertThat(dateien.toList()).isEmpty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class MehrereQrDaten implements DokumentQrEmpfaengerPort {
        private final List<Kandidat> kandidaten;
        private final java.util.Map<UUID, SwissQrDaten> ergaenzt = new java.util.HashMap<>();

        private MehrereQrDaten(List<Kandidat> kandidaten) {
            this.kandidaten = kandidaten;
        }

        @Override
        public List<Kandidat> kandidaten(UUID nachId, int limit) {
            return kandidaten.stream().filter(k -> k.id().compareTo(nachId) > 0 && !ergaenzt.containsKey(k.id()))
                    .limit(limit).toList();
        }

        @Override
        public boolean qrDatenErgaenzen(Kandidat erwartet, SwissQrDaten ergaenzung) {
            return kandidaten.contains(erwartet) && ergaenzt.putIfAbsent(erwartet.id(), ergaenzung) == null;
        }
    }

    private static String hash(byte[] daten) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(daten));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static AblagePort ablage(byte[] pdfa) {
        return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[]{AblagePort.class}, (proxy, method, args) -> {
                    if (method.getName().equals("oeffnen")) {
                        return new ch.urinet.archiv.ablage.domain.DateiStrom(
                                new ByteArrayInputStream(pdfa), pdfa.length);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static final class InMemoryQrDaten implements DokumentQrEmpfaengerPort {
        private final Kandidat kandidat;
        private SwissQrDaten qrDaten;

        private InMemoryQrDaten(Kandidat kandidat) {
            this.kandidat = kandidat;
        }

        @Override
        public List<Kandidat> kandidaten(UUID nachId, int limit) {
            return qrDaten == null && kandidat.id().compareTo(nachId) > 0 ? List.of(kandidat) : List.of();
        }

        @Override
        public boolean qrDatenErgaenzen(Kandidat erwartet, SwissQrDaten ergaenzung) {
            if (qrDaten != null || !kandidat.equals(erwartet)) {
                return false;
            }
            qrDaten = ergaenzung;
            return true;
        }
    }
}
