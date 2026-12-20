package ch.urinet.archiv.sicherung.adapter.in.kommando;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherung.application.Wissenszaehler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("req-4.7")
class WissenszaehlvergleichTest {
    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode PRIVAT = new MandantCode("fabian-aschwanden");
    private static final Set<MandantCode> MANDANTEN = Set.of(URINET, PRIVAT);

    @Test
    void liestZaehlerAusDemGesichertenRealmPaket(@TempDir Path temp) throws Exception {
        Files.writeString(temp.resolve("wissenszaehler.tsv"),
                "urinet-wissenszaehler-v2\nurinet\t2\t3\t5\nfabian-aschwanden\t0\t0\t0\n",
                StandardCharsets.UTF_8);
        Path paket = temp.resolve("realm.tar");
        Process tar = new ProcessBuilder("tar", "-cf", paket.toString(), "-C", temp.toString(),
                "wissenszaehler.tsv").start();
        assertThat(tar.waitFor()).isZero();

        Wissenszaehlvergleich vergleich = new Wissenszaehlvergleich(null);
        assertThat(vergleich.soll(paket, MANDANTEN))
                .isEqualTo(Map.of(URINET, new Wissenszaehler.Anzahl(2, 3, OptionalLong.of(5)),
                        PRIVAT, new Wissenszaehler.Anzahl(0, 0, OptionalLong.of(0))));
        assertThat(Wissenszaehlvergleich.lesen(vergleich.ausTar(paket, MANDANTEN), MANDANTEN))
                .isEqualTo(vergleich.soll(paket, MANDANTEN));

        Files.writeString(temp.resolve("wissenszaehler.tsv"),
                "urinet-wissenszaehler-v1\nurinet\t2\t3\nfabian-aschwanden\t0\t0\n",
                StandardCharsets.UTF_8);
        tar = new ProcessBuilder("tar", "-cf", paket.toString(), "-C", temp.toString(),
                "wissenszaehler.tsv").start();
        assertThat(tar.waitFor()).isZero();
        assertThat(Wissenszaehlvergleich.lesen(vergleich.ausTar(paket, MANDANTEN), MANDANTEN))
                .isEqualTo(vergleich.soll(paket, MANDANTEN));
    }

    @Test
    void liestAeltereZaehlerOhneDokumentenzahlWeiter() throws Exception {
        assertThat(Wissenszaehlvergleich.lesen(
                "urinet-wissenszaehler-v1\nurinet\t2\t3\nfabian-aschwanden\t0\t0\n", MANDANTEN))
                .isEqualTo(Map.of(URINET, new Wissenszaehler.Anzahl(2, 3),
                        PRIVAT, new Wissenszaehler.Anzahl(0, 0)));
    }

    @Test
    void aeltereZaehlerVergleichenWeiterhinWissensseitenUndVersionen() {
        Wissenszaehlvergleich vergleich = new Wissenszaehlvergleich(mandant ->
                new Wissenszaehler.Anzahl(2, 3, OptionalLong.of(5)));

        assertThat(vergleich.stimmt(URINET, new Wissenszaehler.Anzahl(2, 3))).isTrue();
        assertThat(vergleich.stimmt(URINET, new Wissenszaehler.Anzahl(2, 4))).isFalse();
        assertThat(vergleich.stimmt(URINET, new Wissenszaehler.Anzahl(2, 3, OptionalLong.of(4)))).isFalse();
    }

    @Test
    void unvollstaendigeOderUngueltigeZaehlerWerdenAbgelehnt() {
        for (String inhalt : new String[] {
                "", "urinet-wissenszaehler-v1\nurinet\t2\t3\n",
                "urinet-wissenszaehler-v1\nurinet\t2\t3\nurinet\t2\t3\n",
                "urinet-wissenszaehler-v1\nurinet\t-1\t3\nfabian-aschwanden\t0\t0\n",
                "urinet-wissenszaehler-v1\nurinet\t2\t3\nfabian-aschwanden\t0\t0",
                "urinet-wissenszaehler-v2\nurinet\t2\t3\t-1\nfabian-aschwanden\t0\t0\t0\n"
        }) {
            assertThatThrownBy(() -> Wissenszaehlvergleich.lesen(inhalt, MANDANTEN))
                    .isInstanceOf(IOException.class);
        }
    }
}
