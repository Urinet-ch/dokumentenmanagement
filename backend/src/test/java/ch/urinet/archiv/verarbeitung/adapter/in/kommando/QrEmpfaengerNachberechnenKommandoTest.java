package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.QrEmpfaengerNachberechnen;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class QrEmpfaengerNachberechnenKommandoTest {

    @Test
    void gibtNurAnzahlenUndKeineDokumentwerteAus() throws Exception {
        MandantKontext kontext = new MandantKontext(null, null, null) {
            @Override
            public <T> T mit(MandantCode code, Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        QrEmpfaengerNachberechnen nachberechnen = new QrEmpfaengerNachberechnen(null, null, null, null,
                1, Duration.ofMinutes(1), 1, Path.of("target/qr-empfaenger-test")) {
            @Override
            public Ergebnis ausfuehren(MandantCode mandant) {
                return new Ergebnis(12, 4);
            }
        };
        QrEmpfaengerNachberechnenKommando kommando =
                new QrEmpfaengerNachberechnenKommando(kontext, nachberechnen);
        ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
        ByteArrayOutputStream fehler = new ByteArrayOutputStream();

        int status;
        try (PrintStream aus = new PrintStream(ausgabe, true, StandardCharsets.UTF_8);
             PrintStream err = new PrintStream(fehler, true, StandardCharsets.UTF_8)) {
            status = kommando.ausfuehren(List.of("nachtragen", "probe"), aus, err);
        }

        assertThat(status).isZero();
        assertThat(ausgabe.toString(StandardCharsets.UTF_8))
                .isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt.%n".formatted());
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
    }
}
