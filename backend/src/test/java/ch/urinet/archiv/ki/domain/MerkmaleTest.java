package ch.urinet.archiv.ki.domain;

import ch.urinet.archiv.gemeinsam.domain.RegexZeitgrenze;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class MerkmaleTest {

    private static final Merkmale.Frist OHNE_GRENZE = new Merkmale.Frist(Duration.ofDays(1), System::nanoTime);
    private static final List<String> MUSTER = List.of("^\\d{4}-\\d{3}$", "^O-\\d{4}-\\d{3}$");

    @Test
    void erkenntIbanMitLeerzeichenUidEmailUndMuster() {
        Merkmale m = Merkmale.erkennen("""
                Muster Bürobedarf AG, CHE-123.456.789 MWST, Info@Muster-Buero.example
                Offerte O-2026-005, zahlbar auf IBAN CH44 3199 9123 0008 8901 2
                """, Optional.empty(), null, List.of(), MUSTER, OHNE_GRENZE).merkmale();

        assertThat(m.ibans()).containsExactly("CH4431999123000889012");
        assertThat(m.uids()).containsExactly("CHE-123.456.789");
        assertThat(m.emails()).containsExactly("info@muster-buero.example");
        assertThat(m.muster()).containsExactly("^O-\\d{4}-\\d{3}$");
    }

    @Test
    void ungueltigePruefzifferIstKeineIban() {
        assertThat(Merkmale.ibanGueltig("CH4431999123000889012")).isTrue();
        assertThat(Merkmale.ibanGueltig("CH4531999123000889012")).isFalse();
        assertThat(Merkmale.erkennen("IBAN CH45 3199 9123 0008 8901 2", Optional.empty(), null, List.of(), List.of(),
                OHNE_GRENZE).merkmale().leer()).isTrue();
    }

    @Test
    void eigeneKennungenDesMandantenZaehlenNicht() {
        Merkmale m = Merkmale.erkennen("Von CHE-111.222.333, auf CH44 3199 9123 0008 8901 2",
                Optional.of("ch44 3199 9123 0008 8901 2"), "CHE-111.222.333", List.of("CH4431999123000889012"),
                List.of(), OHNE_GRENZE).merkmale();

        assertThat(m.leer()).isTrue();
    }

    @Test
    void qrIbanZaehltAuchOhneText() {
        assertThat(Merkmale.erkennen("", Optional.of("CH4431999123000889012"), null, List.of(), List.of(),
                OHNE_GRENZE).merkmale().ibans()).containsExactly("CH4431999123000889012");
    }

    @Test
    void begrenztDieErkanntenMerkmaleJeTypAufZehn() {
        String text = IntStream.rangeClosed(1, 11).mapToObj(n -> "person" + n + "@example.ch")
                .collect(java.util.stream.Collectors.joining(" "));

        assertThat(Merkmale.erkennen(text, Optional.empty(), null, List.of(), List.of(), OHNE_GRENZE)
                .merkmale().emails())
                .hasSize(Merkmale.MAX_JE_TYP)
                .containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, 10)
                        .mapToObj(n -> "person" + n + "@example.ch").toList());
    }

    @Test
    void musterUeberDerFristGiltAlsNichtZutreffendUndWirdGemeldet() {
        AtomicLong uhr = new AtomicLong();
        Merkmale.Frist frist = new Merkmale.Frist(Duration.ofMillis(1), () -> uhr.addAndGet(1_000_000));

        Merkmale.Ergebnis e = Merkmale.erkennen("Rechnung 2026-003", Optional.empty(), null, List.of(), MUSTER,
                frist);

        assertThat(e.merkmale().muster()).isEmpty();
        assertThat(e.abgebrochen()).containsExactly(1, 2);
    }

    @Test
    @org.junit.jupiter.api.Timeout(10)
    void abgebrochenesMusterBeendetDiePruefungDerWeiterenMusterNicht() {
        List<String> muster = List.of("^(.*a){20}$", "^a+!$");
        Merkmale.Frist frist = Merkmale.Frist.cpu(Duration.ofMillis(100));

        Merkmale.Ergebnis ergebnis = Merkmale.erkennen("a".repeat(28) + "!", Optional.empty(), null, List.of(),
                muster, frist);

        assertThat(ergebnis.abgebrochen()).containsExactly(1);
        assertThat(ergebnis.merkmale().muster()).containsExactly("^a+!$");
    }

    @Test
    void musterauswertungMitKleinemStackLaeuftNachAbbruchWeiter(@TempDir Path ordner) throws Exception {
        Path ausgabe = ordner.resolve("ausgabe.txt");
        Process prozess = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xss256k", "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                KleinerStack.class.getName()).redirectErrorStream(true).redirectOutput(ausgabe.toFile()).start();
        try {
            assertThat(prozess.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(prozess.exitValue()).as(Files.readString(ausgabe)).isZero();
        } finally {
            if (prozess.isAlive()) {
                prozess.destroyForcibly();
                prozess.waitFor();
            }
        }
    }

    public static final class KleinerStack {
        public static void main(String[] args) {
            String text = "a".repeat(20_000);
            String muster = "^(?<nr>(?:a|b)+)$";
            Pattern kompiliert = Pattern.compile(muster);
            boolean ueberlauf = false;
            try {
                kompiliert.matcher(text).matches();
            } catch (StackOverflowError e) {
                ueberlauf = true;
            }
            if (!ueberlauf) {
                throw new AssertionError("Muster löste keinen Stacküberlauf aus");
            }
            var frist = new Merkmale.Frist(Duration.ofSeconds(1), () -> 0);
            var auswertung = RegexZeitgrenze.pruefen(kompiliert, text, List.of("nr"), frist.uhr(), frist.ende());
            if (!auswertung.abgebrochen() || auswertung.trifft() || !auswertung.gruppen().isEmpty()) {
                throw new AssertionError("Musterauswertung nicht abgebrochen");
            }
            if (!Merkmale.musterTrifft(muster, text, frist, frist.ende()).abgebrochen()
                    || !Merkmale.musterGruppen(muster, text, List.of("nr"), frist, frist.ende()).abgebrochen()) {
                throw new AssertionError("Musterprüfung nicht abgebrochen");
            }
            var ergebnis = Merkmale.erkennen(text, Optional.empty(), null, List.of(), List.of(muster, "^a+$"), frist);
            if (!ergebnis.abgebrochen().equals(List.of(1))
                    || !ergebnis.merkmale().muster().equals(java.util.Set.of("^a+$"))) {
                throw new AssertionError("Weitere Muster nicht geprüft");
            }
        }
    }

    @Test
    void trefferZaehltGemeinsameMerkmale() {
        Merkmale a = new Merkmale(java.util.Set.of("CH4431999123000889012"), java.util.Set.of("CHE-123.456.789"),
                java.util.Set.of(), java.util.Set.of());
        Merkmale b = new Merkmale(java.util.Set.of("CH4431999123000889012"), java.util.Set.of("CHE-123.456.789"),
                java.util.Set.of("a@b.example"), java.util.Set.of());

        assertThat(a.treffer(b)).isEqualTo(2);
        assertThat(a.treffer(Merkmale.KEINE)).isZero();
    }
    @Test
    void eigeneUidZaehltAuchMitZusatzOderAndererSchreibweise() {
        Merkmale m = Merkmale.erkennen("Von CHE-111.222.333 MWST", Optional.empty(), "che 111 222 333 MWST",
                List.of(), List.of(), OHNE_GRENZE).merkmale();

        assertThat(m.uids()).isEmpty();
    }

    /** Lange Läufe ohne {@code @} dürfen den E-Mail-Ausdruck nicht quadratisch machen. */
    @Test
    @org.junit.jupiter.api.Timeout(5)
    void langerTextOhneAtLaeuftLinear() {
        String text = "a.".repeat(50_000) + " b-".repeat(50_000);

        assertThat(Merkmale.erkennen(text, Optional.empty(), null, List.of(), List.of(), OHNE_GRENZE).merkmale()
                .emails()).isEmpty();
    }

    /** Nachprüfung PR #109: die eigene UID per Muster aus {@code kennungen.uid}, auch mit weiteren Ziffern. */
    @Test
    void eigeneUidMitZusatzUndWeiterenZiffernZaehltNichtFremdeBleibt() {
        Merkmale m = Merkmale.erkennen("Von CHE-123.456.789 MWST an CHE-987.654.321", Optional.empty(),
                "CHE-123.456.789 MWST, HR 2020", List.of(), List.of(), OHNE_GRENZE).merkmale();

        assertThat(m.uids()).containsExactly("CHE-987.654.321");
    }

    @Test
    void eigeneUidOhnePraefixGiltNurMitGenauNeunZiffern() {
        String text = "CHE-123.456.789 und CHE-987.654.321";

        assertThat(Merkmale.erkennen(text, Optional.empty(), "123 456 789", List.of(), List.of(), OHNE_GRENZE)
                .merkmale().uids()).containsExactly("CHE-987.654.321");
        assertThat(Merkmale.erkennen(text, Optional.empty(), "123.456.789, HR 2020", List.of(), List.of(),
                OHNE_GRENZE).merkmale().uids()).containsExactlyInAnyOrder("CHE-123.456.789", "CHE-987.654.321");
    }

    /** Das Muster der eigenen UID hat keine Rückverfolgung: viele beinahe passende Anläufe bleiben linear. */
    @Test
    @org.junit.jupiter.api.Timeout(5)
    void langeEigeneUidLaeuftLinear() {
        String eigene = "che-12.".repeat(200_000) + "CHE 123 456 789";

        assertThat(Merkmale.erkennen("CHE-123.456.789 " + "che-1 ".repeat(200_000), Optional.empty(), eigene,
                List.of(), List.of(), OHNE_GRENZE).merkmale().uids()).isEmpty();
    }
}
