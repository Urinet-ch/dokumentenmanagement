package ch.urinet.archiv.benutzer;

import ch.urinet.archiv.benutzer.adapter.in.kommando.VerwaltungVorgangKommando;
import ch.urinet.archiv.benutzer.application.VerwaltungsvorgangKlaerung;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class VerwaltungVorgangKommandoTest {

    @Test
    void ungueltigeAufrufeBrechenVorZugriffMitExitZweiAb() {
        var kommando = new VerwaltungVorgangKommando(null);
        for (var args : List.of(
                List.<String>of(), List.of("vorgang"), List.of("vorgang", "unbekannt"),
                List.of("vorgang", "pruefen"), List.of("vorgang", "pruefen", "--mandant", ""),
                List.of("vorgang", "pruefen", "--mandant", "urinet", "--json"),
                List.of("vorgang", "pruefen", "--mandant", "urinet", "--falsch", "x"),
                List.of("vorgang", "klaeren", "--mandant", "urinet", "--vorgang-id", "1-1-1-1-1",
                        "--entscheid", "verworfen", "--grund", "KORREKTUR"),
                List.of("vorgang", "klaeren", "--mandant", "urinet", "--vorgang-id",
                        "08b1d49a-e60c-4c98-9eb3-6cd1a337c1b2", "--entscheid", "falsch", "--grund", "KORREKTUR"))) {
            var aus = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            assertThat(kommando.ausfuehren(args, new PrintStream(aus), new PrintStream(fehler)))
                    .as(args.toString()).isEqualTo(2);
            assertThat(aus.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(fehler.toString(StandardCharsets.UTF_8)).contains(VerwaltungVorgangKommando.AUFRUF);
        }
    }

    @Test
    void pruefenGibtNurGewaehltenMandantenInGelieferterReihenfolgeAus() {
        UUID erste = UUID.randomUUID();
        UUID zweite = UUID.randomUUID();
        var klaerung = new VerwaltungsvorgangKlaerung(null, null) {
            @Override
            public List<Vorgang> offeneLesen(MandantCode mandant) {
                if (!mandant.wert().equals("vhf-gsk")) {
                    return List.of();
                }
                return List.of(new Vorgang(erste, "UNKLAR", Optional.empty(), Optional.empty(), Optional.empty(),
                                false, Instant.now().plusSeconds(60)),
                        new Vorgang(zweite, "ANGEFRAGT", Optional.empty(), Optional.empty(), Optional.empty(),
                                false, Instant.now().plusSeconds(60)));
            }
        };
        var kommando = new VerwaltungVorgangKommando(klaerung);
        var aus = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        assertThat(kommando.ausfuehren(List.of("vorgang", "pruefen", "--mandant", "vhf-gsk"),
                new PrintStream(aus), new PrintStream(fehler))).isZero();
        assertThat(aus.toString(StandardCharsets.UTF_8))
                .contains("Mandant vhf-gsk: 2 offene", "art=UNBEKANNT ziel=UNBEKANNT rolle=UNBEKANNT alter=0m")
                .containsSubsequence(erste.toString(), zweite.toString());
        assertThat(fehler.toString(StandardCharsets.UTF_8)).isEmpty();
        aus.reset();
        assertThat(kommando.ausfuehren(List.of("vorgang", "pruefen", "--mandant", "urinet"),
                new PrintStream(aus), new PrintStream(fehler))).isZero();
        assertThat(aus.toString(StandardCharsets.UTF_8)).contains("Mandant urinet: 0 offene")
                .doesNotContain(erste.toString(), zweite.toString());
    }

    @Test
    void fehlercodeUndTechnischerFehlerBestimmenDenExitCode() {
        for (var fall : List.of(new FachFehler(Fehlercode.STATUS_KONFLIKT),
                new FachFehler(Fehlercode.IDENTITAETSDIENST_NICHT_ERREICHBAR),
                new IllegalStateException("interne Einzelheiten"))) {
            var klaerung = new VerwaltungsvorgangKlaerung(null, null) {
                @Override
                public List<Vorgang> offeneLesen(MandantCode mandant) {
                    throw fall;
                }
            };
            var aus = new ByteArrayOutputStream();
            var fehler = new ByteArrayOutputStream();
            int exit = new VerwaltungVorgangKommando(klaerung).ausfuehren(
                    List.of("vorgang", "pruefen", "--mandant", "urinet"),
                    new PrintStream(aus), new PrintStream(fehler));
            assertThat(exit).isEqualTo(fall instanceof FachFehler fach && fach.code() == Fehlercode.STATUS_KONFLIKT
                    ? 1 : 3);
            assertThat(aus.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(fehler.toString(StandardCharsets.UTF_8)).doesNotContain("interne Einzelheiten").isNotBlank();
        }
    }
}
