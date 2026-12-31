package ch.urinet.archiv.ki.domain.chat;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Spec 02, Req 3.6 (Aufgabe 7.1c): fehlende Nummern einer Folge nach dem Belegnummer-Muster. */
class NummernfolgeTest {

    private static final Pattern MUSTER = Pattern.compile("^(?<jahr>\\d{4})-(?<nr>\\d{3})$");

    @Test
    void fehlendeNummernZwischenUndAbEins() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(MUSTER, 2026,
                List.of("2026-002", "2026-003", "2026-006", "2026-004"), 100);
        assertThat(e.fehlend()).containsExactly("2026-001", "2026-005");
        assertThat(e.fehlendGesamt()).isEqualTo(2);
        assertThat(e.vorhanden()).isEqualTo(4);
        assertThat(e.hoechste()).isEqualTo("2026-006");
    }

    @Test
    void lueckenloseFolgeHatKeineLuecke() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(MUSTER, 2026, List.of("2026-001", "2026-002"), 100);
        assertThat(e.fehlend()).isEmpty();
        assertThat(e.fehlendGesamt()).isZero();
    }

    @Test
    void altbestandAusserhalbDesMustersUndAndereJahreWerdenIgnoriert() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(MUSTER, 2026,
                List.of("R0001", "2026-1", "2026-0003", "A-2026-004", "2025-009", "2026-001", "2026-003", "", " 2026-005"),
                100);
        assertThat(e.vorhanden()).isEqualTo(2);
        assertThat(e.fehlend()).containsExactly("2026-002");
        assertThat(e.hoechste()).isEqualTo("2026-003");
    }

    @Test
    void ohneBelegnummernKeineReihe() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(MUSTER, 2026, List.of("R0001", "2025-001"), 100);
        assertThat(e.vorhanden()).isZero();
        assertThat(e.hoechste()).isNull();
        assertThat(e.fehlend()).isEmpty();
        assertThat(e.fehlendGesamt()).isZero();
    }

    @Test
    void musterOhneJahrZaehltAlleUndFormatBleibtErhalten() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(Pattern.compile("^RG/(?<nr>\\d{2})/X$"), 2026,
                List.of("RG/01/X", "RG/04/X"), 100);
        assertThat(e.fehlend()).containsExactly("RG/02/X", "RG/03/X");
    }

    @Test
    void kleinsteNummerBeachtetMusterUndJahr() {
        Nummernfolge.Frist frist = Nummernfolge.Frist.cpu(Duration.ofMillis(50));
        assertThat(Nummernfolge.kleinste(Pattern.compile("^F(?<nr>\\d{4})$"), null,
                List.of("F0012", "F0010", "X0001", "F00001"), frist)).hasValue(10);
        assertThat(Nummernfolge.kleinste(Pattern.compile("^O-(?<jahr>\\d{4})-(?<nr>\\d{3})$"), 2027,
                List.of("O-2026-001", "O-2027-004"), frist)).hasValue(4);
        assertThat(Nummernfolge.kleinste(Pattern.compile("^F(?<nr>\\d{4})$"), null, List.of("X1"), frist)).isEmpty();
    }

    @Test
    void ohneKonfiguriertenStartBleibtDieFolgeAbEinsUnveraendert() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(Pattern.compile("^F(?<nr>\\d{4})$"), null,
                List.of("F0010", "F0012"), 100);

        assertThat(e.fehlend()).contains("F0001", "F0009", "F0011").hasSize(10);
    }

    @Test
    void ziffernbreiteRichtetSichNachDerKleinstenNummer() {
        Pattern variabel = Pattern.compile("^(?<jahr>\\d{4})-(?<nr>\\d{1,3})$");
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(variabel, 2026,
                List.of("2026-02", "2026-100"), 3);

        assertThat(e.fehlend()).containsExactly("2026-01", "2026-03", "2026-04");
    }

    @Test
    void listeIstBegrenztUndGesamtzahlStimmt() {
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(MUSTER, 2026, List.of("2026-999"), 5);
        assertThat(e.fehlend()).hasSize(5).startsWith("2026-001", "2026-002");
        assertThat(e.fehlendGesamt()).isEqualTo(998);
    }

    @Test
    void ueberlangeZiffernUndBelegnummernGeltenAlsAusserhalbDesMusters() {
        Pattern weit = Pattern.compile("^(?<nr>\\d+)$");
        Nummernfolge.Ergebnis e = Nummernfolge.pruefen(weit, null, List.of("1", "3", "9999999999", "9".repeat(80)), 10);
        assertThat(e.vorhanden()).isEqualTo(2);
        assertThat(e.fehlend()).containsExactly("2");
    }

    @Test
    void rueckfallreichesMusterWirdAnDerZeitgrenzeAbgebrochen() {
        AtomicLong uhr = new AtomicLong();
        Pattern rueckfallreich = Pattern.compile("^(?<nr>(a+)+)b$");

        assertThatThrownBy(() -> Nummernfolge.pruefen(rueckfallreich, null, List.of("a".repeat(63) + "c"),
                1, 100, new Nummernfolge.Frist(Duration.ofNanos(1), uhr::getAndIncrement)))
                .isInstanceOf(Nummernfolge.ZeitgrenzeUeberschritten.class);
    }

    @Test
    void zuVieleBelegnummernWerdenVorDerMusterpruefungAbgelehnt() {
        assertThatThrownBy(() -> Nummernfolge.pruefen(MUSTER, 2026,
                java.util.Collections.nCopies(Nummernfolge.BELEGNUMMERN_MAX + 1, "2026-001"), 100))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
