package ch.urinet.archiv.steuer.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SteuerMappeGrenzenTest {
    @Test
    void fehlermeldungenNennenEineVerfuegbareHandlung() {
        for (var grund : SteuerMappeGrenzen.Grund.values()) {
            String meldung = grund == SteuerMappeGrenzen.Grund.PDF_A_FEHLT
                    ? grund.meldung() : new SteuerMappeGrenzen.Ueberschritten(grund, 1).getMessage();
            assertThat(meldung).contains("Dokumente in der Steuerübersicht")
                    .doesNotContain("Auswahl aufteilen", "Auswahl ein", "Mappe aufteilen", "an den Inhaber");
            if (grund == SteuerMappeGrenzen.Grund.PDF_A_FEHLT) {
                assertThat(meldung).contains("prüfen Sie die archivierten Dateien");
            } else {
                assertThat(meldung).contains("Belege einzeln herunter");
            }
        }
    }

    @Test
    void limitgebundeneMeldungenVerlangenDieGrenze() {
        assertThatThrownBy(() -> SteuerMappeGrenzen.Grund.DOKUMENTE.meldung())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Für diese Meldung ist die konfigurierte Grenze erforderlich.");
    }

    @Test
    void jedeBetriebsgrenzeIstInklusivUndUeberschreitungHatEinenKontrolliertenFehler() {
        var grenzen = SteuerMappeGrenzen.STANDARD;
        assertThatCode(() -> grenzen.dokumente(199)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.dokumente(200)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.seiten(1_999)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.seiten(2_000)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.eingabedatei(100L * 1024 * 1024 - 1)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.eingabedatei(100L * 1024 * 1024)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.eingaben(500L * 1024 * 1024 - 1)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.eingaben(500L * 1024 * 1024)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.ausgabe(500L * 1024 * 1024 - 1)).doesNotThrowAnyException();
        assertThatCode(() -> grenzen.ausgabe(500L * 1024 * 1024)).doesNotThrowAnyException();

        assertThatThrownBy(() -> grenzen.dokumente(201))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.DOKUMENTE));
        assertThatThrownBy(() -> grenzen.seiten(2_001))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.SEITEN));
        assertThatThrownBy(() -> grenzen.eingabedatei(100L * 1024 * 1024 + 1))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.EINGABEDATEI));
        assertThatThrownBy(() -> grenzen.eingaben(500L * 1024 * 1024 + 1))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.EINGABEN));
        assertThatThrownBy(() -> grenzen.ausgabe(500L * 1024 * 1024 + 1))
                .isInstanceOfSatisfying(SteuerMappeGrenzen.Ueberschritten.class,
                        e -> assertThat(e.grund()).isEqualTo(SteuerMappeGrenzen.Grund.AUSGABE));
    }

    @Test
    void konfigurierbareGrenzenMeldenIhreTatsaechlicheGroesse() {
        var grenzen = new SteuerMappeGrenzen(1, 2, 3L * 1024 * 1024, 4L * 1024 * 1024,
                5L * 1024 * 1024);

        assertThatThrownBy(() -> grenzen.dokumente(2))
                .hasMessage("Die Mappe überschreitet die Dokumentgrenze von 1. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter.");
        assertThatThrownBy(() -> grenzen.seiten(3))
                .hasMessage("Die Mappe überschreitet die Seitengrenze von 2. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter.");
        assertThatThrownBy(() -> grenzen.eingabedatei(3L * 1024 * 1024 + 1))
                .hasMessage("Eine PDF/A-Datei überschreitet die Grenze von 3 MiB. Öffnen Sie die Dokumente in der Steuerübersicht und laden Sie die Belege einzeln herunter.");
    }
}
