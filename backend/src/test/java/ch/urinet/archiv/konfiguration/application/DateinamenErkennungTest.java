package ch.urinet.archiv.konfiguration.application;

import ch.urinet.archiv.gemeinsam.domain.RegexZeitgrenze;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertTimeout;

class DateinamenErkennungTest {

    @Test
    void erstePassendeRegelErkenntFelderOhneGrossKleinschreibungUndNormalisiertPartner() {
        var art = new Konfiguration.Art("AUSGANGSRECHNUNG", "Rechnung", null, List.of("finanz"), List.of("titel"),
                Konfiguration.OHNE_ZUSATZ, "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, true,
                false, List.of(), null, null, true, List.of(), null, 0);
        var regel1 = new Konfiguration.DateinamenRegel(1, "^kein-treffer$", art.code(),
                Map.of("belegnummer", "nr"));
        var regel2 = new Konfiguration.DateinamenRegel(2,
                "^gen-(?<nr>\\d{4}-\\d{3})_(?<partner>.+)\\.pdf$", art.code(),
                Map.of("belegnummer", "nr", "partner", "partner"));
        Konfiguration konfiguration = new Konfiguration(1,
                new Konfiguration.Einstellungen("12-31", new Konfiguration.Kennungen(null, List.of())),
                List.of(art), List.of(), List.of(), Konfiguration.KiTexte.LEER, List.of(regel1, regel2));
        DateinamenErkennung erkennung = new DateinamenErkennung(() -> konfiguration, Duration.ofMillis(100));

        var treffer = erkennung.erkennen("GEN-2026-003_Muster_Büro-AG.PDF");

        assertThat(treffer).isPresent();
        assertThat(treffer.orElseThrow().regelNr()).isEqualTo(2);
        assertThat(treffer.orElseThrow().felder()).containsExactlyInAnyOrderEntriesOf(
                Map.of("belegnummer", "2026-003", "partner", "Muster Büro AG"));
        assertThat(treffer.orElseThrow().alsMap()).containsEntry("herkunft", "DATEINAME");
    }

    @Test
    void keinePassendeRegelIstKeinTreffer() {
        DateinamenErkennung erkennung = new DateinamenErkennung(
                () -> new Konfiguration(1,
                        new Konfiguration.Einstellungen("12-31", new Konfiguration.Kennungen(null, List.of())),
                        List.of()), Duration.ofMillis(100));

        assertThat(erkennung.erkennen("synthetisch.pdf")).isEmpty();
    }

    @Test
    void leereDateinamenLesenKeineKonfiguration() {
        DateinamenErkennung erkennung = new DateinamenErkennung(() -> {
            throw new AssertionError("Die Konfiguration darf bei leerem Dateinamen nicht gelesen werden");
        }, Duration.ofMillis(100));

        assertAll(
                () -> assertThat(erkennung.erkennen(null)).isEmpty(),
                () -> assertThat(erkennung.erkennen("")).isEmpty(),
                () -> assertThat(erkennung.erkennen(" \t\n")).isEmpty());
    }

    @Test
    void ueberspringtInaktiveArtUngueltigesMusterUndFehlendeGruppe() {
        var inaktiv = art("INAKTIV", false);
        var aktiv = art("AKTIV", true);
        var konfiguration = konfiguration(List.of(inaktiv, aktiv), List.of(
                new Konfiguration.DateinamenRegel(1, "^(?<nr>.+)$", inaktiv.code(), Map.of("belegnummer", "nr")),
                new Konfiguration.DateinamenRegel(2, "(", aktiv.code(), Map.of("belegnummer", "nr")),
                new Konfiguration.DateinamenRegel(3, "^(?<x>.+)$", aktiv.code(), Map.of("belegnummer", "nr")),
                new Konfiguration.DateinamenRegel(4, "^(?<nr>.+)$", aktiv.code(), Map.of("belegnummer", "nr"))));

        var treffer = new DateinamenErkennung(() -> konfiguration, Duration.ofMillis(100)).erkennen("synthetisch");
        assertThat(treffer).isPresent();
        assertThat(treffer.orElseThrow().regelNr()).isEqualTo(4);
    }

    @Test
    void kompiliertesMusterIstAuchBeiGleicherVersionsnummerKonfigurationsabhaengig() {
        var aktiv = art("AKTIV", true);
        var aktuell = new AtomicReference<>(konfiguration(List.of(aktiv), List.of(
                new Konfiguration.DateinamenRegel(1, "^(?<nr>erste)$", aktiv.code(), Map.of("belegnummer", "nr")))));
        var erkennung = new DateinamenErkennung(aktuell::get, Duration.ofMillis(100));

        assertThat(erkennung.erkennen("erste")).isPresent();

        aktuell.set(konfiguration(List.of(aktiv), List.of(
                new Konfiguration.DateinamenRegel(1, "^(?<nr>zweite)$", aktiv.code(), Map.of("belegnummer", "nr")))));

        assertThat(erkennung.erkennen("zweite")).isPresent();
    }

