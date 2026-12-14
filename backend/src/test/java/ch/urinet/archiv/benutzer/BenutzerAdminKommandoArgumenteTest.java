package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.adapter.in.kommando.BenutzerAbgleichenKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.BenutzerMandantSperrenKommando;
import ch.urinet.archiv.benutzer.adapter.in.kommando.VerwaltungVorgangKommando;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BenutzerAdminKommandoArgumenteTest {

    @Test
    void abgleichenAkzeptiertPrueflaufUndJsonOhneDoppelteOptionen() {
        assertThat(BenutzerAbgleichenKommando.lesen(
                List.of("abgleichen", "urinet", "--pruefen", "--json"))).isPresent();
        assertThat(BenutzerAbgleichenKommando.lesen(
                List.of("abgleichen", "urinet", "--pruefen", "--pruefen"))).isEmpty();
        assertThat(BenutzerAbgleichenKommando.lesen(
                List.of("abgleichen", "urinet", "--falsch"))).isEmpty();
        assertThat(BenutzerAbgleichenKommando.lesen(
                List.of("abgleichen", "Ungueltig"))).isEmpty();
    }

    @Test
    void mandatensperreAkzeptiertNurOptionJson() {
        assertThat(BenutzerMandantSperrenKommando.lesen(
                List.of("benutzer-sperren", "vhf-gsk", "--json"))).isPresent();
        assertThat(BenutzerMandantSperrenKommando.lesen(
                List.of("benutzer-sperren", "vhf-gsk", "--json", "--json"))).isEmpty();
        assertThat(BenutzerMandantSperrenKommando.lesen(
                List.of("benutzer-sperren", "vhf-gsk", "--ausfuehren"))).isEmpty();
    }

    @Test
    void vorgangskommandoAkzeptiertNurVollstaendigeSichereArgumente() {
        assertThat(VerwaltungVorgangKommando.lesen(
                List.of("vorgang", "pruefen", "--mandant", "urinet"))).isPresent();
        assertThat(VerwaltungVorgangKommando.lesen(List.of("vorgang", "klaeren",
                "--mandant", "urinet", "--vorgang-id", "08b1d49a-e60c-4c98-9eb3-6cd1a337c1b2",
                "--entscheid", "verworfen", "--grund", "KORREKTUR"))).isPresent();
        assertThat(VerwaltungVorgangKommando.lesen(List.of("vorgang", "klaeren",
                "--mandant", "urinet", "--vorgang-id", "08b1d49a-e60c-4c98-9eb3-6cd1a337c1b2",
                "--entscheid", "verworfen", "--grund", "Freitext mit Personendaten"))).isEmpty();
        assertThat(VerwaltungVorgangKommando.lesen(
                List.of("vorgang", "pruefen", "--mandant", "urinet", "--mandant", "vhf-gsk"))).isEmpty();
    }
}
