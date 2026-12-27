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
