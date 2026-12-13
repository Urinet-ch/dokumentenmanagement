import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import pruefe_kennzahlen_doku as pruefung


JAVA = """
import io.micrometer.core.instrument.MeterRegistry;
class Beispiel {
  static final String ZAEHLER = "archiv.test.zaehler";
  void erfassen(MeterRegistry registry) {
    wert("archiv.test.offen", "m", "OFFEN");
    wert("archiv.test.alle", "m", null);
    Counter.builder(ZAEHLER).tag("grund", "TEST").register(registry);
    registry.timer("archiv.test.dauer", "mandant", "m").record(1);
  }
  private void wert(String name, String mandant, String status) {
    Gauge.Builder<?> gauge = Gauge.builder(name, value).tag("mandant", mandant);
    if (status != null) {
      gauge.tag("status", status);
    }
    gauge.register(registry);
  }
}
"""

MAIL_JAVA = """
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
class MailKennzahl {
  void erfassen(MeterRegistry registry, int wert) {
    Gauge.builder("mail_versand_konfiguriert", wert, Integer::doubleValue).register(registry);
  }
}
"""

TABELLE = """# Alarme
| Name | Art | Tags | Einheit | Bedeutung |
| --- | --- | --- | --- | --- |
| `archiv_test_offen` | Gauge | `mandant`, `status` | Anzahl | Offen |
| `archiv_test_alle` | Gauge | `mandant` | Anzahl | Alle |
| `archiv_test_zaehler_total` | Zähler | `grund` | Anzahl | Zähler |
| `archiv_test_dauer_seconds_count` | Timer | `mandant` | Anzahl | Aufrufe |
| `archiv_test_dauer_seconds_sum`, `archiv_test_dauer_seconds_max` | Timer | `mandant` | Sekunden | Dauer |
"""


class KennzahlenDokuTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.java = self.root / pruefung.QUELLEN / "Beispiel.java"
        self.java.parent.mkdir(parents=True)
        self.java.write_text(JAVA, encoding="utf-8")
        einheiten = patch.dict(pruefung.GAUGE_EINHEITEN, {
            "archiv.test.offen": "Anzahl", "archiv.test.alle": "Anzahl",
        })
        einheiten.start()
        self.addCleanup(einheiten.stop)
        for datei in pruefung.DOKUMENTE:
            pfad = self.root / datei
            pfad.parent.mkdir(parents=True, exist_ok=True)
            pfad.write_text(TABELLE if datei == pruefung.DOKUMENTE[0] else "# Betrieb\n", encoding="utf-8")

    def doc(self, text):
        (self.root / pruefung.DOKUMENTE[0]).write_text(text, encoding="utf-8")

    def test_aktuelle_repository_quellen(self):
        self.assertEqual([], pruefung.pruefen())

    def test_registrierung_und_bedingte_labels(self):
        self.assertEqual([], pruefung.pruefen(self.root))

    def test_mailversandkennzahl_ohne_archiv_praefix_wird_erkannt(self):
        self.java.write_text(JAVA + MAIL_JAVA, encoding="utf-8")
        self.doc(TABELLE.replace(
            "| `archiv_test_offen`", "| `mail_versand_konfiguriert` | Gauge | – | Binärwert | Mailstatus |\n"
            "| `archiv_test_offen`"
        ))
        self.assertEqual([], pruefung.pruefen(self.root))

    def test_mailanmeldung_muss_dokumentiert_sein(self):
        self.java.write_text(JAVA + MAIL_JAVA.replace(
            "mail_versand_konfiguriert", "mail_versand_anmeldung_ok"
        ), encoding="utf-8")
        self.assertTrue(any("mail_versand_anmeldung_ok: registriert" in b for b in pruefung.pruefen(self.root)))

    def test_neue_registrierung_muss_dokumentiert_sein(self):
        self.java.write_text(JAVA.replace('registry.timer(', 'registry.counter("archiv.neu"); registry.timer('),
                             encoding="utf-8")
        self.assertTrue(any("archiv_neu_total: registriert" in b for b in pruefung.pruefen(self.root)))

    def test_neue_gauge_verlangt_einheitenpruefung(self):
        self.java.write_text(JAVA.replace('wert("archiv.test.offen"', 'wert("archiv.test.neu"'),
                             encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "Einheit der neuen Gauge"):
            pruefung.pruefen(self.root)

    def test_entfernte_registrierung_wird_nicht_durch_kommentar_ersetzt(self):
        self.java.write_text(JAVA.replace('Counter.builder(ZAEHLER)', '// Counter.builder(ZAEHLER)\n    anderes'),
                             encoding="utf-8")
        self.assertTrue(any("archiv_test_zaehler_total: dokumentiert" in b for b in pruefung.pruefen(self.root)))

    def test_geaenderte_labels_und_einheiten(self):
        self.doc(TABELLE.replace("`mandant`, `status`", "`mandant`").replace(
            "Timer | `mandant` | Sekunden", "Timer | `mandant` | Anzahl"
        ))
        befunde = pruefung.pruefen(self.root)
        self.assertTrue(any("archiv_test_offen: Code" in b for b in befunde))
        self.assertTrue(any("archiv_test_dauer_seconds_sum: Code" in b for b in befunde))
        self.assertTrue(any("archiv_test_dauer_seconds_max: Code" in b for b in befunde))

    def test_falsche_referenzen_in_allen_dokumenten(self):
        for datei in pruefung.DOKUMENTE:
            pfad = self.root / datei
            with pfad.open("a", encoding="utf-8") as ausgabe:
                ausgabe.write('\n`archiv_test_offen{falsch="x"}` und `archiv_unbekannt`.\n')
        befunde = pruefung.pruefen(self.root)
        for datei in pruefung.DOKUMENTE:
            self.assertTrue(any(datei in b and "unbekanntes Label" in b for b in befunde))
            self.assertTrue(any(datei in b and "unbekannte Kennzahl" in b for b in befunde))

    def test_timer_platzhalter_erfordert_passende_reihen(self):
        pfad = self.root / pruefung.DOKUMENTE[1]
        pfad.write_text("`archiv_test_dauer_seconds_*` `archiv_fehlt_*`\n", encoding="utf-8")
        befunde = pruefung.pruefen(self.root)
        self.assertEqual(1, len(befunde))
        self.assertIn("archiv_fehlt_*", befunde[0])

    def test_unterstuetzte_registrierung_darf_nicht_unbemerkt_uebergangen_werden(self):
        self.java.write_text(JAVA.replace('.tag("grund", "TEST")', '.tag(variable, "TEST")'),
                             encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "dynamischer Labelname"):
            pruefung.pruefen(self.root)

    def test_explizite_base_unit_erfordert_manuelle_pruefung(self):
        self.java.write_text(JAVA.replace('.tag("grund", "TEST")', '.baseUnit("bytes").tag("grund", "TEST")'),
                             encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "baseUnit"):
            pruefung.pruefen(self.root)

    def test_fehlende_tabelle_ist_fehler(self):
        self.doc("# Keine Tabelle\n")
        self.assertTrue(any("Tabelle fehlt" in b or "tabelle fehlt" in b for b in pruefung.pruefen(self.root)))


if __name__ == "__main__":
    unittest.main()
