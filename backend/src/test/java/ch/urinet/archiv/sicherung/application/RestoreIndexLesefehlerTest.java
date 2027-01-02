package ch.urinet.archiv.sicherung.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.domain.SicherungsArt;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestoreIndexLesefehlerTest {

    private static final String INVENTAR = "e".repeat(64);
    private static final String BUCKET = "f".repeat(64);
    private static final String BUCKET_INDEX = "inventar\tprobe\t-\t" + INVENTAR + "\n"
            + "bucket\tprobe\t0\t" + BUCKET + "\n";
    private static final String INDEX = "db\t-\t-\t" + "a".repeat(64) + "\n"
            + "keycloak\t-\t-\t" + "b".repeat(64) + "\n"
            + "realm\t-\t-\t" + "c".repeat(64) + "\n"
            + "schluessel\t-\t-\t" + "d".repeat(64) + "\n"
            + BUCKET_INDEX;
    private static final MandantCode MANDANT = new MandantCode("probe");
    private static final RestoreIndex.MandantArtefakte ARTEFAKTE =
            new RestoreIndex.MandantArtefakte(INVENTAR, List.of(BUCKET));

    @Test
    void lesefehlerNachVollstaendigemIndexWirdWeitergegebenUndReaderGeschlossen() {
        var fehler = new IOException("Synthetischer Lesefehler");
        var quelle = new TestReader(INDEX, fehler);

        assertThatThrownBy(() -> RestoreIndex.lesen(quelle)).isSameAs(fehler);
        assertThat(quelle.inhaltVollstaendigGelesen).isTrue();
        assertThat(quelle.geschlossen).isTrue();
    }

    @Test
    void lesefehlerNachVollstaendigemBucketIndexWirdWeitergegebenUndReaderGeschlossen() {
        var fehler = new IOException("Synthetischer Lesefehler");
        var quelle = new TestReader(BUCKET_INDEX, fehler);

        assertThatThrownBy(() -> RestoreIndex.lesenBucket(quelle)).isSameAs(fehler);
        assertThat(quelle.inhaltVollstaendigGelesen).isTrue();
        assertThat(quelle.geschlossen).isTrue();
    }

    @Test
    void vollstaendigerIndexWirdGelesenUndReaderGeschlossen() throws IOException {
        var quelle = new TestReader(INDEX, null);

        var index = RestoreIndex.lesen(quelle);

        assertThat(index.allgemein()).containsEntry(SicherungsArt.DB, "a".repeat(64)).hasSize(4);
        assertThat(index.mandanten()).containsOnlyKeys(MANDANT).containsEntry(MANDANT, ARTEFAKTE);
        assertThat(quelle.inhaltVollstaendigGelesen).isTrue();
        assertThat(quelle.geschlossen).isTrue();
    }

    @Test
    void vollstaendigerBucketIndexWirdGelesenUndReaderGeschlossen() throws IOException {
        var quelle = new TestReader(BUCKET_INDEX, null);

        var index = RestoreIndex.lesenBucket(quelle);

        assertThat(index).containsOnlyKeys(MANDANT).containsEntry(MANDANT, ARTEFAKTE);
        assertThat(quelle.inhaltVollstaendigGelesen).isTrue();
        assertThat(quelle.geschlossen).isTrue();
    }

    private static final class TestReader extends Reader {
        private final StringReader inhalt;
        private final IOException fehler;
        private boolean inhaltVollstaendigGelesen;
        private boolean geschlossen;

        private TestReader(String inhalt, IOException fehler) {
            this.inhalt = new StringReader(inhalt);
            this.fehler = fehler;
        }

        @Override
        public int read(char[] ziel, int offset, int laenge) throws IOException {
            int gelesen = inhalt.read(ziel, offset, laenge);
            if (gelesen == -1) {
                inhaltVollstaendigGelesen = true;
                if (fehler != null) {
                    throw fehler;
                }
            }
            return gelesen;
        }

        @Override
        public void close() {
            geschlossen = true;
            inhalt.close();
        }
    }
}
