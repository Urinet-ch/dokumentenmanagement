import os
import json
import signal
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import deploy_compose_probe as probe


ROOT = Path(__file__).resolve().parents[1]
PROBE = ROOT / "tools/deploy_compose_probe.py"


def fuehre_probe_aus(command, timeout):
    with subprocess.Popen(command, cwd=ROOT) as process:
        try:
            status = process.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            process.terminate()
            try:
                process.wait(timeout=180)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()
                raise RuntimeError("Die Deploy-Probe konnte nach dem Timeout nicht beendet werden.")
            raise
        if status != 0:
            raise subprocess.CalledProcessError(status, command)


class DeployComposeProbeTest(unittest.TestCase):
    def test_api_bereit_leitet_port_aus_jeweiligem_healthcheck_ab(self):
        for port, healthcheck in (
            (8080, "exec 3<>/dev/tcp/127.0.0.1/8080"),
            (9000, "exec 3<>/dev/tcp/127.0.0.1/9000"),
        ):
            with self.subTest(port=port), patch.object(
                probe.subprocess, "run",
                return_value=subprocess.CompletedProcess(["docker"], 0, stdout="HTTP/1.0 200 OK"),
            ) as run:
                with tempfile.TemporaryDirectory() as verzeichnis:
                    compose = Path(verzeichnis) / "compose.yml"
                    compose.write_text(
                        f"services:\n  api:\n    healthcheck:\n      test:\n"
                        f"        - CMD\n        - bash\n        - -c\n        - >-\n          {healthcheck}\n",
                        encoding="utf-8",
                    )
                    probe.api_bereit("kbdep-test", Path("override"), compose)
                self.assertIn(f"/dev/tcp/127.0.0.1/{port}", " ".join(run.call_args.args[0]))

    def test_api_healthcheck_ohne_erkennbaren_port_meldet_fehler(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            compose = Path(verzeichnis) / "compose.yml"
            compose.write_text(
                "services:\n  api:\n    healthcheck:\n      test: [CMD, true]\n",
                encoding="utf-8",
            )
            with self.assertRaisesRegex(probe.ProbeFehler, "keinen erkennbaren Readiness-Port"):
                probe.api_healthcheck_port(compose)

    def test_app_image_baut_mit_werkzeugdatei_im_isolierten_kontext(self):
        with tempfile.TemporaryDirectory() as verzeichnis, patch.object(probe, "ausfuehren") as run:
            backend = Path(verzeichnis) / "backend"
            docker = backend / "src/main/docker"
            docker.mkdir(parents=True)
            (docker / "werkzeug-dienst.py").write_text("synthetisch")
            (backend / ".dockerignore").write_text("*\n")
            probe.baue_image("beispiel", backend)
            self.assertEqual("synthetisch", (backend / "werkzeug-dienst.py").read_text())
            self.assertIn("!werkzeug-dienst.py", (backend / ".dockerignore").read_text().splitlines())

    def test_isolation_weist_fremde_ressourcen_und_secrets_zurueck(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            temp = Path(verzeichnis)
            modell = {
                "volumes": {"daten": {"name": "kbdep-test-daten"}},
                "networks": {"intern": {"name": "kbdep-test-intern"}},
                "secrets": {"app": {"file": str(temp / "secrets/app")}},
            }
            with patch.object(probe, "ausfuehren", side_effect=lambda *a, **k: json.dumps(modell)):
                probe.pruefe_compose_isolation("kbdep-test", temp / "override", temp / "compose", temp)
                for bereich, key, feld, fremd in (
                    ("volumes", "daten", "name", "fremdes-volume"),
                    ("networks", "intern", "name", "fremdes-netz"),
                    ("secrets", "app", "file", str(temp / "secrets/../fremd")),
                ):
                    with self.subTest(bereich=bereich):
                        vorher = modell[bereich][key][feld]
                        modell[bereich][key][feld] = fremd
                        with self.assertRaises(probe.ProbeFehler):
                            probe.pruefe_compose_isolation("kbdep-test", temp / "override", temp / "compose", temp)
                        modell[bereich][key][feld] = vorher

    def test_fehlende_isolation_loest_keine_bereinigung_aus(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(probe, "pruefe_namen_frei"), \
             patch.object(probe, "pruefe_compose_isolation", side_effect=probe.ProbeFehler("fremd")), \
             patch.object(probe.subprocess, "run") as docker:
            with self.assertRaises(probe.ProbeFehler):
                probe.projekt_pruefen("leer", "kbdep-test", Path(verzeichnis), ("base", "head", "db", "tenant", "tools"),
                                      Path("head.yml"), Path("base.yml"))
            docker.assert_not_called()

    def test_upgrade_blockiert_pruefpunktabweichung_nach_rueckweg(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(probe, "pruefe_namen_frei"), \
             patch.object(probe, "pruefe_compose_isolation"), \
             patch.object(probe, "starte_und_warte") as start, \
             patch.object(probe, "migration_ausfuehren") as migration, \
             patch.object(probe, "mandant_anlegen") as anlegen, \
             patch.object(probe, "alarmtabelle_vorhanden", return_value=True), \
             patch.object(probe, "alten_fehlerauftrag_anlegen", side_effect=(42, 43)) as alter_auftrag, \
             patch.object(probe, "mandant_pruefen", side_effect=(
                 ({"Schema": "OK"}, False),
                 ({"Schema": "OK"}, False),
                 ({"Schema": "OK"}, True),
                 ({"Schema": "OK"}, False),
             )) \
                     as mandant_pruefen, \
             patch.object(probe, "alarm_migration_pruefen") as alarm_pruefen, \
             patch.object(probe, "alarm_zustellung_pruefen") as zustellung, \
             patch.object(probe, "alarmtakt_vorstellen") as alarmtakt, \
             patch.object(probe.time, "sleep"), \
             patch.object(probe, "dienst_stoppen") as stop, \
             patch.object(probe, "api_bereit"), \
             patch.object(probe.subprocess, "run") as docker:
            docker.return_value.returncode = 0
            temp = Path(verzeichnis)
            base, head = Path("base.yml"), Path("head.yml")
            with self.assertRaisesRegex(probe.ProbeFehler, "mindestens eine Abweichung"):
                probe.projekt_pruefen(
                    "upgrade", "kbdep-test", temp, ("base", "head", "db", "tenant", "tools"),
                    head, base, upgrade=True,
                )
            self.assertEqual([base, head], [ruf.args[-1] for ruf in migration.call_args_list])
            self.assertNotEqual(migration.call_args_list[0].args[1], migration.call_args_list[1].args[1])
            self.assertEqual(
                ["urinet", "fabian-aschwanden"],
                [ruf.args[-1] for ruf in anlegen.call_args_list],
            )
            self.assertTrue(all(ruf.args[-2] == base for ruf in anlegen.call_args_list))
            self.assertEqual(["urinet", "fabian-aschwanden"],
                             [ruf.args[-1] for ruf in alter_auftrag.call_args_list])
            self.assertEqual(
                ["urinet", "fabian-aschwanden", "urinet", "fabian-aschwanden"],
                [ruf.args[-1] for ruf in mandant_pruefen.call_args_list],
            )
            self.assertEqual([base, base, head, head],
                             [ruf.args[-2] for ruf in mandant_pruefen.call_args_list])
            self.assertEqual(["urinet", "fabian-aschwanden"],
                             [ruf.args[-1] for ruf in alarm_pruefen.call_args_list])
            self.assertEqual([42, 43], [ruf.args[-2] for ruf in alarm_pruefen.call_args_list])
            self.assertTrue(all(ruf.kwargs["vorversion_mit_alarm"] for ruf in alarm_pruefen.call_args_list))
            self.assertEqual(
                [base, base, head, head, head, base, head],
                [ruf.args[-1] for ruf in start.call_args_list],
            )
            self.assertEqual(
                ["db", "api", "mailpit", "werkzeuge", "api", "api", "api"],
                [ruf.args[2] for ruf in start.call_args_list],
            )
            self.assertEqual(3, stop.call_count)
            self.assertEqual(2, zustellung.call_count)
            self.assertTrue(all(ruf.kwargs["vorversion_mit_alarm"] for ruf in zustellung.call_args_list))
            alarmtakt.assert_called_once()

    def test_upgrade_meldet_fehlgeschlagenen_rueckweg_trotz_wiederhergestellter_zielversion(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(probe, "pruefe_namen_frei"), \
             patch.object(probe, "pruefe_compose_isolation"), \
             patch.object(probe, "starte_und_warte"), \
             patch.object(probe, "migration_ausfuehren"), \
             patch.object(probe, "mandant_anlegen"), \
             patch.object(probe, "alarmtabelle_vorhanden", return_value=True), \
             patch.object(probe, "alten_fehlerauftrag_anlegen", side_effect=(42, 43)), \
             patch.object(probe, "mandant_pruefen", return_value=({"Schema": "OK"}, False)), \
             patch.object(probe, "alarm_migration_pruefen"), \
             patch.object(probe, "alarm_zustellung_pruefen"), \
             patch.object(probe, "alarmtakt_vorstellen"), \
             patch.object(probe.time, "sleep"), \
             patch.object(probe, "dienst_stoppen"), \
             patch.object(probe, "api_bereit", side_effect=(None, None, probe.ProbeFehler("alt"), None)) as bereit, \
             patch.object(probe, "sicherungskommando_pruefen"), \
             patch.object(probe, "logs_ausgeben"), \
             patch.object(probe.subprocess, "run") as docker:
            docker.return_value.returncode = 0
            with self.assertRaisesRegex(probe.ProbeFehler, "Rückweg mit der Vorversion"):
                probe.projekt_pruefen(
                    "upgrade", "kbdep-test", Path(verzeichnis), ("base", "head", "db", "tenant", "tools"),
                    Path("head.yml"), Path("base.yml"), upgrade=True,
                )
            self.assertEqual(4, bereit.call_count)

    def test_mandantenanlage_verwendet_anonyme_ablage_und_den_angegebenen_code(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(probe, "yaml_override", return_value=Path(verzeichnis) / "mandant.override.yml"), \
             patch.object(probe, "pruefe_compose_isolation"), \
             patch.object(
                 probe.subprocess,
                 "run",
                 return_value=subprocess.CompletedProcess(
                     ["docker"], 0, stdout="Mandant fabian-aschwanden angelegt:"
                 ),
             ) as run:
            temp = Path(verzeichnis)
            probe.mandant_anlegen(
                "kbdep-test", Path("basis.override.yml"), temp, "db", "tenant", "api", Path("basis.yml"),
                "fabian-aschwanden",
            )

        args = run.call_args.args[0]
        self.assertTrue(any("-Dquarkus.s3.aws.credentials.type=anonymous" in arg for arg in args))
        self.assertIn("QUARKUS_S3_AWS_CREDENTIALS_TYPE=anonymous", args)
        self.assertFalse(any("STATIC_PROVIDER_ACCESS_KEY_ID" in arg or
                             "STATIC_PROVIDER_SECRET_ACCESS_KEY" in arg for arg in args))
        self.assertIn("ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE", args)
        self.assertIn("ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST=", args)
        self.assertIn("ARCHIV_ABLAGE_MAX_SPERRFRIST=", args)
        self.assertIn("ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE", args)
        self.assertIn("ARCHIV_ABLAGE_MAX_SPERRFRIST=", args)
        self.assertIn("probe", args)
        self.assertEqual("fabian-aschwanden", args[args.index("probe") + 1])
        self.assertTrue(any("mandant anlegen $mandant_code" in arg for arg in args))

    def test_yaml_override_setzt_geschaeftsjahr_regel_fuer_beide_mandanten(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            override = probe.yaml_override(
                Path(verzeichnis), "kbdep-test", "db", "migration", "api"
            )
            self.assertIn(
                '      ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM: "urinet,fabian-aschwanden"',
                override.read_text(encoding="utf-8"),
            )

    def test_yaml_override_deaktiviert_oidc_jwks_bereitschaft_ohne_tenant(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            override = probe.yaml_override(
                Path(verzeichnis), "kbdep-test", "db", "migration", "api"
            )

            self.assertIn(
                '      QUARKUS_OIDC_TENANT_ENABLED: "false"',
                override.read_text(encoding="utf-8"),
            )
            self.assertIn(
                '      ARCHIV_OIDC_JWKS_BEREITSCHAFT_ENABLED: "false"',
                override.read_text(encoding="utf-8"),
            )

    def test_migration_misst_laufzeit(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(
                 probe.subprocess,
                 "run",
                 return_value=subprocess.CompletedProcess(["docker"], 0, stdout="migration"),
             ), \
             patch.object(probe.time, "monotonic", side_effect=(10.0, 12.5)):
            output = Path(verzeichnis) / "migration.log"
            dauer = probe.migration_ausfuehren("kbdep-test", Path("override.yml"), output, Path("compose.yml"))
            self.assertEqual(2.5, dauer)
            self.assertEqual("migration", output.read_text())

    def test_alarmpruefung_richtet_sich_nach_alarmtabelle_der_vorversion(self):
        for mit_alarm, alter_alarm, gueltig in ((True, 1, True), (True, 0, False), (False, 1, False)):
            with self.subTest(mit_alarm=mit_alarm, alter_alarm=alter_alarm), patch.object(
                probe, "sql_im_db_ausfuehren", side_effect=("43", f"1|0|1|1|1|1|1|0|{alter_alarm}|1")
            ):
                argumente = ("kbdep-test", Path("override.yml"), Path("compose.yml"), 42, "urinet")
                if gueltig:
                    probe.alarm_migration_pruefen(*argumente, vorversion_mit_alarm=mit_alarm)
                else:
                    with self.assertRaises(probe.ProbeFehler):
                        probe.alarm_migration_pruefen(*argumente, vorversion_mit_alarm=mit_alarm)

    def test_alarmtabelle_vorhanden(self):
        for ausgabe, erwartet in (("1", True), ("0", False)):
            with patch.object(probe, "sql_im_db_ausfuehren", return_value=ausgabe):
                self.assertIs(erwartet, probe.alarmtabelle_vorhanden("kbdep-test", Path("o"), Path("c")))
        with patch.object(probe, "sql_im_db_ausfuehren", return_value=""), self.assertRaises(probe.ProbeFehler):
            probe.alarmtabelle_vorhanden("kbdep-test", Path("o"), Path("c"))

    def test_alarmtakt_vorstellen_verlangt_beide_synthetischen_mandanten(self):
        with patch.object(probe, "sql_im_db_ausfuehren", return_value="2") as sql:
            probe.alarmtakt_vorstellen("projekt", Path("override"), Path("compose"))
        self.assertIn("interval '1 hour'", sql.call_args.args[3])
        self.assertIn("zuletzt_gemeldet is not null", sql.call_args.args[3])
        with patch.object(probe, "sql_im_db_ausfuehren", return_value="1"), \
             self.assertRaises(probe.ProbeFehler):
            probe.alarmtakt_vorstellen("projekt", Path("override"), Path("compose"))

    def test_alarm_migration_prueft_app_rechte_und_neue_ereignisse(self):
        with patch.object(probe, "sql_im_db_ausfuehren", side_effect=("43", "1|0|1|1|1|1|1|0|0|1")) as sql:
            neu = probe.alarm_migration_pruefen(
                "kbdep-test", Path("override.yml"), Path("compose.yml"), 12, "urinet"
            )
        self.assertEqual(43, neu)
        self.assertIn("set local role archiv_app", sql.call_args_list[0].args[3])
        self.assertIn("auftrag_id = 12", sql.call_args_list[1].args[3])

    def test_alarm_migration_weist_unpassende_app_rechte_zurueck(self):
        with patch.object(probe, "sql_im_db_ausfuehren", side_effect=("43", "1|1|1|1|1|1|1|0|0|1")):
            with self.assertRaises(probe.ProbeFehler):
                probe.alarm_migration_pruefen(
                    "kbdep-test", Path("override.yml"), Path("compose.yml"), 12, "urinet"
                )

    def test_alarm_zustellung_prueft_je_neuem_auftrag_eine_mail(self):
        mails = ["Mandant: urinet\nAuftrag: 43, Typ: TEST\n",
                 "Mandant: fabian-aschwanden\nAuftrag: 44, Typ: TEST\n"]
        with patch.object(probe, "alarm_mails", side_effect=[[], mails, mails]), \
             patch.object(probe.time, "sleep"):
            probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                           {"urinet": 12, "fabian-aschwanden": 13},
                                           {"urinet": 43, "fabian-aschwanden": 44}, vorversion_mit_alarm=False)

    def test_alarm_zustellung_erwartet_altauftraege_mit_alarmtabelle(self):
        alt = ["Mandant: urinet\nAuftrag: 12, Typ: TEST\n",
               "Mandant: fabian-aschwanden\nAuftrag: 13, Typ: TEST\n"]
        alle = alt + ["Mandant: urinet\nAuftrag: 43, Typ: TEST\n",
                      "Mandant: fabian-aschwanden\nAuftrag: 44, Typ: TEST\n"]
        alte_auftraege = {"urinet": 12, "fabian-aschwanden": 13}
        with patch.object(probe, "alarm_mails", side_effect=[[], alt, alt, alle, alle]), \
             patch.object(probe.time, "sleep"):
            probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                           alte_auftraege, {}, vorversion_mit_alarm=True)
            probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                           alte_auftraege, {"urinet": 43, "fabian-aschwanden": 44},
                                           vorversion_mit_alarm=True)

    def test_alarm_zustellung_prueft_altauftraege_auf_vollstaendigkeit_und_mandant(self):
        alte_auftraege = {"urinet": 12, "fabian-aschwanden": 13}
        faelle = (
            (["Mandant: urinet\nAuftrag: 12,"], "fehlen"),
            (["Mandant: urinet\nAuftrag: 13,", "Mandant: fabian-aschwanden\nAuftrag: 12,"], "stimmen nicht"),
            (["Mandant: urinet\nAuftrag: 12,", "Mandant: urinet\nAuftrag: 12,"], "stimmen nicht"),
        )
        for mails, fehler in faelle:
            with self.subTest(fehler=fehler, mails=mails), \
                 patch.object(probe, "alarm_mails", return_value=mails), patch.object(probe.time, "sleep"), \
                 self.assertRaisesRegex(probe.ProbeFehler, fehler):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               alte_auftraege, {}, vorversion_mit_alarm=True, zeitgrenze=0)

    def test_alarm_zustellung_weist_alte_und_doppelte_auftraege_zurueck(self):
        with patch.object(probe, "alarm_mails", return_value=["Auftrag: 12,"]), \
             patch.object(probe.time, "sleep"):
            with self.assertRaisesRegex(probe.ProbeFehler, "alter Fehlerauftrag"):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               {"urinet": 12}, {"urinet": 43}, vorversion_mit_alarm=False)
        with patch.object(probe, "alarm_mails", return_value=["Auftrag: 43,", "Auftrag: 43,"]), \
             patch.object(probe.time, "sleep"):
            with self.assertRaisesRegex(probe.ProbeFehler, "Zu viele"):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               {"urinet": 12}, {"urinet": 43}, vorversion_mit_alarm=False)

    def test_alarm_zustellung_erkennt_verzoegerte_doppelte_mail(self):
        mail = "Mandant: urinet\nAuftrag: 43,"
        with patch.object(probe, "alarm_mails", side_effect=[[mail], [mail, mail]]), \
             patch.object(probe.time, "sleep"):
            with self.assertRaisesRegex(probe.ProbeFehler, "erneut"):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               {"urinet": 12}, {"urinet": 43}, vorversion_mit_alarm=False)

    def test_alarm_zustellung_weist_falsche_mandantenzuordnung_zurueck(self):
        mails = ["Mandant: urinet\nAuftrag: 44,", "Mandant: fabian-aschwanden\nAuftrag: 43,"]
        with patch.object(probe, "alarm_mails", return_value=mails), patch.object(probe.time, "sleep"):
            with self.assertRaisesRegex(probe.ProbeFehler, "stimmen nicht"):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               {"urinet": 12, "fabian-aschwanden": 13},
                                               {"urinet": 43, "fabian-aschwanden": 44}, vorversion_mit_alarm=False)

    def test_alarm_zustellung_weist_auftrag_in_zwei_mails_zurueck(self):
        mails = ["Mandant: urinet\nAuftrag: 43,\nAuftrag: 44,",
                 "Mandant: fabian-aschwanden\nAuftrag: 44,"]
        with patch.object(probe, "alarm_mails", return_value=mails), patch.object(probe.time, "sleep"):
            with self.assertRaisesRegex(probe.ProbeFehler, "stimmen nicht"):
                probe.alarm_zustellung_pruefen("projekt", Path("override"), Path("compose"),
                                               {"urinet": 12, "fabian-aschwanden": 13},
                                               {"urinet": 43, "fabian-aschwanden": 44}, vorversion_mit_alarm=False)

    def test_alarm_mails_liest_lokalen_empfaenger_und_normalisiert_zeilen(self):
        liste = {"messages": [{"ID": "synthetisch-1", "Subject": "UriNet Archiv: Fehlgeschlagene Aufträge"}]}
        mail = {"To": [{"Address": "probe@example.invalid"}], "Text": "Mandant: urinet\r\nAuftrag: 43,\r\n"}
        with patch.object(probe, "ausfuehren", side_effect=[json.dumps(liste), json.dumps(mail)]) as run:
            ergebnis = probe.alarm_mails("projekt", Path("override"), Path("compose"))
        self.assertEqual(["Mandant: urinet\nAuftrag: 43,\n"], ergebnis)
        self.assertIn("werkzeuge", run.call_args_list[0].args[0])

    def test_alarm_mails_weist_fremden_empfaenger_zurueck(self):
        liste = {"messages": [{"ID": "synthetisch-1", "Subject": "UriNet Archiv: Fehlgeschlagene Aufträge"}]}
        mail = {"To": [{"Address": "anders@example.invalid"}], "Text": "synthetisch"}
        with patch.object(probe, "ausfuehren", side_effect=[json.dumps(liste), json.dumps(mail)]):
            with self.assertRaisesRegex(probe.ProbeFehler, "Testempfänger"):
                probe.alarm_mails("projekt", Path("override"), Path("compose"))

    def test_maildienst_ist_nur_im_eigenen_netz_erreichbar(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            override = probe.yaml_override(Path(verzeichnis), "kbdep-test", "db", "migration", "api",
                                           werkzeuge_image="werkzeuge", mail_pruefung=True)
            text = override.read_text()
            maildienst = text.split("  mailpit:\n", 1)[1].split("\nnetworks:", 1)[0]
            self.assertIn("networks: [werkzeuge]", maildienst)
            self.assertNotIn("ports:", maildienst)
            self.assertIn("networks: !override [intern, werkzeuge]", text)

    def test_mandant_pruefen_prueft_db_ergebnis_und_kennzeichnet_nicht_pruefbare_punkte(self):
        pflichtpunkte = (
            "Mandant", "Registerzuordnung", "Schema", "Dokumente", "Konfiguration", "Seed",
            "Dokumentarten", "Klassifikationen", "Regeln",
        )
        bericht = {"pruefpunkte": [{"name": name, "status": "OK"} for name in pflichtpunkte]
                   + [{"name": "Bucket", "status": "NICHT_PRUEFBAR"}]}
        with patch.object(
            probe.subprocess,
            "run",
            return_value=subprocess.CompletedProcess(
                ["docker"], 0, stdout=json.dumps(bericht) + "\n"
                + json.dumps({"timestamp": "synthetisch", "message": "Quarkus beendet"})
            ),
        ) as run:
            ergebnis, abweichend = probe.mandant_pruefen(
                "kbdep-test", Path("override.yml"), Path("compose.yml"), "urinet"
            )
        self.assertIn("mandant", run.call_args.args[0])
        self.assertIn("pruefen", run.call_args.args[0])
        self.assertIn("QUARKUS_PROFILE=prod", run.call_args.args[0])
        self.assertIn("ARCHIV_ROLLE=kommando", run.call_args.args[0])
        self.assertIn("QUARKUS_DATASOURCE_USERNAME=archiv_app", run.call_args.args[0])
        self.assertIn("QUARKUS_DATASOURCE_PASSWORD=${archiv_db_app}", run.call_args.args[0])
        self.assertIn("QUARKUS_S3_AWS_CREDENTIALS_TYPE=anonymous", run.call_args.args[0])
        self.assertIn("QUARKUS_S3_ENDPOINT_OVERRIDE=http://127.0.0.1:1", run.call_args.args[0])
        self.assertIn("ARCHIV_ABLAGE_MANIFEST_SPERRMODUS=COMPLIANCE", run.call_args.args[0])
        self.assertIn("ARCHIV_ABLAGE_MANIFEST_MAX_SPERRFRIST=", run.call_args.args[0])
        self.assertIn("ARCHIV_ABLAGE_MAX_SPERRFRIST=", run.call_args.args[0])
        self.assertIn("--no-TTY", run.call_args.args[0])
        self.assertEqual(
            {name: "OK" for name in pflichtpunkte} | {"Bucket": "NICHT_PRUEFBAR"},
            ergebnis,
        )
        self.assertFalse(abweichend)

    def test_mandant_pruefen_markiert_fehlende_db_pruefpunkte_als_abweichung(self):
        bericht = {"pruefpunkte": [{"name": "Schema", "status": "FEHLT"}]}
        with patch.object(
            probe.subprocess,
            "run",
            return_value=subprocess.CompletedProcess(
                ["docker"], 1, stdout=json.dumps(bericht) + "\n"
            ),
        ):
            _, abweichend = probe.mandant_pruefen(
                "kbdep-test", Path("override.yml"), Path("compose.yml"), "urinet"
            )
        self.assertTrue(abweichend)

    def test_mandanten_vergleichen_weist_verschlechterung_zurueck(self):
        vorher = {"Schema": "OK", "Bucket": "NICHT_PRUEFBAR"}
        self.assertFalse(
            probe.mandanten_vergleichen(
                "urinet", vorher, {"Schema": "OK", "Bucket": "NICHT_PRUEFBAR"}
            )
        )
        self.assertTrue(probe.mandanten_vergleichen("urinet", vorher, {"Schema": "FEHLT"}))


    def test_timeout_beim_entfernen_des_migrationscontainers_raeumt_compose_trotzdem_auf(self):
        with tempfile.TemporaryDirectory() as verzeichnis, \
             patch.object(probe, "pruefe_namen_frei"), \
             patch.object(probe, "pruefe_compose_isolation"), \
             patch.object(probe, "starte_und_warte"), \
             patch.object(probe, "migration_ausfuehren"), \
             patch.object(probe, "api_bereit"), \
             patch.object(probe.subprocess, "run") as docker:
            docker.side_effect = [
                subprocess.TimeoutExpired("docker", 60),
                subprocess.CompletedProcess("docker", 0, stdout=""),
            ]
            with self.assertRaises(probe.ProbeFehler):
                probe.projekt_pruefen("leer", "kbdep-test", Path(verzeichnis),
                                      ("base", "head", "db", "tenant", "tools"), Path("head.yml"), Path("base.yml"))
            self.assertIn("down", docker.call_args_list[1].args[0])
            self.assertIn("kbdep-test", docker.call_args_list[1].args[0])

    def test_sigterm_handler_wird_nach_aufraeumen_wiederhergestellt(self):
        vorher = signal.getsignal(signal.SIGTERM)
        with self.assertRaises(RuntimeError):
            with probe.sigterm_ignorieren():
                self.assertEqual(signal.SIG_IGN, signal.getsignal(signal.SIGTERM))
                raise RuntimeError("synthetisch")
        self.assertEqual(vorher, signal.getsignal(signal.SIGTERM))

    def test_sigterm_raeumt_das_eigene_projekt_auf(self):
        code = """
import subprocess, sys, time
from unittest.mock import patch
from tools import deploy_compose_probe as p
def start(*args):
    print("BEREIT", flush=True)
    time.sleep(120)
def docker(command, **kwargs):
    print("BEREINIGUNG " + " ".join(command), flush=True)
    return subprocess.CompletedProcess(command, 0, stdout="")
with patch.object(p, "pruefe_voraussetzungen"), patch.object(p, "bereite_secrets"), \\
     patch.object(p, "ausfuehren", return_value="commit"), \\
     patch.object(p, "image_bauen", return_value=("base", "head", "db", "tenant", "tools")), \\
     patch.object(p, "keycloak_image_bauen", return_value="kc"), \\
     patch.object(p, "pruefe_namen_frei"), patch.object(p, "pruefe_compose_isolation"), \\
     patch.object(p, "starte_und_warte", side_effect=start), \\
     patch.object(p.subprocess, "run", side_effect=docker):
    p.main()
"""
        process = subprocess.Popen([sys.executable, "-u", "-c", code], cwd=ROOT, text=True,
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            self.assertEqual("BEREIT", process.stdout.readline().strip())
            process.send_signal(signal.SIGTERM)
            stdout, stderr = process.communicate(timeout=10)
            self.assertEqual(143, process.returncode, stderr)
            self.assertIn(" rm --force --stop migration", stdout)
            self.assertIn(" down --volumes --timeout 20", stdout)
            self.assertIn("--project-name kbdep-leer-", stdout)
        finally:
            if process.poll() is None:
                process.kill()
                process.communicate()

    def test_weiteres_sigterm_unterbricht_aufraeumen_nicht(self):
        code = """
import subprocess, sys, time
from unittest.mock import patch
from tools import deploy_compose_probe as p
def start(*args):
    print("BEREIT", flush=True)
    time.sleep(120)
def docker(command, **kwargs):
    print("BEREINIGUNG " + " ".join(command), flush=True)
    sys.stdin.readline()
    return subprocess.CompletedProcess(command, 0, stdout="")
def images(tags):
    print("IMAGES", flush=True)
    sys.stdin.readline()
with patch.object(p, "pruefe_voraussetzungen"), patch.object(p, "bereite_secrets"), \\
     patch.object(p, "ausfuehren", return_value="commit"), \\
     patch.object(p, "image_bauen", return_value=("base", "head", "db", "tenant", "tools")), \\
     patch.object(p, "keycloak_image_bauen", return_value="kc"), \\
     patch.object(p, "pruefe_namen_frei"), patch.object(p, "pruefe_compose_isolation"), \\
     patch.object(p, "starte_und_warte", side_effect=start), \\
     patch.object(p, "images_entfernen", side_effect=images), \\
     patch.object(p.subprocess, "run", side_effect=docker):
    p.main()
"""
        process = subprocess.Popen([sys.executable, "-u", "-c", code], cwd=ROOT, text=True,
                                   stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            self.assertEqual("BEREIT", process.stdout.readline().strip())
            process.send_signal(signal.SIGTERM)
            self.assertIn(" rm --force --stop migration", process.stdout.readline())
            process.send_signal(signal.SIGTERM)
            process.stdin.write("weiter\n")
            process.stdin.flush()
            self.assertIn(" down --volumes --timeout 20", process.stdout.readline())
            process.stdin.write("weiter\n")
            process.stdin.flush()
            self.assertEqual("IMAGES", process.stdout.readline().strip())
            process.send_signal(signal.SIGTERM)
            process.stdin.write("weiter\n")
            process.stdin.flush()
            _, stderr = process.communicate(timeout=10)
            self.assertEqual(143, process.returncode, stderr)
        finally:
            if process.poll() is None:
                process.kill()
                process.communicate()

    def test_timeout_beendet_probe_mit_sigterm(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            marker = Path(verzeichnis) / "bereinigt"
            code = """
import signal, sys, time
from pathlib import Path
def beenden(signum, frame):
    Path(sys.argv[1]).write_text("bereinigt")
    sys.exit(143)
signal.signal(signal.SIGTERM, beenden)
time.sleep(120)
"""
            with self.assertRaises(subprocess.TimeoutExpired):
                fuehre_probe_aus([sys.executable, "-c", code, str(marker)], timeout=1)
            self.assertEqual("bereinigt", marker.read_text())

    def test_werkzeugressourcen_sind_auf_das_testprojekt_begrenzt(self):
        with tempfile.TemporaryDirectory() as verzeichnis:
            override = probe.yaml_override(Path(verzeichnis), "kbdep-test", "db", "migration", "api",
                                           werkzeuge_image="archiv:kbdep-werkzeuge-test")
            text = override.read_text()
            self.assertIn("image: archiv:kbdep-werkzeuge-test", text)
            self.assertIn("name: kbdep-test-werkzeuge", text)
            self.assertIn("name: kbdep-test-ocr-arbeit", text)

    def test_restore_dienste_starten_nicht_automatisch_neu_und_volumes_sind_aufzuraeumen(self):
        compose = (ROOT / "deploy/probe/compose.yml").read_text()
        dokumentation = (ROOT / "docs/betrieb/restore-probe-diagnose.md").read_text()
        runner = (ROOT / "tools/probe-lokal.sh").read_text()
        zeilen = compose.splitlines()

        for dienst in ("api", "db", "kc"):
            start = zeilen.index(f"  {dienst}:")
            ende = next((i for i in range(start + 1, len(zeilen))
                         if zeilen[i].startswith("  ") and not zeilen[i].startswith("    ")), len(zeilen))
            with self.subTest(dienst=dienst):
                self.assertIn('    restart: "no"', zeilen[start:ende])

        self.assertIn("down --remove-orphans --volumes", dokumentation)
        self.assertIn('docker compose --project-name "$projekt"', runner)
        self.assertIn("down --remove-orphans --volumes", runner)

    def test_restore_diagnose_zeigt_nur_sperrzaehler(self):
        runner = (ROOT / "tools/probe-lokal.sh").read_text()
        funktion = runner.split("show_diagnostics() {", 1)[1].split("\n}\n\nrun_probe()", 1)[0]
        with tempfile.TemporaryDirectory() as verzeichnis:
            log = Path(verzeichnis) / "probe.log"
            log.write_text(
                json.dumps({"zaehler": {"ORIGINAL_ZU_KURZ": 2, "SPERRE_FEHLT": 0},
                            "dokumentIds": ["synthetisch"], "manifestIds": []}) + "\n"
                + json.dumps({"zaehler": {"SONSTIG": 1}}) + "\n",
                encoding="utf-8",
            )
            ergebnis = subprocess.run(
                ["bash", "-c", "show_diagnostics() {" + funktion + "\n}\nshow_diagnostics \"$1\"", "_", str(log)],
                check=True, capture_output=True, text=True,
            )
            self.assertEqual("Probe-Sperrprüfung: ORIGINAL_ZU_KURZ=2, SPERRE_FEHLT=0\n", ergebnis.stdout)

    def test_tailnet_schalter_wird_in_sicheren_logs_gefiltert_und_angezeigt(self):
        runner = (ROOT / "tools/probe-lokal.sh").read_text(encoding="utf-8")
        collect = runner.split("collect_safe_logs() {", 1)[1].split("\n}\n\nshow_diagnostics()", 1)[0]
        diagnose = runner.split("show_diagnostics() {", 1)[1].split("\n}\n\nrun_probe()", 1)[0]
        with tempfile.TemporaryDirectory() as verzeichnis:
            log = Path(verzeichnis) / "probe.log"
            script = f"""
collect_safe_logs() {{{collect}
}}
show_diagnostics() {{{diagnose}
}}
docker() {{
    case "$1" in
        ps) printf 'restore-container\\n' ;;
        inspect) printf 'restore-db\\n' ;;
        logs)
            printf '%s\\n' \
                'Wiederhergestellter Schalter «nur Tailnet»: t' \
                'interner Testtext' \
                'Wiederhergestellter Schalter «nur Tailnet»: f'
            ;;
    esac
}}
collect_safe_logs probe "$1"
show_diagnostics "$1"
"""
            ergebnis = subprocess.run(
                ["bash", "-c", script, "_", str(log)],
                check=True, capture_output=True, text=True,
            )
            self.assertEqual(
                "Wiederhergestellter Schalter «nur Tailnet»: t\n"
                "Wiederhergestellter Schalter «nur Tailnet»: f\n",
                log.read_text(encoding="utf-8"),
            )
            self.assertEqual(
                "Wiederhergestellter Schalter «nur Tailnet»: t\n"
                "Wiederhergestellter Schalter «nur Tailnet»: f\n",
                ergebnis.stdout,
            )

    def test_skript_ist_aufrufbar(self):
        result = subprocess.run(
            [sys.executable, str(PROBE), "--help"],
            cwd=ROOT,
            check=False,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=10,
        )
        self.assertEqual(0, result.returncode, result.stdout)
        self.assertIn("Wegwerf-Daten", result.stdout)

    @unittest.skipUnless(
        os.environ.get("ARCHIV_DEPLOY_COMPOSE_PROBE") == "1",
        "Explizite Docker-Deploy-Probe; im CI-Schritt ARCHIV_DEPLOY_COMPOSE_PROBE=1 setzen.",
    )
    def test_deploy_compose_mit_vorversions_upgrade(self):
        fuehre_probe_aus([sys.executable, str(PROBE)], timeout=9000)


if __name__ == "__main__":
    unittest.main()
