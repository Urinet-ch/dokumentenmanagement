package ch.urinet.archiv.dokument.adapter.in.rest;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileStoreAttributeView;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadPlatzTest {
    @Test
    void prueftPlatzUndReserveAufDemDateisystem() {
        FileStore speicher = new TestSpeicher(1000);
        assertThatCode(() -> UploadPlatz.pruefen(speicher, 200, 800)).doesNotThrowAnyException();
        assertThatThrownBy(() -> UploadPlatz.pruefen(speicher, 200, 801))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPEICHERPLATZ_FEHLT));
        assertThatThrownBy(() -> UploadPlatz.pruefen(speicher, 1001, 0))
                .isInstanceOf(FachFehler.class);
    }

    private static class TestSpeicher extends FileStore {
        private final long frei;

        TestSpeicher(long frei) {
            this.frei = frei;
        }

        @Override public String name() { return "test"; }
        @Override public String type() { return "test"; }
        @Override public boolean isReadOnly() { return false; }
        @Override public long getTotalSpace() { return frei; }
        @Override public long getUsableSpace() { return frei; }
        @Override public long getUnallocatedSpace() { return frei; }
        @Override public boolean supportsFileAttributeView(Class<? extends FileAttributeView> type) { return false; }
        @Override public boolean supportsFileAttributeView(String name) { return false; }
        @Override public <V extends FileStoreAttributeView> V getFileStoreAttributeView(Class<V> type) { return null; }
        @Override public Object getAttribute(String attribute) throws IOException { throw new IOException(); }
    }
}
