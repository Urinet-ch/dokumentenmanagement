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


def wert_ausgegeben(wert, ausgabe):
    # «ein» und «aus» stehen auch in Wörtern der festen Texte; alle anderen Werte dürfen nirgends vorkommen
    if wert not in ("ein", "aus"):
        return wert in ausgabe
    return bool(re.search(rf"(?<![A-Za-z0-9_]){re.escape(wert)}(?![A-Za-z0-9_])", ausgabe))


SECRETS = namen(r"secrets\.([A-Z0-9_]+)")
VARS = namen(r"vars\.([A-Z0-9_]+)")
PFLICHT_SECRETS = {
    "ARCHIV_ALARM_EMPFAENGER_URINET", "ARCHIV_API_TOKEN_PEPPER", "ARCHIV_DATA_KEY",
    "ARCHIV_DB_APP", "ARCHIV_DB_OWNER", "ARCHIV_DB_POSTGRES", "ARCHIV_MANIFEST_KEY",
    "ARCHIV_SFTP_ALLOWED_CIDRS", "ARCHIV_SFTP_HOSTKEY", "ARCHIV_SFTP_SCHLUESSEL",
    "ARCHIV_SMTP_PASSWORT", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE", "GOOGLE_CLIENT_ID",
    "GOOGLE_CLIENT_SECRET", "INFOMANIAK_AI_TOKEN", "INFOMANIAK_ANDERE_APPS_HEALTH",
    "INFOMANIAK_HOST", "INFOMANIAK_KNOWN_HOSTS", "INFOMANIAK_SSH_KEY", "KEYCLOAK_ADMIN",
    "KEYCLOAK_DB", "KEYCLOAK_SMTP_PASSWORT", "KEYCLOAK_VERWALTUNG_SECRET",
    "NAMENSSPERRE_SALZ", "S3_APP_ZUGANG_GEHEIMNIS", "S3_APP_ZUGANG_ID",
}
OPTIONALE_SECRETS = {"ARCHIV_DATA_KEY_VORHER", "ARCHIV_TAILNET_BEREICHE"}
PFLICHT_VARS = {"DEPLOY_AKTIV"}
OPTIONALE_VARS = {
    "ARCHIV_SCAN_MANDANTEN", "ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM",
    "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV", "ARCHIV_LANDSPERRE",
    "ARCHIV_ANMELDUNG_NUR_TAILNET", "ARCHIV_NUR_TAILNET_NOTAUS",
}
SCHALTER = (
    "ARCHIV_LANDSPERRE",
    "ARCHIV_ANMELDUNG_NUR_TAILNET",
    "ARCHIV_NUR_TAILNET_NOTAUS",
)
WERTE = {
    "DEPLOY_AKTIV": "true",
    "ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV": "true",
    "ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM": "urinet,fabian-aschwanden",
    "ARCHIV_SCAN_MANDANTEN": "scan-urinet=urinet,scan-fabian=fabian-aschwanden",
    "ARCHIV_LANDSPERRE": "",
    "ARCHIV_ANMELDUNG_NUR_TAILNET": "",
    "ARCHIV_NUR_TAILNET_NOTAUS": "",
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

    def gh(self, secrets, variablen, werte, umgebungsvariablen=(), umgebungswerte=None, fehlerhafte_werte=(),
           listenfehler=None):
        stub = self.root / "gh"
        umgebungsvariablen = sorted(set(umgebungsvariablen) | set(umgebungswerte or {}))
        zeilen = ["#!/usr/bin/env bash", '[[ $* == *"-R beispiel/repo"* ]] || exit 1']
        zeilen.append('case "$1 $2" in')
        zeilen.append("  'secret list') " + (f"printf '%s\\t{SECRET_TESTWERT}\\n' " + " ".join(f"'{s}'" for s in secrets) if secrets else ":") + " ;;")
        umgebungsliste = (f"printf '%s\\t{LISTEN_TESTWERT}\\n' " + " ".join(umgebungsvariablen)
                          if umgebungsvariablen else ":")
        repoliste = (f"printf '%s\\t{LISTEN_TESTWERT}\\n' " + " ".join(f"'{v}'" for v in variablen)
                     if variablen else ":")
        if listenfehler == "umgebung":
            umgebungsliste = "exit 1"
        elif listenfehler == "repo":
            repoliste = "exit 1"
        zeilen.append(f"  'variable list') if [[ $* == *--env* ]]; then {umgebungsliste}; else {repoliste}; fi ;;")
        zeilen.append("  'variable get') if [[ $* == *--env* ]]; then")
        zeilen.append('    [[ $4 == --env && $5 == test-umgebung ]] || exit 1')
        zeilen.append('    case "$3" in')
        for name in fehlerhafte_werte:
            zeilen.append(f"      {name}) exit 1 ;;")
        for name, wert in (umgebungswerte or {}).items():
            zeilen.append(f"      {name}) printf '%s' '{wert}' ;;")
        zeilen.append("      *) exit 1 ;; esac")
        zeilen.append('    else case "$3" in')
        for name, wert in werte.items():
            zeilen.append(f"    {name}) printf '%s' '{wert}' ;;")
        zeilen.append("    *) exit 1 ;; esac; fi ;;")
        zeilen.append("esac")
        stub.write_text("\n".join(zeilen) + "\n", encoding="utf-8")
        stub.chmod(stub.stat().st_mode | stat.S_IXUSR)
        return stub

    def laufen(self, secrets=None, variablen=None, werte=None, compose=None, umgebungsvariablen=(), workflow=None,
               umgebungswerte=None, fehlerhafte_werte=(), listenfehler=None):
        stub = self.gh(SECRETS if secrets is None else secrets, VARS if variablen is None else variablen,
                       WERTE if werte is None else werte, umgebungsvariablen, umgebungswerte, fehlerhafte_werte,
                       listenfehler)
        env = dict(os.environ, VORFLUG_GH=str(stub), VORFLUG_COMPOSE=str(compose or self.compose))
        if workflow is not None:
            env["VORFLUG_WORKFLOW"] = str(workflow)
        erg = subprocess.run(["bash", str(SKRIPT), "--umgebung", "test-umgebung", "--repo", "beispiel/repo"],
                             env=env, capture_output=True, text=True)
        for zeile in erg.stdout.splitlines():
            if zeile.startswith(("OK:", "HINWEIS:", "FEHLT:")):
                self.assertRegex(zeile, r"^(OK|HINWEIS|FEHLT): .+ – \S.+$")
        for wert in (set((WERTE if werte is None else werte).values())
                     | set((umgebungswerte or {}).values()) | {SECRET_TESTWERT, LISTEN_TESTWERT}):
            if wert:
                self.assertFalse(wert_ausgegeben(wert, erg.stdout + erg.stderr))
        return erg

    def test_alles_vorhanden_besteht_ohne_werte_in_der_ausgabe(self):
        erg = self.laufen()
        self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
        self.assertIn("Vorflug bestanden", erg.stdout)
        for wert in set(WERTE.values()) | {"false"}:
            if wert:
                self.assertFalse(wert_ausgegeben(wert, erg.stdout + erg.stderr))

    def test_jeder_workflow_name_ist_als_pflicht_oder_optional_eingeordnet(self):
        for art, gefunden, pflicht, optional in (
            ("Secret", set(SECRETS), PFLICHT_SECRETS, OPTIONALE_SECRETS),
            ("Variable", set(VARS), PFLICHT_VARS, OPTIONALE_VARS),
        ):
            with self.subTest(art=art):
                nicht_eingeordnet = gefunden - pflicht - optional
                mehrfach_eingeordnet = gefunden & pflicht & optional
                self.assertFalse(
                    nicht_eingeordnet,
                    f"Workflow-{art} nicht als Pflicht oder optional eingeordnet: "
                    f"{', '.join(sorted(nicht_eingeordnet))}",
                )
                self.assertFalse(
                    mehrfach_eingeordnet,
                    f"Workflow-{art} widersprüchlich als Pflicht und optional eingeordnet: "
                    f"{', '.join(sorted(mehrfach_eingeordnet))}",
                )

    def test_fehlendes_pflichtsecret_faellt_durch(self):
        erg = self.laufen(secrets=[s for s in SECRETS if s != "ARCHIV_DATA_KEY"])
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Secret ARCHIV_DATA_KEY", erg.stdout)

    def test_optionales_secret_ist_nur_hinweis(self):
        erg = self.laufen(secrets=[s for s in SECRETS if s != "ARCHIV_DATA_KEY_VORHER"])
        self.assertEqual(erg.returncode, 0, erg.stdout)
        self.assertIn("HINWEIS: Secret ARCHIV_DATA_KEY_VORHER", erg.stdout)
        zeile = next(z for z in erg.stdout.splitlines() if "ARCHIV_DATA_KEY_VORHER" in z)
        self.assertIn("nur bei Datenschlüssel-Rotation", zeile)

    def test_fehlende_pflichtvariable_faellt_durch(self):
        erg = self.laufen(variablen=[v for v in VARS if v != "DEPLOY_AKTIV"])
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Repo-Variable DEPLOY_AKTIV", erg.stdout)

    def test_schalter_nur_in_der_umgebung_faellt_durch(self):
        ohne = {name: wert for name, wert in WERTE.items() if name != "DEPLOY_AKTIV"}
        erg = self.laufen(variablen=[v for v in VARS if v != "DEPLOY_AKTIV"], werte=ohne,
                          umgebungswerte={"DEPLOY_AKTIV": "true"})
        self.assertEqual(erg.returncode, 1)
        self.assertIn("FEHLT: Repo-Variable DEPLOY_AKTIV", erg.stdout)
        erg = self.laufen(umgebungswerte={"ARCHIV_SCAN_MANDANTEN": "scan-test=test"})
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

    def test_ungueltiger_umgebungswert_ueberdeckt_gueltigen_repo_wert(self):
        erg = self.laufen(umgebungswerte={"ARCHIV_SCAN_MANDANTEN": "ungueltiger-testwert"})
        self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
        self.assertIn("FEHLT: Wert ARCHIV_SCAN_MANDANTEN", erg.stdout)

    def test_gueltiger_umgebungswert_ueberdeckt_ungueltigen_repo_wert(self):
        erg = self.laufen(werte=dict(WERTE, ARCHIV_SCAN_MANDANTEN="ungueltiger-testwert"),
                          umgebungswerte={"ARCHIV_SCAN_MANDANTEN": "scan-test=test"})
        self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
        self.assertIn("OK: Wert ARCHIV_SCAN_MANDANTEN", erg.stdout)

    def test_repo_wert_gilt_wenn_umgebungswert_fehlt(self):
        erg = self.laufen(werte=dict(WERTE, ARCHIV_SCAN_MANDANTEN="ungueltiger-testwert"))
        self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
        self.assertIn("FEHLT: Wert ARCHIV_SCAN_MANDANTEN", erg.stdout)

    def test_leerer_umgebungswert_ueberdeckt_repo_wert(self):
        erg = self.laufen(werte=dict(WERTE, ARCHIV_SCAN_MANDANTEN="ungueltiger-testwert"),
                          umgebungswerte={"ARCHIV_SCAN_MANDANTEN": ""})
        self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
        self.assertNotIn("FEHLT: Wert ARCHIV_SCAN_MANDANTEN", erg.stdout)

    def test_nicht_lesbarer_umgebungswert_faellt_durch(self):
        erg = self.laufen(umgebungsvariablen=["ARCHIV_SCAN_MANDANTEN"],
                          fehlerhafte_werte=["ARCHIV_SCAN_MANDANTEN"])
        self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
        self.assertIn("FEHLT: Wert ARCHIV_SCAN_MANDANTEN – nicht lesbar", erg.stdout)

    def test_nicht_lesbare_variablenlisten_brechen_ab(self):
        for ebene, meldung in (("repo", "Repo-Variablen"), ("umgebung", "Umgebungsvariablen")):
            with self.subTest(ebene=ebene):
                erg = self.laufen(listenfehler=ebene)
                self.assertEqual(erg.returncode, 2, erg.stdout + erg.stderr)
                self.assertIn(f"{meldung} nicht lesbar", erg.stderr)

    def test_deploy_aktiv_wird_nur_im_repo_gelesen(self):
        for repo_wert, umgebungswert, code in (("true", "nein", 0), ("nein", "true", 1)):
            with self.subTest(repo_wert=repo_wert):
                erg = self.laufen(werte=dict(WERTE, DEPLOY_AKTIV=repo_wert),
                                  umgebungswerte={"DEPLOY_AKTIV": umgebungswert})
                self.assertEqual(erg.returncode, code, erg.stdout + erg.stderr)
                if code:
                    self.assertIn("FEHLT: Wert DEPLOY_AKTIV", erg.stdout)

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

    def test_fehlende_schalter_sind_hinweise(self):
        for name in SCHALTER:
            with self.subTest(name=name):
                vorhandene = set(VARS) | set(SCHALTER)
                vorhandene.discard(name)
                werte = {key: value for key, value in WERTE.items() if key != name}
                erg = self.laufen(variablen=sorted(vorhandene), werte=werte)
                self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
                self.assertIn(f"HINWEIS: Variable {name} – nicht gesetzt", erg.stdout)

    def test_schalter_akzeptieren_leer_ein_und_aus(self):
        for name in SCHALTER:
            for wert in ("", "ein", "aus"):
                with self.subTest(name=name, wert=wert):
                    variablen = set(VARS) | set(SCHALTER)
                    erg = self.laufen(variablen=sorted(variablen), werte=dict(WERTE, **{name: wert}))
                    self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
                    self.assertIn(f"OK: Wert {name} – gültiger Schalter.", erg.stdout)
                    if wert:
                        self.assertFalse(wert_ausgegeben(wert, erg.stdout + erg.stderr))

    def test_ungueltige_schalterwerte_fallen_durch_ohne_wertausgabe(self):
        for name in SCHALTER:
            with self.subTest(name=name):
                invalide = "ungueltiger-testwert"
                variablen = set(VARS) | set(SCHALTER)
                erg = self.laufen(variablen=sorted(variablen), werte=dict(WERTE, **{name: invalide}))
                self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
                self.assertIn(f"FEHLT: Wert {name}", erg.stdout)
                self.assertNotIn(invalide, erg.stdout + erg.stderr)

    def test_schalter_lesen_umgebungswert_vor_repo_wert(self):
        for name in SCHALTER:
            with self.subTest(name=name):
                variablen = set(VARS) | set(SCHALTER)
                repo_wert = "aus"
                erg = self.laufen(
                    variablen=sorted(variablen),
                    werte=dict(WERTE, **{name: repo_wert}),
                    umgebungswerte={name: "ein"},
                )
                self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
                self.assertIn(f"OK: Wert {name} – gültiger Schalter.", erg.stdout)

                erg = self.laufen(
                    variablen=sorted(variablen),
                    werte=dict(WERTE, **{name: "ein"}),
                    umgebungswerte={name: "ungueltiger-testwert"},
                )
                self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
                self.assertIn(f"FEHLT: Wert {name}", erg.stdout)
                self.assertNotIn("ungueltiger-testwert", erg.stdout + erg.stderr)

    def test_tailnet_bereiche_sind_nur_mit_anmeldevariante_pflicht(self):
        secrets = [s for s in SECRETS if s != "ARCHIV_TAILNET_BEREICHE"]
        variablen = set(VARS) | set(SCHALTER)
        for wert, status in (("ein", "FEHLT"), ("aus", "HINWEIS"), ("", "HINWEIS")):
            with self.subTest(wert=wert):
                erg = self.laufen(
                    secrets=secrets,
                    variablen=sorted(variablen),
                    werte=dict(WERTE, ARCHIV_ANMELDUNG_NUR_TAILNET=wert),
                )
                self.assertEqual(erg.returncode, 1 if status == "FEHLT" else 0, erg.stdout + erg.stderr)
                self.assertIn(f"{status}: Secret ARCHIV_TAILNET_BEREICHE", erg.stdout)
                if status == "HINWEIS":
                    zeile = next(z for z in erg.stdout.splitlines() if "ARCHIV_TAILNET_BEREICHE" in z)
                    self.assertIn("nur bei aktiver Anmeldevariante nötig", zeile)
                    self.assertNotIn("Datenschlüssel-Rotation", zeile)

    def test_tailnet_bereiche_koennen_mit_und_ohne_anmeldevariante_vorhanden_sein(self):
        variablen = set(VARS) | set(SCHALTER)
        for wert in ("ein", "aus"):
            with self.subTest(wert=wert):
                erg = self.laufen(
                    variablen=sorted(variablen),
                    werte=dict(WERTE, ARCHIV_ANMELDUNG_NUR_TAILNET=wert),
                )
                self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
                self.assertIn("OK: Secret ARCHIV_TAILNET_BEREICHE", erg.stdout)

    def test_anmeldevariante_beruecksichtigt_umgebungswert_vor_repo_wert(self):
        secrets = [s for s in SECRETS if s != "ARCHIV_TAILNET_BEREICHE"]
        variablen = set(VARS) | set(SCHALTER)
        erg = self.laufen(
            secrets=secrets,
            variablen=sorted(variablen),
            werte=dict(WERTE, ARCHIV_ANMELDUNG_NUR_TAILNET="aus"),
            umgebungswerte={"ARCHIV_ANMELDUNG_NUR_TAILNET": "ein"},
        )
        self.assertEqual(erg.returncode, 1, erg.stdout + erg.stderr)
        self.assertIn("FEHLT: Secret ARCHIV_TAILNET_BEREICHE", erg.stdout)

        erg = self.laufen(
            secrets=secrets,
            variablen=sorted(variablen),
            werte=dict(WERTE, ARCHIV_ANMELDUNG_NUR_TAILNET="ein"),
            umgebungswerte={"ARCHIV_ANMELDUNG_NUR_TAILNET": "aus"},
        )
        self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
        self.assertIn("HINWEIS: Secret ARCHIV_TAILNET_BEREICHE", erg.stdout)

    def test_aktive_notfallvarianten_werden_als_hinweis_gemeldet(self):
        variablen = set(VARS) | set(SCHALTER)
        for name, wert in (("ARCHIV_LANDSPERRE", "aus"), ("ARCHIV_NUR_TAILNET_NOTAUS", "ein")):
            with self.subTest(name=name):
                erg = self.laufen(variablen=sorted(variablen), werte=dict(WERTE, **{name: wert}))
                self.assertEqual(erg.returncode, 0, erg.stdout + erg.stderr)
                self.assertIn(f"HINWEIS: Notfallvariante {name}", erg.stdout)
                self.assertFalse(wert_ausgegeben(wert, erg.stdout + erg.stderr))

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
        stub = self.gh(SECRETS, VARS, WERTE)
        env = dict(os.environ, VORFLUG_GH=str(stub))
        erg = subprocess.run(["bash", str(SKRIPT), "--x"], env=env, capture_output=True, text=True)
        self.assertEqual(erg.returncode, 2)


if __name__ == "__main__":
    unittest.main()
