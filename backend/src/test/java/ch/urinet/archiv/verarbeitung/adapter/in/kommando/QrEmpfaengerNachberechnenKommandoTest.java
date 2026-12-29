package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantVerweigert;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.application.QrEmpfaengerNachberechnen;
import ch.urinet.archiv.verarbeitung.domain.WerkzeugNichtErreichbar;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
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
        assertThat(lauf.ausgabe()).isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt, 0 nicht lesbar, "
                + "0 Fristabläufe beim QR-Leser.%n"
                .formatted());
        assertThat(lauf.fehler()).isEmpty();
    }

    @Test
    void nichtLesbareDokumenteEndenMitExitEins() {
        Lauf lauf = lauf(new QrEmpfaengerNachberechnen.Ergebnis(12, 4, 2));

        assertThat(lauf.status()).isEqualTo(1);
        assertThat(lauf.ausgabe()).isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt, 2 nicht lesbar, "
                + "0 Fristabläufe beim QR-Leser.%n"
                .formatted());
        assertThat(lauf.fehler()).isEmpty();
    }

    @Test
    void weistQrLeserFristablaufSeparatAus() {
        Lauf lauf = lauf(new QrEmpfaengerNachberechnen.Ergebnis(12, 4, 2, 1));

        assertThat(lauf.status()).isEqualTo(1);
        assertThat(lauf.ausgabe()).isEqualTo("QR-Empfänger: 12 Dokumente geprüft, 4 ergänzt, 2 nicht lesbar, "
                + "1 Fristabläufe beim QR-Leser.%n"
                .formatted());
    }

    /** Wie {@code S3Ablage.oeffnen} eine Störung meldet: Exit 3, Fehlercode, keine Werte. */
    @Test
    void gestoerterObjektspeicherEndetMitExitDreiOhneWerte() {
        Lauf lauf = lauf(() -> {
            throw new FachFehler(Fehlercode.SPEICHER_NICHT_ERREICHBAR);
        });

        assertThat(lauf.status()).isEqualTo(3);
        assertThat(lauf.ausgabe()).isEmpty();
        assertThat(lauf.fehler())
                .isEqualTo("QR-Daten konnten nicht sicher nachberechnet werden: FachFehler (SPEICHER_NICHT_ERREICHBAR)%n"
                        .formatted());
    }

    @Test
    void nichtErreichbarerWerkzeugdienstEndetMitExitDrei() {
        Lauf lauf = lauf(() -> {
            throw new WerkzeugNichtErreichbar("Werkzeugdienst nicht erreichbar", new IOException("geheim"));
        });

        assertThat(lauf.status()).isEqualTo(3);
        assertThat(lauf.fehler()).isEqualTo(
                "QR-Daten konnten nicht sicher nachberechnet werden: WerkzeugNichtErreichbar%n".formatted());
    }

    @Test
    void ioFehlerNenntDieUrsacheNichtDenUmschlag() {
        Lauf lauf = lauf(() -> {
            throw new UncheckedIOException(new NoSuchFileException("geheim"));
        });

        assertThat(lauf.status()).isEqualTo(3);
        assertThat(lauf.fehler()).isEqualTo(
                "QR-Daten konnten nicht sicher nachberechnet werden: NoSuchFileException%n".formatted());
    }

    @Test
    void unbekannterMandantEndetMitExitEins() {
        Lauf lauf = lauf(() -> {
            throw new MandantVerweigert("Mandant unbekannt oder inaktiv");
        });

        assertThat(lauf.status()).isEqualTo(1);
        assertThat(lauf.ausgabe()).isEmpty();
        assertThat(lauf.fehler()).isEqualTo("Mandant «probe» ist nicht angelegt oder nicht aktiv.%n".formatted());
    }

    private static Lauf lauf(QrEmpfaengerNachberechnen.Ergebnis ergebnis) {
        return lauf(() -> ergebnis);
    }

    private static Lauf lauf(Supplier<QrEmpfaengerNachberechnen.Ergebnis> ergebnis) {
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
                return ergebnis.get();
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
