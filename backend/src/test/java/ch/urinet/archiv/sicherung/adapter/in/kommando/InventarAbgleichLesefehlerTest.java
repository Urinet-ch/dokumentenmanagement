package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.ablage.domain.Objektversion;
import ch.urinet.archiv.sicherung.application.SicherungBucketExport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

class InventarAbgleichLesefehlerTest {

    private static final String ZEIT = "2026-01-01T00:00:00Z";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void lesefehlerBeimNormalenVergleichWirdNichtAlsDateiendeBehandelt() {
        var reader = new LesefehlerNachInhalt(zeile("archiv/a", "v1"));
        var abgleich = new InventarAbgleich(reader, JSON);

        var ausnahme = catchThrowable(
                () -> abgleich.test(new Objektversion("archiv/z", "v2", false, Instant.parse(ZEIT), 1)));

        assertThat(ausnahme).isInstanceOf(UncheckedIOException.class);
        assertThat(ausnahme.getCause()).isSameAs(reader.fehler);
    }

    @Test
    void lesefehlerBeiVollstaendigkeitspruefungWirdNichtAlsDateiendeBehandelt() {
        var reader = new LesefehlerNachInhalt(zeile("archiv/a", "v1"));
        var abgleich = new InventarAbgleich(reader, JSON);

        var ausnahme = catchThrowable(abgleich::vollstaendigPruefen);

        assertThat(ausnahme).isInstanceOf(UncheckedIOException.class);
        assertThat(ausnahme.getCause()).isSameAs(reader.fehler);
    }

    @Test
    void vollstaendigLesbaresInventarKannVerglichenUndGeprueftWerden() {
        var abgleich = new InventarAbgleich(new StringReader(zeile("archiv/a", "v1")), JSON);

        assertThat(abgleich.test(new Objektversion("archiv/z", "v2", false, Instant.parse(ZEIT), 1))).isTrue();
        assertThatCode(abgleich::vollstaendigPruefen).doesNotThrowAnyException();
    }

    private static String zeile(String schluessel, String versionId) {
        return ("{\"format\":\"%s\",\"schluessel\":\"%s\",\"versionId\":\"%s\",\"loeschmarke\":false,"
                + "\"groesse\":1,\"lastModified\":\"%s\",\"sha256\":\"\",\"sperrmodus\":null,"
                + "\"retainUntil\":null}\n")
                .formatted(SicherungBucketExport.INVENTAR_FORMAT_V1, schluessel, versionId, ZEIT);
    }

    private static final class LesefehlerNachInhalt extends Reader {

        private final StringReader inhalt;
        private final IOException fehler = new IOException("synthetischer Lesefehler");

        private LesefehlerNachInhalt(String inhalt) {
            this.inhalt = new StringReader(inhalt);
        }

        @Override
        public int read(char[] ziel, int offset, int laenge) throws IOException {
            int gelesen = inhalt.read(ziel, offset, laenge);
            if (gelesen == -1) {
                throw fehler;
            }
            return gelesen;
        }

        @Override
        public void close() {
            inhalt.close();
        }
    }
}
