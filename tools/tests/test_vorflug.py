"""Tests für tools/wechsel/vorflug.sh mit einem Stub für gh (keine Netzzugriffe)."""
import os
import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SKRIPT = ROOT / "tools/wechsel/vorflug.sh"
WORKFLOW = ROOT / ".github/workflows/infomaniak-deploy.yml"


def namen(muster):
    return sorted(set(re.findall(muster, WORKFLOW.read_text(encoding="utf-8"))))


SECRETS = namen(r"secrets\.([A-Z0-9_]+)")
VARS = namen(r"vars\.([A-Z0-9_]+)")
WERTE = {
    "DEPLOY_AKTIV": "true",
    "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV": "true",
    "ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM": "urinet,fabian-aschwanden",
    "ARCHIV_SCAN_MANDANTEN": "scan-urinet=urinet,scan-fabian=fabian-aschwanden",
}
SECRET_TESTWERT = "GEHEIMER_TESTWERT_XYZ"
LISTEN_TESTWERT = "VARIABLEN_TESTWERT_XYZ"

# Betriebswerte, die nur noch als Secrets der Umgebung «produktion» gelesen werden (42.6, W1)
BETRIEBSWERTE = ("INFOMANIAK_HOST", "INFOMANIAK_KNOWN_HOSTS", "INFOMANIAK_ANDERE_APPS_HEALTH",
                 "ARCHIV_ALARM_EMPFAENGER_URINET", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE",
                 "ARCHIV_SFTP_ALLOWED_CIDRS")


class VorflugTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.compose = self.root / "compose.yml"
        self.compose.write_text("services:\n  api:\n    environment:\n      ARCHIV_STUFE: B\n", encoding="utf-8")

    def gh(self, secrets, variablen, werte, umgebungsvariablen=()):
        stub = self.root / "gh"
        zeilen = ["#!/usr/bin/env bash"]
        zeilen.append('case "$1 $2" in')
        zeilen.append("  'secret list') " + (f"printf '%s\\t{SECRET_TESTWERT}\\n' " + " ".join(f"'{s}'" for s in secrets) if secrets else ":") + " ;;")
        if umgebungsvariablen:
            zeilen.append(f"  'variable list') if [[ $* == *--env* ]]; then printf '%s\\t{LISTEN_TESTWERT}\\n' "
                          + " ".join(umgebungsvariablen) + f"; else printf '%s\\t{LISTEN_TESTWERT}\\n' " + " ".join(variablen) + "; fi ;;")
        zeilen.append("  'variable list') " + (f"printf '%s\\t{LISTEN_TESTWERT}\\n' " + " ".join(f"'{v}'" for v in variablen) if variablen else ":") + " ;;")
        zeilen.append("  'variable get') case \"$3\" in")
        for name, wert in werte.items():
            zeilen.append(f"    {name}) printf '%s' '{wert}' ;;")
        zeilen.append("    *) ;; esac ;;")
        zeilen.append("esac")
        stub.write_text("\n".join(zeilen) + "\n", encoding="utf-8")
        stub.chmod(stub.stat().st_mode | stat.S_IXUSR)
        return stub

    def laufen(self, secrets=None, variablen=None, werte=None, compose=None, umgebungsvariablen=(), workflow=None):
        stub = self.gh(SECRETS if secrets is None else secrets, VARS if variablen is None else variablen,
                       WERTE if werte is None else werte, umgebungsvariablen)
        env = dict(os.environ, VORFLUG_GH=str(stub), VORFLUG_COMPOSE=str(compose or self.compose))
        if workflow is not None:
            env["VORFLUG_WORKFLOW"] = str(workflow)
        erg = subprocess.run(["bash", str(SKRIPT)], env=env, capture_output=True, text=True)
        for zeile in erg.stdout.splitlines():
            if zeile.startswith(("OK:", "HINWEIS:", "FEHLT:")):
                self.assertRegex(zeile, r"^(OK|HINWEIS|FEHLT): .+ – \S.+$")
        for wert in set((WERTE if werte is None else werte).values()) | {SECRET_TESTWERT, LISTEN_TESTWERT}:
            if wert:
                self.assertNotIn(wert, erg.stdout + erg.stderr)
        return erg

    def test_alles_vorhanden_besteht_ohne_werte_in_der_ausgabe(self):
        erg = self.laufen()
        self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
        self.assertIn("Vorflug bestanden", erg.stdout)
        for wert in set(WERTE.values()) | {"false"}:
            self.assertNotIn(wert, erg.stdout + erg.stderr)

    def test_fehlendes_pflichtsecret_faellt_durch(self):
        erg = self.laufen(secrets=[s for s in SECRETS if s != "ARCHIV_DATA_KEY"])
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Secret ARCHIV_DATA_KEY", erg.stdout)

    def test_optionales_secret_ist_nur_hinweis(self):
        erg = self.laufen(secrets=[s for s in SECRETS if s != "ARCHIV_DATA_KEY_VORHER"])
        self.assertEqual(erg.returncode, 0, erg.stdout)
        self.assertIn("HINWEIS: Secret ARCHIV_DATA_KEY_VORHER", erg.stdout)

    def test_fehlende_pflichtvariable_faellt_durch(self):
        erg = self.laufen(variablen=[v for v in VARS if v != "DEPLOY_AKTIV"])
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Repo-Variable DEPLOY_AKTIV", erg.stdout)

    def test_schalter_nur_in_der_umgebung_faellt_durch(self):
        ohne = {name: wert for name, wert in WERTE.items() if name != "DEPLOY_AKTIV"}
        erg = self.laufen(variablen=[v for v in VARS if v != "DEPLOY_AKTIV"], werte=ohne,
                          umgebungsvariablen=["DEPLOY_AKTIV"])
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Repo-Variable DEPLOY_AKTIV", erg.stdout)
        erg = self.laufen(umgebungsvariablen=["ARCHIV_SCAN_MANDANTEN"])
        self.assertEqual(erg.returncode, 0, erg.stdout)

    def test_betriebswerte_sind_pflichtsecrets_und_keine_variablen(self):
        for name in BETRIEBSWERTE:
            with self.subTest(name=name):
                self.assertNotIn(name, VARS)
                erg = self.laufen(secrets=[s for s in SECRETS if s != name], variablen=VARS + [name])
                self.assertEqual(erg.returncode, 1)
                self.assertIn(f"FEHLT: Secret {name}", erg.stdout)

    def test_ungueltige_werte_fallen_durch(self):
        for name, wert in (("DEPLOY_AKTIV", "nein"),
                           ("ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV", "ja"),
                           ("ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM", "urinet, fabian-aschwanden"),
                           ("ARCHIV_SCAN_MANDANTEN", "scan-urinet=urinet,scan-urinet")):
            with self.subTest(name=name):
                erg = self.laufen(werte=dict(WERTE, **{name: wert}))
                self.assertEqual(erg.returncode, 1, erg.stdout)
                self.assertIn(f"FEHLT: Wert {name}", erg.stdout)
                self.assertNotIn(wert, erg.stdout)

    def test_wert_des_alarm_empfaengers_ist_nur_hinweis(self):
        erg = self.laufen()
        self.assertEqual(erg.returncode, 0, erg.stdout)
        self.assertIn("HINWEIS: Wert ARCHIV_ALARM_EMPFAENGER_URINET", erg.stdout)

    def test_compose_stufe(self):
        for inhalt, code, status in (
            ("      ARCHIV_STUFE: B\n", 0, "OK"),
            ("      ARCHIV_STUFE: A\n", 1, "FEHLT"),
            ("      ARCHIV_STUFE: A\n      ARCHIV_STUFE: B\n", 1, "FEHLT"),
            ("      ARCHIV_STUFE: UNGUELTIG_TESTWERT\n", 1, "FEHLT"),
            ("services:\n", 1, "FEHLT"),
        ):
            with self.subTest(inhalt=inhalt):
                self.compose.write_text(inhalt, encoding="utf-8")
                erg = self.laufen()
                self.assertEqual(erg.returncode, code, erg.stdout + erg.stderr)
                self.assertIn(f"{status}: Compose-Stufe – ", erg.stdout)
                self.assertNotIn("UNGUELTIG_TESTWERT", erg.stdout + erg.stderr)
                if code:
                    self.assertIn("Repo-Stand muss einheitlich auf Produktionsstufe eingestellt sein.", erg.stdout)

    def test_compose_datei_fehlt(self):
        erg = self.laufen(compose=self.root / "fehlt.yml")
        self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
        self.assertIn("FEHLT: Compose-Stufe – Compose-Datei fehlt oder ist nicht lesbar", erg.stdout)

    def test_optionale_variable_ist_nur_hinweis(self):
        erg = self.laufen(variablen=[v for v in VARS if v != "ARCHIV_SCAN_MANDANTEN"])
        self.assertEqual(erg.returncode, 0, erg.stdout)
        self.assertIn("HINWEIS: Variable ARCHIV_SCAN_MANDANTEN – nicht gesetzt", erg.stdout)

    def test_andere_fehlende_pflichtvariable_faellt_durch(self):
        workflow = self.root / "workflow.yml"
        workflow.write_text(WORKFLOW.read_text(encoding="utf-8") + "\nvars.TEST_PFLICHTVARIABLE\n", encoding="utf-8")
        erg = self.laufen(workflow=workflow)
        self.assertEqual(erg.returncode, 1, erg.stdout)
        self.assertIn("FEHLT: Variable TEST_PFLICHTVARIABLE – fehlt", erg.stdout)

    def test_nicht_lesbare_secrets_sind_aufrufentscheid_zwei(self):
        erg = self.laufen(secrets=[])
        self.assertEqual(erg.returncode, 2)

    def test_unbekannte_option(self):
        erg = subprocess.run(["bash", str(SKRIPT), "--x"], capture_output=True, text=True)
        self.assertEqual(erg.returncode, 2)


if __name__ == "__main__":
    unittest.main()
