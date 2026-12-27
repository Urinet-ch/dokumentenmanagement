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
    void gibtNurAnzahlenUndKeineDokumentwerteAus() {
        Lauf lauf = lauf(new QrEmpfaengerNachberechnen.Ergebnis(12, 4, 0));

        assertThat(lauf.status()).isZero();
        assertThat(lauf.ausgabe()).isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt, 0 nicht lesbar.%n"
                .formatted());
        assertThat(lauf.fehler()).isEmpty();
    }

    @Test
    void nichtLesbareDokumenteEndenMitExitEins() {
        Lauf lauf = lauf(new QrEmpfaengerNachberechnen.Ergebnis(12, 4, 2));

        assertThat(lauf.status()).isEqualTo(1);
        assertThat(lauf.ausgabe()).isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt, 2 nicht lesbar.%n"
                .formatted());
        assertThat(lauf.fehler()).isEmpty();
    }

    @Test
    void gestoerterObjektspeicherEndetMitExitDreiOhneWerte() {
        Lauf lauf = lauf(null);

        assertThat(lauf.status()).isEqualTo(3);
        assertThat(lauf.ausgabe()).isEmpty();
        assertThat(lauf.fehler()).isEqualTo("QR-Daten konnten nicht sicher nachberechnet werden.%n".formatted());
    }

    /** {@code null} simuliert einen gestörten Objektspeicher. */
    private static Lauf lauf(QrEmpfaengerNachberechnen.Ergebnis ergebnis) {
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
                if (ergebnis == null) {
                    throw new ch.urinet.archiv.ablage.domain.AblageGestoert("probe", new RuntimeException("geheim"));
                }
                return ergebnis;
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
        return new Lauf(status, ausgabe.toString(StandardCharsets.UTF_8), fehler.toString(StandardCharsets.UTF_8));
    }

    private record Lauf(int status, String ausgabe, String fehler) {
    }
}