    @Test
    void cacheVerwendetRegelStattVersionUndBleibtBegrenzt() {
        var aktiv = art("AKTIV", true);
        var regel = new Konfiguration.DateinamenRegel(1, "^(?<nr>probe)$", aktiv.code(), Map.of("belegnummer", "nr"));
        var aktuell = new AtomicReference<>(konfiguration(List.of(aktiv), List.of(regel)));
        var erkennung = new DateinamenErkennung(aktuell::get, Duration.ofMillis(100));
        assertThat(erkennung.erkennen("probe")).isPresent();
        aktuell.set(new Konfiguration(2, aktuell.get().einstellungen(), List.of(aktiv), List.of(), List.of(),
                Konfiguration.KiTexte.LEER, List.of(regel)));
        assertThat(erkennung.erkennen("probe")).isPresent();
        assertThat(erkennung.cacheGroesse()).isEqualTo(1);

        for (int i = 0; i < 1000; i++) {
            var neueRegel = new Konfiguration.DateinamenRegel(1, "^(?<nr>probe" + i + ")$", aktiv.code(),
                    Map.of("belegnummer", "nr"));
            aktuell.set(konfiguration(List.of(aktiv), List.of(neueRegel)));
            assertThat(erkennung.erkennen("probe" + i)).isPresent();
            assertThat(erkennung.cacheGroesse()).isLessThanOrEqualTo(1000);
        }
        assertThat(erkennung.cacheGroesse()).isEqualTo(1);
        aktuell.set(konfiguration(List.of(aktiv), List.of(regel)));
        assertThat(erkennung.erkennen("probe")).isPresent();
    }

    @Test
    void validiertLohnperiodeUndNormalisiertPersonWiePartner() {
        var lohn = art("LOHNABRECHNUNG", true);
        var regel = new Konfiguration.DateinamenRegel(3,
                "^UriNet_Lohnabrechnung_(?<periode>\\d{4}-(?:0[1-9]|1[0-2]))_(?<person>.+)\\.pdf$",
                lohn.code(), Map.of("periode", "periode", "person", "person"));
        var erkennung = new DateinamenErkennung(
                () -> konfiguration(List.of(lohn), List.of(regel)), Duration.ofMillis(100));

        var treffer = erkennung.erkennen("UriNet_Lohnabrechnung_2026-03_Probe_Person.pdf");

        assertThat(treffer).isPresent();
        assertThat(treffer.orElseThrow().felder())
                .containsExactlyInAnyOrderEntriesOf(Map.of("periode", "2026-03", "person", "Probe Person"));
        assertThat(erkennung.erkennen("UriNet_Lohnabrechnung_2026-13_Probe_Person.pdf")).isEmpty();
    }

    @Test
    void ueberspringtRegelNachZeitgrenzeUndPrueftNaechste() {
        var aktiv = art("AKTIV", true);
        String text = "a".repeat(5000) + "!";
        Duration grenze = Duration.ofMillis(20);
        String langsam = "^(a+)+$";
        assertThat(RegexZeitgrenze.pruefen(Pattern.compile(langsam), text, grenze, List.of()).abgebrochen()).isTrue();
        var konfiguration = konfiguration(List.of(aktiv), List.of(
                new Konfiguration.DateinamenRegel(1, langsam, aktiv.code(), Map.of("belegnummer", "nr")),
                new Konfiguration.DateinamenRegel(2, "^(?<nr>a+!)$", aktiv.code(), Map.of("belegnummer", "nr"))));
        var erkennung = new DateinamenErkennung(() -> konfiguration, grenze);

        assertTimeout(Duration.ofSeconds(2), () ->
                assertThat(erkennung.erkennen(text)).get().extracting(DateinamenTreffer::regelNr).isEqualTo(2));
    }

    private static Konfiguration.Art art(String code, boolean aktiv) {
        return new Konfiguration.Art(code, code, null, List.of("finanz"), List.of("titel"),
                Konfiguration.OHNE_ZUSATZ, "NORMAL", new Konfiguration.Aufbewahrung(null, null), false, aktiv,
                false, List.of(), null, null, true, List.of(), null, 0);
    }

    private static Konfiguration konfiguration(List<Konfiguration.Art> arten, List<Konfiguration.DateinamenRegel> regeln) {
        return new Konfiguration(1, new Konfiguration.Einstellungen("12-31", new Konfiguration.Kennungen(null, List.of())),
                arten, List.of(), List.of(), Konfiguration.KiTexte.LEER, regeln);
    }
}
