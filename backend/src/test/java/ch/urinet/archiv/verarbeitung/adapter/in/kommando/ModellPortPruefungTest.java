package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ModellPortPruefungTest {

    @Test
    void eigenerListenerIstErlaubtUndFremderWirdAbgelehnt() {
        List<String> eigeneArgumente = new java.util.ArrayList<>();
        var eigenerListener = new ModellPortPruefung(argumente -> {
            eigeneArgumente.addAll(argumente);
            return new ProzessAttrappe("L" + System.getProperty("user.name")
                    + "\nf3\nn127.0.0.1:1234\n", 0);
        });

        assertThat(eigenerListener.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isTrue();
        assertThat(eigeneArgumente).containsExactly(
                "lsof", "-nP", "-iTCP:1234", "-sTCP:LISTEN", "-F", "nL");

        var fremderListener = new ModellPortPruefung(
                argumente -> new ProzessAttrappe("Landeres-konto\nf3\nn127.0.0.1:1234\n", 0));
        assertThat(fremderListener.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();

        var mehrereListener = new ModellPortPruefung(argumente ->
                new ProzessAttrappe("L" + System.getProperty("user.name") + "\nf3\nn127.0.0.1:1234\n"
                        + "Landere-person\nf4\nn127.0.0.1:1234\n", 0));
        assertThat(mehrereListener.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();

        var falscheBindung = new ModellPortPruefung(argumente ->
                new ProzessAttrappe("L" + System.getProperty("user.name") + "\nf3\nn*:1234\n", 0));
        assertThat(falscheBindung.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();
    }

    @Test
    void nichtLokalerOderNichtErmittelbarerListenerWirdAbgelehnt() {
        int[] starts = {0};
        var pruefung = new ModellPortPruefung(argumente -> {
            starts[0]++;
            return new ProzessAttrappe("", 1);
        });

        assertThat(pruefung.gehoertDemBenutzer("https://archiv.example.invalid")).isFalse();
        assertThat(starts[0]).isZero();
        assertThat(pruefung.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();
        assertThat(starts[0]).isEqualTo(1);
        assertThat(pruefung.gehoertDemBenutzer("http://localhost:1234/v1")).isFalse();
        assertThat(pruefung.gehoertDemBenutzer("http://127.0.0.1/v1")).isFalse();
        assertThat(starts[0]).isEqualTo(1);
    }

    @Test
    void zeitueberschreitungBeendetDenLsofProzess() {
        var prozess = new ProzessAttrappe("", 0, false);
        var pruefung = new ModellPortPruefung(argumente -> {
            assertThat(argumente).containsExactly(
                    "lsof", "-nP", "-iTCP:1234", "-sTCP:LISTEN", "-F", "nL");
            return prozess;
        });

        assertThat(pruefung.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();
        assertThat(prozess.zwangsweiseBeendet()).isTrue();
    }

    @Test
    void fehlendesLsofWirdAbgelehnt() {
        var pruefung = new ModellPortPruefung(argumente -> {
            throw new IOException("synthetischer Startfehler");
        });

        assertThat(pruefung.gehoertDemBenutzer("http://127.0.0.1:1234/v1")).isFalse();
    }

    private static final class ProzessAttrappe extends Process {
        private final InputStream ausgabe;
        private final int status;
        private final boolean rechtzeitigBeendet;
        private boolean zwangsweiseBeendet;

        private ProzessAttrappe(String ausgabe, int status) {
            this(ausgabe, status, true);
        }

        private ProzessAttrappe(String ausgabe, int status, boolean rechtzeitigBeendet) {
            this.ausgabe = new ByteArrayInputStream(ausgabe.getBytes(StandardCharsets.UTF_8));
            this.status = status;
            this.rechtzeitigBeendet = rechtzeitigBeendet;
        }

        private boolean zwangsweiseBeendet() {
            return zwangsweiseBeendet;
        }

        @Override
        public OutputStream getOutputStream() {
            return new ByteArrayOutputStream();
        }

        @Override
        public InputStream getInputStream() {
            return ausgabe;
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() {
            return status;
        }

        @Override
        public boolean waitFor(long timeout, TimeUnit unit) {
            return rechtzeitigBeendet;
        }

        @Override
        public int exitValue() {
            return status;
        }

        @Override
        public void destroy() {
        }

        @Override
        public Process destroyForcibly() {
            zwangsweiseBeendet = true;
            return this;
        }

        @Override
        public boolean isAlive() {
            return false;
        }
    }
}
