package ch.urinet.archiv.verarbeitung.adapter.in.kommando;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KlassifizierungsTokenTest {

    private static final String TOKEN = "ua_" + "abcdefghijk1" + "_" + String.valueOf((char) 65).repeat(43);

    @TempDir
    Path tmp;

    @Test
    void liestNurTokenAusEigenerDateiMitRechten600Oder400() throws Exception {
        Path lesbar = datei(TOKEN, "rw-------");
        Path nurLesbar = datei(TOKEN, "r--------");

        assertThat(KlassifizierungsToken.ausDatei(lesbar)).isEqualTo(TOKEN);
        assertThat(KlassifizierungsToken.ausDatei(nurLesbar)).isEqualTo(TOKEN);
    }

    @Test
    void erkenntProduktiveTokensUndakzeptiertNurExpliziteDevOderTestkennungen() throws Exception {
        Path dev = datei("dev-lokaler-test", "rw-------");
        Path test = datei("test-lokaler-test", "rw-------");

        assertThat(KlassifizierungsToken.istProduktivesToken(TOKEN)).isTrue();
        assertThat(KlassifizierungsToken.istProduktivesToken("test-lokaler-test")).isFalse();
        assertThat(KlassifizierungsToken.ausDatei(dev)).isEqualTo("dev-lokaler-test");
        assertThat(KlassifizierungsToken.ausDatei(test)).isEqualTo("test-lokaler-test");
    }

    @Test
    void verwendetEineAngegebeneDateiOhneDenSchluesselbundAbzufragen() throws Exception {
        Path datei = datei("test-datei-token", "rw-------");
        AtomicInteger aufrufe = new AtomicInteger();
        KlassifizierungsToken.SchluesselbundLesen schluesselbund = mandant -> {
            aufrufe.incrementAndGet();
            return Optional.of("test-schluesselbund-token");
        };

        assertThat(KlassifizierungsToken.lesen("beispiel", datei, schluesselbund, tmp.resolve("standard-token")))
                .isEqualTo("test-datei-token");
        assertThat(aufrufe).hasValue(0);
    }

    @Test
    void eineAngegebeneFehlendeDateiUeberspringtDenSchluesselbund() {
        AtomicInteger aufrufe = new AtomicInteger();
        KlassifizierungsToken.SchluesselbundLesen schluesselbund = mandant -> {
            aufrufe.incrementAndGet();
            return Optional.of("test-schluesselbund-token");
        };

        assertThatThrownBy(() -> KlassifizierungsToken.lesen("beispiel", tmp.resolve("fehlt"),
                schluesselbund, tmp.resolve("standard-token")))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class)
                .hasMessageContaining("Token-Datei");
        assertThat(aufrufe).hasValue(0);
    }

    @Test
    void eineAngegebeneUngueltigeDateiUeberspringtDenSchluesselbund() throws Exception {
        Path datei = datei("ungueltig-test-token", "rw-------");
        AtomicInteger aufrufe = new AtomicInteger();
        KlassifizierungsToken.SchluesselbundLesen schluesselbund = mandant -> {
            aufrufe.incrementAndGet();
            return Optional.of("test-schluesselbund-token");
        };

        assertThatThrownBy(() -> KlassifizierungsToken.lesen("beispiel", datei, schluesselbund,
                tmp.resolve("standard-token")))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class)
                .hasMessageContaining("kein gültiges API-Token");
        assertThat(aufrufe).hasValue(0);
    }

    @Test
    void ohneDateiangabeVerwendetZuerstDenSchluesselbundUndDannDieStandarddatei() throws Exception {
        Path standard = datei("test-standard-token", "rw-------");
        AtomicInteger aufrufe = new AtomicInteger();
        KlassifizierungsToken.SchluesselbundLesen schluesselbund = mandant -> {
            aufrufe.incrementAndGet();
            return Optional.empty();
        };

        assertThat(KlassifizierungsToken.lesen("beispiel", null, schluesselbund, standard))
                .isEqualTo("test-standard-token");
        assertThat(aufrufe).hasValue(1);

        assertThat(KlassifizierungsToken.lesen("beispiel", null,
                mandant -> Optional.of("test-schluesselbund-token"),
                standard))
                .isEqualTo("test-schluesselbund-token");
    }

    @Test
    void lehntZuWeiteRechteLinksUndUngueltigeTokensAbOhneWerteZuNennen() throws Exception {
        Path zuWeit = datei(TOKEN, "rw-r-----");
        Path falsch = datei("synthetisch-geheim", "rw-------");
        Path echt = datei(TOKEN, "rw-------");
        Path link = tmp.resolve("token-link");
        Files.createSymbolicLink(link, echt);

        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(zuWeit))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class);
        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(falsch))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class)
                .hasMessageNotContaining("synthetisch-geheim");
        assertThatThrownBy(() -> KlassifizierungsToken.ausDatei(link))
                .isInstanceOf(KlassifizierungsToken.Ungueltig.class);
    }

    @Test
    void beendetUndSchliesstSchluesselbundprozessBeiFristablaufUndUnterbruch() throws Exception {
        for (boolean unterbrochen : new boolean[]{false, true}) {
            ProzessAttrappe prozess = new ProzessAttrappe(unterbrochen);
            if (unterbrochen) {
                assertThatThrownBy(() -> KlassifizierungsToken.ausSchluesselbund("probe", mandant -> prozess))
                        .isInstanceOf(KlassifizierungsToken.Ungueltig.class)
                        .hasMessageContaining("unterbrochen");
                assertThat(Thread.interrupted()).isTrue();
            } else {
                assertThat(KlassifizierungsToken.ausSchluesselbund("probe", mandant -> prozess)).isEmpty();
            }
            assertThat(prozess.zwangsweiseBeendet).isTrue();
            assertThat(prozess.abgeholt).isTrue();
            assertThat(prozess.stdinGeschlossen).isTrue();
            assertThat(prozess.stdoutGeschlossen).isTrue();
        }
    }

    private Path datei(String inhalt, String rechte) throws Exception {
        Path datei = Files.createTempFile(tmp, "token", "");
        Files.writeString(datei, inhalt);
        Files.setPosixFilePermissions(datei, PosixFilePermissions.fromString(rechte));
        return datei;
    }

    private static final class ProzessAttrappe extends Process {
        private final boolean unterbrochen;
        private boolean zwangsweiseBeendet;
        private boolean abgeholt;
        private boolean stdinGeschlossen;
        private boolean stdoutGeschlossen;

        private ProzessAttrappe(boolean unterbrochen) {
            this.unterbrochen = unterbrochen;
        }

        @Override
        public OutputStream getOutputStream() {
            return new ByteArrayOutputStream() {
                @Override
                public void close() {
                    stdinGeschlossen = true;
                }
            };
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(new byte[0]) {
                @Override
                public void close() {
                    stdoutGeschlossen = true;
                }
            };
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public boolean waitFor(long timeout, TimeUnit unit) throws InterruptedException {
            if (unterbrochen && !zwangsweiseBeendet) {
                throw new InterruptedException();
            }
            if (zwangsweiseBeendet) {
                abgeholt = true;
                return true;
            }
            return false;
        }

        @Override
        public int exitValue() {
            return 0;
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
            return !abgeholt;
        }
    }
}
