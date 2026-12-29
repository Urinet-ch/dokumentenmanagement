import tempfile
import unittest
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

from tools import pruefe_betriebsdoku as pruefung


class BetriebsdokuTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.schreiben("docs/anleitung-verwaltung.md", "")
        self.schreiben("docs/alarme.md", "")
        self.schreiben(pruefung.VERGLEICH[0], "ARCHIV_VORHANDEN\n")
        self.schreiben(pruefung.VERGLEICH[1], "KEYCLOAK_VORHANDEN\n")

    def schreiben(self, name, text):
        datei = self.root / name
        datei.parent.mkdir(parents=True, exist_ok=True)
        datei.write_text(text, encoding="utf-8")

    def test_links_pfade_kommandos_und_hinweise(self):
        self.schreiben("docs/betrieb/start.md", (
            "[Vorhanden](../ziel.md) [Fehlt](../fehlt.md) [Titel](<../mit leerzeichen.md>)\n"
            "[Referenz]: ../nicht-da.md\n"
            "`tools/fehlt.py` und `archiv mandant falsch`\n"
            "`archiv mandant pruefen` `ARCHIV_VORHANDEN` `KEYCLOAK_VORHANDEN`\n"
            "`INFOMANIAK_UNBEKANNT`\n"
            "`../fehlt-auch.md`\n"
            "[Klammer](../fehlt(noch).md)\n"
            "`archiv verwaltung vorgang erfunden`\n"
        ))
        self.schreiben("docs/ziel.md", "# Ziel\n")
        self.schreiben("docs/mit leerzeichen.md", "# Ziel\n")
        with patch.object(pruefung, "kommandos", return_value={
            ("mandant", "pruefen"), ("verwaltung", "vorgang"), ("verwaltung", "vorgang", "pruefen")
        }):
            fehler, hinweise = pruefung.pruefen(self.root)
        self.assertEqual([1, 2, 3, 3, 6, 7, 8], [zeile for _, zeile, _ in fehler])
        self.assertTrue(any("archiv mandant falsch" in meldung for _, _, meldung in fehler))
        self.assertEqual([(5, True)], [(zeile, "INFOMANIAK_UNBEKANNT" in meldung)
                                     for _, zeile, meldung in hinweise])

    def test_kommandos_kommen_aus_registrierung_und_aufrufhilfe(self):
        self.schreiben(pruefung.MAIN, """
            import ch.urinet.archiv.TestKommando;
            import ch.urinet.archiv.UnbenutztKommando;
            static Optional<String> aufrufPruefen(String... argumente) {
                return switch (liste.getFirst()) {
                    case "mandant" -> TestKommando.lesen(rest);
                    case "datenbank" -> rest.equals(List.of("migrieren"));
                    default -> null;
                };
            }
            static int mailPasswortVorabLesen(InputStream ein) {
        """)
        self.schreiben(pruefung.JAVA / "ch/urinet/archiv/TestKommando.java",
                       'public static final String AUFRUF = "archiv mandant anlegen | "\n'
                       '    + "abbauen <code>";')
        self.schreiben(pruefung.JAVA / "ch/urinet/archiv/UnbenutztKommando.java",
                       'public static final String AUFRUF = "archiv mandant erfunden";')
        self.assertEqual({("datenbank", "migrieren"), ("mandant", "anlegen"), ("mandant", "abbauen")},
                         pruefung.kommandos(self.root))

    def test_echter_kommandokatalog_und_dokumente(self):
        kommandos = pruefung.kommandos(pruefung.REPO)
        self.assertTrue({("mandant", "pruefen"), ("datenbank", "migrieren"),
                         ("manifest", "pruefen"), ("manifest", "wiederherstellen"),
                         ("alarm", "testen"), ("sicherung", "sperren-pruefen"),
                         ("sicherung", "prueflauf"),
                         ("verwaltung", "vorgang"), ("verwaltung", "vorgang", "klaeren"),
                         ("sicherung", "wiederherstellen")}.issubset(kommandos))
        self.assertTrue({
            "docs/wiederherstellung.md", "docs/notfall/notfallunterlagen.md", "docs/alarme.md",
            "docs/manifest-schluessel.md", "docs/geheimnisse-rotieren.md",
        }.issubset(pruefung.dokumente(pruefung.REPO)))
        self.assertEqual([], pruefung.alarmnamen(pruefung.REPO))
        self.assertNotIn(("mandant", "erfunden"), kommandos)
        fehler, _ = pruefung.pruefen()
        self.assertEqual([], fehler)

    def test_hinweise_sind_keine_fehler(self):
        ausgabe = StringIO()
        with patch.object(pruefung, "pruefen", return_value=([], [
            ("docs/alarme.md", 3, "Hinweis: Beispiel")
        ])), redirect_stdout(ausgabe):
            self.assertEqual(0, pruefung.main())
        self.assertIn("docs/alarme.md:3 | Hinweis: Beispiel", ausgabe.getvalue())

    def test_alarmpruefung_meldet_fehlende_implementierung(self):
        self.schreiben("docs/alarme.md", "## Alarmmeldungen\n")
        fehler = pruefung.alarmnamen(self.root)
        self.assertTrue(fehler)
        self.assertTrue(all("Alarm-Quelltext fehlt:" in fehlertext for fehlertext in fehler))

    def test_alarmpruefung_meldet_fehlenden_betreff_genau_einmal_und_geaenderten_suffix(self):
        self.schreiben("docs/alarme.md", """\
## Alarmmeldungen

| Alarm |
| --- |
| `Dokument <id> hängt in <STATUS>` |
""")
        self.schreiben(pruefung.MAIL / "MailInhaberBenachrichtigung.java", """
            class MailInhaberBenachrichtigung {
                static String betreff(MandantCode mandant, Befund befund) {
                    return switch (befund) {
                        case DOKUMENT -> "UriNet Archiv: Dokument " + befund.gegenstand()
                                + " hängt bei " + befund.status();
                        case NEU -> "UriNet Archiv: Neuer Alarm";
                    };
                }
            }
        """)

        fehler = pruefung.alarmnamen(self.root)

        self.assertIn("Alarm in docs/alarme.md fehlt: Dokument <> hängt bei <>.", fehler)
        self.assertIn("Alarm in docs/alarme.md fehlt: Neuer Alarm.", fehler)
        self.assertIn("Alarm ohne Code-Betreff in docs/alarme.md: Dokument <> hängt in <>.", fehler)
        self.assertEqual(1, fehler.count("Alarm in docs/alarme.md fehlt: Neuer Alarm."))

    def test_alarmpruefung_erkennt_betreffmethode_mit_neuem_namen(self):
        self.schreiben("docs/alarme.md", """\
## Alarmmeldungen

| Alarm |
| --- |
""")
        self.schreiben(pruefung.MAIL / "NeuerAusloeser.java", """
            class NeuerAusloeser {
                private static String meldungsBetreff() {
                    return "UriNet Archiv: Neuer Auslöser";
                }
            }
        """)

        self.assertEqual(
            ["Alarm in docs/alarme.md fehlt: Neuer Auslöser."],
            pruefung.alarmnamen(self.root),
        )


if __name__ == "__main__":
    unittest.main()
