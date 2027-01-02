package ch.urinet.archiv.export.adapter.out.bericht;

import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBericht;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBerichtDaten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitBestand;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitPdfPort;
import ch.urinet.archiv.vollstaendigkeit.adapter.out.crypto.HmacVollstaendigkeitIdentitaet;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VollstaendigkeitExportAdapterTest {

    @TempDir Path arbeit;

    @Test
    void beideDateienNutzenDenselbenBerichtUndLoeschenDieArbeitsdatei() throws Exception {
        var berichtsdaten = new VollstaendigkeitBerichtDaten(2026, new VollstaendigkeitBestand.Stand(0, 0, true, 0),
                false, false, List.of(new VollstaendigkeitBerichtDaten.Kategorie("FOLGE", "AUSGANGSRECHNUNG",
                        List.of(new VollstaendigkeitBerichtDaten.Luecke("folge:2026-003", null, "2026-003", null)))));
        AtomicBoolean lesend = new AtomicBoolean();
        WerkzeugDaten daten = (WerkzeugDaten) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WerkzeugDaten.class}, (proxy, methode, args) -> {
                    if (methode.getName().equals("nurLesend")) {
                        lesend.set(true);
                    }
                    return null;
                });
        VollstaendigkeitBericht bericht = new VollstaendigkeitBericht(null, null, null, null,
                new HmacVollstaendigkeitIdentitaet()) {
            @Override
            public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                assertThat(lesend).isTrue();
                assertThat(mandant.wert()).isEqualTo("urinet");
                assertThat(jahr).isEqualTo(2026);
                assertThat(sicht.benutzer()).isEqualTo("testbenutzer");
                return berichtsdaten;
            }
        };
        ObjectMapper json = new ObjectMapper();
        var adapter = new VollstaendigkeitExportAdapter(bericht, (datenstand, ziel) -> {
            assertThat(datenstand).isSameAs(berichtsdaten);
            try {
                Files.writeString(ziel, "synthetisches PDF");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, json, daten, new WerkzeugTransaktion(), arbeit);

        var dateien = adapter.erstellen(new MandantCode("urinet"), export("INHABER"));
        var ausJson = new ByteArrayOutputStream();
        var ausPdf = new ByteArrayOutputStream();
        dateien.json().schreiben(ausJson);
        dateien.pdf().schreiben(ausPdf);
        var exportJson = json.readTree(ausJson.toByteArray());
        assertThat(exportJson.path("geschaeftsjahr").asInt()).isEqualTo(2026);
        assertThat(exportJson.path("kategorien").get(0).path("regel").asText()).isEqualTo("FOLGE");
        assertThat(exportJson.path("kategorien").get(0).path("art").asText()).isEqualTo("AUSGANGSRECHNUNG");
        assertThat(exportJson.path("kategorien").get(0).path("luecken").get(0).path("wert").asText())
                .isEqualTo("2026-003");
        assertThat(ausPdf.toString()).isEqualTo("synthetisches PDF");
        try (var dateiliste = Files.list(arbeit)) {
            assertThat(dateiliste).isEmpty();
        }
        assertThatThrownBy(() -> adapter.erstellen(new MandantCode("urinet"), export("MITARBEITER")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pdfWriterFehlerLoeschtArbeitsdatei() throws Exception {
        var dateien = adapterMit((datenstand, ziel) -> {
            assertThat(ziel).exists();
            throw new IllegalStateException("synthetischer PDF-Fehler");
        }).erstellen(new MandantCode("urinet"), export("INHABER"));

        assertThatThrownBy(() -> dateien.pdf().schreiben(OutputStream.nullOutputStream()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetischer PDF-Fehler");
        assertArbeitsverzeichnisLeer();
    }

    @Test
    void zielstreamFehlerLoeschtArbeitsdatei() throws Exception {
        var dateien = adapterMit((datenstand, ziel) -> {
            try {
                Files.writeString(ziel, "synthetisches PDF");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }).erstellen(new MandantCode("urinet"), export("INHABER"));
        OutputStream ziel = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("synthetischer Zielstromfehler");
            }
        };

        assertThatThrownBy(() -> dateien.pdf().schreiben(ziel))
                .isInstanceOf(IOException.class)
                .hasMessage("synthetischer Zielstromfehler");
        assertArbeitsverzeichnisLeer();
    }

    private VollstaendigkeitExportAdapter adapterMit(
            VollstaendigkeitPdfPort pdf) {
        VollstaendigkeitBericht bericht = new VollstaendigkeitBericht(null, null, null, null,
                new HmacVollstaendigkeitIdentitaet()) {
            @Override
            public VollstaendigkeitBerichtDaten erstellen(MandantCode mandant, int jahr, Sichtregel sicht) {
                return new VollstaendigkeitBerichtDaten(jahr, new VollstaendigkeitBestand.Stand(0, 0, true, 0),
                        false, false, List.of());
            }
        };
        WerkzeugDaten daten = (WerkzeugDaten) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WerkzeugDaten.class}, (proxy, methode, args) -> null);
        return new VollstaendigkeitExportAdapter(bericht, pdf, new ObjectMapper(), daten,
                new WerkzeugTransaktion(), arbeit);
    }

    private void assertArbeitsverzeichnisLeer() throws IOException {
        try (var dateiliste = Files.list(arbeit)) {
            assertThat(dateiliste).isEmpty();
        }
    }

    private static Export export(String rolle) {
        return new Export(UUID.randomUUID(), 2026, ExportStatus.OFFEN, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), "testbenutzer", rolle, Instant.EPOCH,
                Optional.empty(), Optional.empty(), Optional.empty());
    }
}
