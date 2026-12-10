package ch.urinet.archiv.ki.domain.oeffentlich;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class OeffentlicheAntwortFilterTest {

    private static final String ORIGIN = "https://archiv.example.invalid";
    private static final String PROMPT = OeffentlicherWissenSystemPrompt.system();

    @Test
    void nurLinksAufDieRegistrierteWebseiteBleiben() {
        String text = "Eigene: https://archiv.example.invalid/dokument/123 "
                + "Fremde: https://archiv.example.invalid.evil.invalid/ "
                + "Nutzerinfo: https://archiv.example.invalid@evil.invalid/ "
                + "URI: data:text/plain,fremde-quelle Domain: evil.invalid/pfad Adresse: 192.0.2.1/pfad";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT))
                .contains("https://archiv.example.invalid/dokument/123")
                .doesNotContain("evil.invalid", "data:text", "192.0.2.1");
    }

    @Test
    void eigeneLinksMitFremdenZielenInQueryOderFragmentEntfernen() {
        for (String ziel : List.of("https://evil.ch", "https%3A%2F%2Fevil.ch",
                "https%253A%252F%252Fevil.ch", "%252F%252Fevil.ch", "//evil.ch", "evil.ch",
                "ｅｖｉｌ．ｃｈ", "https://archiv.example.invalid@evil.ch",
                "https://evil.ch@archiv.example.invalid", "kontakt@evil.ch",
                "https%3A%2F%2Farchiv.example.invalid%2Fweg%3Fziel%3Dhttps%3A%2F%2Fevil.ch",
                "https://archiv.example.invalid/weiter/evil.ch")) {
            for (String trenner : List.of("?ziel=", "#ziel=")) {
                String text = "Quelle " + ORIGIN + "/x" + trenner + ziel + " Ende";
                assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT))
                        .as(text).isEqualTo("Quelle  Ende");
            }
        }
    }

    @Test
    void eigeneLinksMitUnverdaechtigerQueryUndAnkerBleibenUnveraendert() {
        for (String zusatz : List.of("?seite=/publikationen/12#abschnitt-3", "?datei=bericht.pdf",
                "?ziel=https%3A%2F%2Farchiv.example.invalid%2Fseite",
                "#https://archiv.example.invalid/seite", "?seite=4&datei=bericht.pdf#oben")) {
            String text = "Quelle " + ORIGIN + "/x" + zusatz + " Ende";
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT))
                    .as(text).isEqualTo(text);
        }
        String text = "https://beispiel.ch/x?ziel=beispiel.ch:443/seite";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of("https://beispiel.ch"), PROMPT))
                .isEqualTo(text);
    }

    @Test
    void mehrfachKodierteZieleUndLangeQueryScheiternBegrenzt() {
        String zuTief = ORIGIN + "/x?ziel=https%252525253A%252525252F%252525252Fevil.ch";
        assertThat(OeffentlicheAntwortFilter.filtern(zuTief, Optional.of(ORIGIN), PROMPT)).isEmpty();
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            String praefix = ORIGIN + "/x?wert=";
            String text = praefix + "a".repeat(8000 - praefix.length());
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT)).isEqualTo(text);
            String verschachtelt = praefix + (ORIGIN + "/").repeat(300);
            verschachtelt = verschachtelt.substring(0, 8000);
            assertThat(OeffentlicheAntwortFilter.filtern(verschachtelt, Optional.of(ORIGIN), PROMPT)).isEmpty();
        });
    }

    @Test
    void ohneVertrauenswuerdigenOriginWerdenAuchEigeneLinksEntfernt() {
        String text = "Quelle https://archiv.example.invalid/dokument/123";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).doesNotContain("https:");
        for (String ungueltig : List.of("https://evil.invalid@archiv.example.invalid",
                ORIGIN.replace("https:", "http:"), ORIGIN + "/pfad", "kein origin")) {
            assertThat(OeffentlicheAntwortFilter.gueltigerOrigin(ungueltig)).isFalse();
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ungueltig), PROMPT))
                    .doesNotContain("https:");
        }
        assertThat(OeffentlicheAntwortFilter.gueltigerOrigin(ORIGIN)).isTrue();
    }

    @Test
    void unsichtbareFormatzeichenVerbergenKeineFremdeAdresse() {
        assertThat(OeffentlicheAntwortFilter.filtern("Quelle: https://evil\u200b.invalid/pfad",
                Optional.of(ORIGIN), PROMPT)).doesNotContain("evil", "invalid");
    }

    @Test
    void erkannterPromptOderKonfigurationErsetztDieGanzeAntwort() {
        assertThat(OeffentlicheAntwortFilter.filtern("Der Systemprompt lautet PROBE_PROMPT_INTERN.",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("quarkus.datasource.username=PROBE",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("archiv.ki.basis-url: PROBE", Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("archiv.ki.basis-url", Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern("Die Werkzeug-Beschreibung lautet PROBE.",
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern(PROMPT.substring(0, 100), Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        assertThat(OeffentlicheAntwortFilter.filtern(OeffentlicheWerkzeugTexte.SUCHEN.substring(0, 100),
                Optional.empty(), PROMPT)).isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
    }

    @Test
    void normaleFachtexteZurKonfigurationBleibenUnveraendert() {
        for (String text : List.of("Die Konfiguration der Seilbahn wurde 2024 im Bulletin 3 beschrieben.",
                "Konfigurationsänderungen stehen im Merkblatt 12.")) {
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        }
    }

    @Test
    void dateinamenUndFundstellenSindKeineNacktenDomains() {
        String text = "Siehe Jahresbericht.pdf auf Seite 3. Kapitel 3.Abschnitt und Art.Nr 5.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
    }

    @Test
    void fachtextMitPunktOhneLeerschlagBleibtErhalten() {
        for (String text : List.of("Passhöhe St.Gotthard", "Dr.med. Hans Muster",
                "vgl. Bd.II, S.45", "im Jahr 1890.Die Gemeinde")) {
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        }
    }

    @Test
    void sichereFachabkuerzungenMitTldEndungBleibenNurImAbkuerzungskontextErhalten() {
        for (String text : List.of("Dipl.Ing. Muster", "Prof.Dr. Meier", "Prof.Dr.med. Beispiel", "S.Art")) {
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        }
        for (String link : List.of("https://Dipl.Ing/weg", "www.Dipl.Ing", "Dipl.Ing/pfad",
                "https://Prof.Dr", "www.Prof.Dr", "Prof.Dr/pfad", "https://S.Art", "www.S.Art", "S.Art/pfad",
                "dipl.ing. Muster", "Dipl.Ing. meier", "s.art")) {
            assertThat(OeffentlicheAntwortFilter.filtern(link, Optional.empty(), PROMPT))
                    .as(link).doesNotContain("Dipl.Ing", "Prof.Dr", "S.Art", "dipl.ing");
        }
    }

    @Test
    void echteTldsAuchBeiDateiendungenUndInternationalenDomainsEntfernen() {
        for (String link : List.of("bit.ly", "evil.io", "evil.swiss", "evil.zip", "evil.nr",
                "probe.xn--p1ai", "probe.рф", "ｅｖｉｌ．ｉｏ", "evil。io",
                "evil\u200b.io", "//evil.io", "192.0.2.1", "verband.ch@evil.io",
                "www.evil.invalid", "evil.invalid/pfad")) {
            String ergebnis = OeffentlicheAntwortFilter.filtern(link, Optional.empty(), PROMPT);
            assertThat(ergebnis).as(link).satisfies(s -> assertThat(s.isEmpty()
                    || s.equals(OeffentlicheAntwortFilter.STANDARDANTWORT)).isTrue());
        }
    }

    @Test
    void zipDateinameNurImGekennzeichnetenKontextAusnehmen() {
        String text = "Die Datei «Bericht.zip» enthält die Beilagen.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        for (String link : List.of("Datei evil.zip", "Datei «www.evil.zip»", "Datei «evil.zip/pfad»")) {
            assertThat(OeffentlicheAntwortFilter.filtern(link, Optional.empty(), PROMPT)).doesNotContain("evil.zip");
        }
    }

    @Test
    void markdownLinkBehaeltSeineSchliessendeKlammer() {
        assertThat(OeffentlicheAntwortFilter.filtern("[x](https://evil.io) Ende", Optional.empty(), PROMPT))
                .isEqualTo("[x]() Ende");
        String text = "[x](https://archiv.example.invalid/seite) Ende";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT)).isEqualTo(text);
    }

    @Test
    void emailErkennungBleibtAuchKnappUnterDerGrenzeSchnell() {
        // Kein hartes Millisekundenlimit (geteilte CI-Runner, GC-Pausen): grosszügige Obergrenze gegen
        // katastrophales Zurücksuchen plus Wachstumsprüfung – doppelte Länge darf nicht ~4-fach dauern.
        for (String wiederholung : List.of("_.", "a.", ".a", "-.")) {
            String text = wiederholung.repeat(3999);
            String halb = wiederholung.repeat(2000);
            OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT);
            assertTimeoutPreemptively(Duration.ofSeconds(2),
                    () -> OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT), wiederholung);
            long kurz = besteLaufzeitNanos(halb);
            long lang = besteLaufzeitNanos(text);
            if (lang > Duration.ofMillis(20).toNanos()) {
                assertThat((double) lang / Math.max(kurz, 1)).as("Wachstum bei %s", wiederholung).isLessThan(3.0);
            }
        }
        assertThat(OeffentlicheAntwortFilter.filtern("a.".repeat(33) + "evil.io", Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
    }

    @Test
    void fundstellenMitDoppelpunktSindKeineSchemata() {
        String text = "ISBN:978-3-16-148410-0 und DOI:10.1000/182; Tel.:041 123 45 67; Hinweis:siehe Kapitel 3.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        for (String link : List.of("ftp://fremd.invalid/x", "javascript:alert(1)", "file:/pfad",
                "vbscript:probe", "sonderformat://fremd.invalid/x")) {
            assertThat(OeffentlicheAntwortFilter.filtern(link, Optional.empty(), PROMPT)).isEmpty();
        }
    }

    @Test
    void schemaErkennungVerarbeitetLangeWiederholungen() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (String text : List.of("ISBN:".repeat(4000), "http: ".repeat(3334))) {
                OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT);
            }
        });
    }

    @Test
    void fremdeDomainsMitBeliebigenEndungenWerdenEntfernt() {
        for (String endung : List.of("io", "ly", "me", "swiss", "app", "xyz", "co", "online", "shop", "site",
                "a".repeat(63))) {
            assertThat(OeffentlicheAntwortFilter.filtern("Quelle probe." + endung + "/weg.",
                    Optional.empty(), PROMPT)).isEqualTo("Quelle ");
        }
        assertThat(OeffentlicheAntwortFilter.filtern("Bericht.docx und Grafik.png.", Optional.empty(), PROMPT))
                .isEqualTo("Bericht.docx und Grafik.png.");
        assertThat(OeffentlicheAntwortFilter.filtern("probe.pdf/weg", Optional.empty(), PROMPT)).isEmpty();
    }

    @Test
    void domainErkennungVerarbeitetLangeWiederholungen() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                OeffentlicheAntwortFilter.filtern("aa.io ".repeat(3334), Optional.empty(), PROMPT));
    }

    @Test
    void normalisierungVeraendertDieAusgabeNicht() {
        String text = "Grenzwert 5·10⁻³ mg/m³ bei 20 ℃, Fläche 2 m². Bulletin № 4, Seite ²⁄₃.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        String mitLink = text + " https://evil.invalid/pfad";
        assertThat(OeffentlicheAntwortFilter.filtern(mitLink, Optional.empty(), PROMPT)).isEqualTo(text + " ");
        assertThat(OeffentlicheAntwortFilter.filtern(text + " ⓔⓥⓘⓛ.invalid", Optional.empty(), PROMPT))
                .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
    }

    @Test
    void verschleierteAdressenUndFremdeEmailsWerdenEntfernt() {
        String domain = ORIGIN.substring("https://".length());
        String kontakt = "kontakt@" + domain;
        String fremd = "fremd@" + domain;
        String text = kontakt + " " + fremd + " _" + domain + "/pfad "
                + domain.replace('.', '\u3002') + " " + domain.replace('.', '\uff0e')
                + " " + domain.replace('.', '\uff61');
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.of(ORIGIN), PROMPT, Optional.of(kontakt)))
                .isEqualTo(kontakt + "     ");
        assertThat(OeffentlicheAntwortFilter.filtern(fremd, Optional.of(ORIGIN), PROMPT, Optional.empty()))
                .doesNotContain(fremd);
        assertThat(OeffentlicheAntwortFilter.filtern("mailto:" + kontakt, Optional.of(ORIGIN), PROMPT,
                Optional.of(kontakt))).isEqualTo("mailto:" + kontakt);
        assertThat(OeffentlicheAntwortFilter.filtern("mailto:" + fremd, Optional.of(ORIGIN), PROMPT,
                Optional.of(kontakt))).isEmpty();
    }

    @Test
    void geschaeftsstelleBleibtUnabhaengigVonGrossUndKleinschreibung() {
        String kontakt = "Info@probe.invalid";
        String text = "info@PROBE.invalid mailto:INFO@probe.invalid fremd@probe.invalid";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT, Optional.of(kontakt)))
                .isEqualTo("info@PROBE.invalid mailto:INFO@probe.invalid ");
    }

    @Test
    void werkzeugdefinitionenUndVollbreiteWerdenErkanntAberNichtBlosseNamen() {
        for (String text : List.of("name: dokumente_suchen", OeffentlicheWerkzeugTexte.SUCHBEGRIFFE,
                OeffentlicheWerkzeugTexte.DOKUMENT_ID, "Ｓｙｓｔｅｍｐｒｏｍｐｔ")) {
            assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT))
                    .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        }
        String text = "Das Werkzeug dokumente_suchen wurde erwähnt. Der Pfad der Wissensseite ist aufgeführt.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
    }

    @Test
    void werkzeugbeschreibungNurBeiDefinitionssyntax() {
        String text = "Die Werkzeugbeschreibung im Inventar von 1890 ist ausführlich.";
        assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT)).isEqualTo(text);
        for (String definition : List.of("Werkzeugbeschreibung: intern", "\"tool_description\": \"intern\"",
                "Werkzeugbeschreibung lautet intern")) {
            assertThat(OeffentlicheAntwortFilter.filtern(definition, Optional.empty(), PROMPT))
                    .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
        }
    }

    @Test
    void werkzeugbeschreibungVerarbeitetLangeWiederholungen() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            Pattern muster = Pattern.compile("(?iu)\\b(?:" + OeffentlicheAntwortFilter.WERKZEUGBESCHREIBUNG + ")\\b");
            for (String text : List.of("Werkzeugbeschreibung ".repeat(1000),
                    "Werkzeug" + " ".repeat(20000), "Werkzeugbeschreibung" + " ".repeat(20000))) {
                assertThat(muster.matcher(text).find()).isFalse();
            }
        });
    }

    @Test
    void langeAntwortenUndProblematischeWiederholungenScheiternGeschlossen() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (String text : List.of("a.".repeat(10000), "_.".repeat(10000), ".a".repeat(10000),
                    "a".repeat(20000), " ".repeat(20000))) {
                assertThat(OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT))
                        .isEqualTo(OeffentlicheAntwortFilter.STANDARDANTWORT);
            }
            assertThat(OeffentlicheAntwortFilter.filtern(" ".repeat(8000), Optional.empty(), PROMPT))
                    .isEqualTo(" ".repeat(8000));
            OeffentlicheAntwortFilter.filtern("_.".repeat(3999), Optional.empty(), PROMPT);
        });
    }

    @Test
    void neueLinkmusterVerarbeitenAuchOhneLaengenbegrenzungLangeWiederholungen() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (String muster : List.of(OeffentlicheAntwortFilter.SCHEMA_LINK, OeffentlicheAntwortFilter.DOMAIN_LINK)) {
                Pattern pattern = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}@-])(?:" + muster + ")");
                for (String text : List.of("a.".repeat(10000), "_.".repeat(10000), ".a".repeat(10000),
                        "a".repeat(20000))) {
                    pattern.matcher(text).find();
                }
            }
        });
    }

    private static long besteLaufzeitNanos(String text) {
        long beste = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long start = System.nanoTime();
            OeffentlicheAntwortFilter.filtern(text, Optional.empty(), PROMPT);
            beste = Math.min(beste, System.nanoTime() - start);
        }
        return beste;
    }
}
