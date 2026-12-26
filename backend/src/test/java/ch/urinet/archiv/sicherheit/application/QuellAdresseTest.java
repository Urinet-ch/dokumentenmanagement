package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.gemeinsam.domain.ZuVieleAnfragen;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Quelladresse der Anfrage (Spec 01, Req 16.28, Teilnachweis; OWASP API4, F2). */
class QuellAdresseTest {

    private final QuellAdresse proxyNetz = new QuellAdresse(List.of("172.16.0.0/12", "::1/128"));

    @Test
    void headerVomVertrauenswuerdigenProxyGilt() {
        assertThat(proxyNetz.aufloesen("172.18.0.5", "203.0.113.17")).contains("203.0.113.17");
        assertThat(proxyNetz.aufloesen("::1", " 2001:db8::7 ")).contains("2001:db8:0:0:0:0:0:7");
    }

    @Test
    @Tag("spec-01")
    @Tag("teilnachweis-16.28")
    @Tag("req-5.2")
    @Tag("mf-11")
    void gefaelschterHeaderEinesFremdenPeersIstWirkungslos() {
        assertThat(proxyNetz.aufloesen("198.51.100.9", "203.0.113.17")).contains("198.51.100.9");
        assertThat(proxyNetz.aufloesen("172.32.0.1", "203.0.113.17")).as("knapp ausserhalb des Netzes")
                .contains("172.32.0.1");
    }

    @Test
    void ohneNetzWirdDerHeaderNieAusgewertet() {
        QuellAdresse ohne = new QuellAdresse(List.of());

        assertThat(ohne.ohneNetze()).isTrue();
        assertThat(ohne.aufloesen("172.18.0.5", "203.0.113.17")).contains("172.18.0.5");
    }

    @Test
    void ungueltigerOderMehrfacherHeaderFaelltAufDieVerbindungZurueck() {
        for (String wert : List.of("203.0.113.17, 198.51.100.1", "kaputt", "", "999.1.1.1", "203.0.113.17\r\nX: y")) {
            assertThat(proxyNetz.aufloesen("172.18.0.5", wert)).as(wert).contains("172.18.0.5");
        }
        assertThat(proxyNetz.aufloesen("172.18.0.5", null)).contains("172.18.0.5");
    }

    @Test
    void ohneVerbindungsadresseKeineQuelle() {
        assertThat(proxyNetz.aufloesen(null, "203.0.113.17")).isEqualTo(Optional.empty());
    }

    @Test
    void nichtVertrauenswuerdigerPeerBehaeltSeinenPruefzaehler() throws Exception {
        String peer = InetAddress.getLoopbackAddress().getHostAddress();
        String gemeldet = InetAddress.getByAddress(new byte[16]).getHostAddress();
        QuellAdresse quelle = new QuellAdresse(List.of());
        ApiTokenPruefGrenzen grenzen = new ApiTokenPruefGrenzen(
                new ApiTokenPruefGrenzen.Einstellung(0.01, 1, 10),
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

        grenzen.pruefen(quelle.aufloesen(peer, gemeldet));
        assertThatThrownBy(() -> grenzen.pruefen(quelle.aufloesen(peer, peer)))
                .isInstanceOf(ZuVieleAnfragen.class);
    }

    @Test
    void absenderpruefungVerwendetVerbindungsadresse(@TempDir Path verzeichnis) throws Exception {
        String peer = InetAddress.getLoopbackAddress().getHostAddress();
        String gemeldet = InetAddress.getByAddress(new byte[16]).getHostAddress();
        Path datei = verzeichnis.resolve("absender.properties");
        Files.writeString(datei, "probe=" + gemeldet + "\n");
        WebseitenAbsenderPruefung pruefung = new WebseitenAbsenderPruefung(datei);
        pruefung.initialisieren();

        assertThat(pruefung.erlaubt("probe", new QuellAdresse(List.of()).aufloesen(peer, gemeldet))).isFalse();
        assertThat(pruefung.erlaubt("probe", Optional.of(gemeldet))).isTrue();
    }

    @Test
    void ungueltigesNetzBrichtDenStartAb() {
        assertThatThrownBy(() -> new QuellAdresse(List.of("172.16.0.0/40"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QuellAdresse(List.of("kein-netz"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QuellAdresse(List.of(""))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new QuellAdresse(List.of("172.16.0.0/12", " ")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void leereKonfigurationErgibtEineLeereNetzliste() {
        assertThat(new QuellAdresse(List.of()).ohneNetze()).isTrue();
        assertThat(new QuellAdresse(List.of()).aufloesen("172.18.0.5", "203.0.113.17"))
                .contains("172.18.0.5");
        assertThat(QuellAdresse.netzeLesen("")).isEmpty();
        assertThatThrownBy(() -> new QuellAdresse(QuellAdresse.netzeLesen("172.16.0.0/12,")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
