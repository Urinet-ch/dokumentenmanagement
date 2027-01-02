"""Synthetische Tests der lesenden Prüflisten-Teilprüfungen."""

import copy
import io
import os
import re
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import pruefliste_betrieb as pb
from tools import pruefliste_container as pc
from tools import pruefliste_routen as pr

ROOT = Path(__file__).resolve().parents[2]
CHECKLISTE = ROOT / "docs/sicherheit/pruefliste-betrieb.md"


def fixture():
    soll = {"user": "123:123", "read_only": "true", "cap_drop": ["ALL"],
            "security_opt": ["no-new-privileges"], "mem_limit": "32m", "cpus": "0.5",
            "pids_limit": "64", "networks": {"intern"}, "secrets": ["synthetisch"]}
    ist = {"running": True, "user": "123:123", "readonly": True, "cap_drop": ["ALL"],
           "cap_add": None, "security": ["no-new-privileges:true"], "memory": 32 * 1024 * 1024,
           "nano": 500_000_000, "period": 0, "quota": 0, "pids": 64,
           "networks": {"intern": {}}, "ports": None, "published": {}, "publish_all": False,
           "privileged": False, "network_mode": "bridge",
           "mounts": [{"Source": "/synthetisch", "Destination": "/run/secrets/synthetisch",
                       "Type": "bind", "RW": False}]}
    return soll, ist


class PrueflisteBetriebTest(unittest.TestCase):
    def test_jeder_checklistenpunkt_ist_zugeordnet(self):
        text = CHECKLISTE.read_text(encoding="utf-8")
        for kennung in (*pb.MANUELLE_PUNKTE, *(p[0] for p in pb.PRUEFUNGEN)):
            self.assertEqual(1, text.count(f"| {kennung} |"), kennung)
        self.assertEqual(len(pb.MANUELLE_PUNKTE), len(set(pb.MANUELLE_PUNKTE)))
        for kennung in pb.MANUELLE_PUNKTE:
            titelkennung = f"Prüfschritt {kennung}" if kennung[0] in "ASE" else kennung
            self.assertIn(f"**{titelkennung}", text)
        ids = re.findall(r"^- \[[ x]\] \*\*(?:Prüfschritt )?([A-Z0-9-]+)(?: \([^)]*\))?:\*\*",
                         text, flags=re.MULTILINE)
        self.assertEqual(set(pb.MANUELLE_PUNKTE), set(ids))

    def test_compose_liest_alle_dienste_und_faellt_bei_unbekannter_form_zu(self):
        dienste = pc.compose_lesen(ROOT / "deploy/infomaniak/compose.yml")
        self.assertIn("api", dienste)
        self.assertIn("archiv_intern", dienste["api"]["networks"])
        self.assertEqual({"web-archiv": "172.31.254.11"}, dienste["api"]["network_ipv4"])
        self.assertIn("archiv_db_app", dienste["api"]["secrets"])
        with tempfile.TemporaryDirectory() as temp:
            pfad = Path(temp) / "compose"
            pfad.write_text("name: archiv\nservices:\n  api:\n    secrets:\n      - source: geheim\nnetworks:\n  intern:\n", encoding="utf-8")
            with self.assertRaises(pc.NichtPruefbar):
                pc.compose_lesen(pfad)

    def test_compose_netzoptionen_und_ungueltige_optionen(self):
        vorlage = ("name: archiv\nservices:\n  api:\n    networks:\n"
                   "      intern:\n{optionen}      extern: {{}}\n"
                   "networks:\n  intern:\n  extern:\n    name: anderes_netz\n")
        gueltig = (
            ("        aliases: [erster, zweiter.example]\n        gw_priority: -1\n", {}),
            ("        gw_priority: +1\n        aliases:\n          - 'erster'\n          - \"zweiter\"\n", {}),
            ("        aliases: []\n", {}),
            ("        ipv4_address: '192.0.2.10'\n", {"archiv_intern": "192.0.2.10"}),
        )
        ungueltig = (
            "        unbekannt: wert\n",
            "        aliases: [erster]\n        unbekannt: wert\n",
            "        aliases:\n",
            "        aliases: [erster]\n          - zweiter\n",
            "        aliases: [erster]\n        aliases: [zweiter]\n",
            "        gw_priority: falsch\n",
            "        aliases: [erster, ]\n",
            "        ipv4_address: keine-ip-adresse\n",
            "        ipv4_address: 2001:db8::1\n",
            "        ipv4_address: 192.0.2.10\n        ipv4_address: 192.0.2.11\n",
        )
        with tempfile.TemporaryDirectory() as temp:
            pfad = Path(temp) / "compose"
            for optionen, erwartete_adressen in gueltig:
                with self.subTest(optionen=optionen):
                    pfad.write_text(vorlage.format(optionen=optionen), encoding="utf-8")
                    dienste = pc.compose_lesen(pfad)
                    self.assertEqual({"archiv_intern", "anderes_netz"}, dienste["api"]["networks"])
                    self.assertEqual(erwartete_adressen, dienste["api"]["network_ipv4"])
            for optionen in ungueltig:
                with self.subTest(optionen=optionen):
                    pfad.write_text(vorlage.format(optionen=optionen), encoding="utf-8")
                    with self.assertRaises(pc.NichtPruefbar):
                        pc.compose_lesen(pfad)

    def test_felder_gut_und_schlecht(self):
        soll, gut = fixture()
        self.assertTrue(all(pc.pruefe_felder(soll, gut).values()))
        faelle = [
            ("A02-NETZE", "networks", {"fremd": {}}),
            ("P-B11-04-NETZE", "networks", {"fremd": {}}),
            ("A02-PORTS", "ports", {"synthetisch": [{}]}),
            ("A02-PORTS", "published", {"synthetisch": [{}]}),
            ("A02-PORTS", "publish_all", True),
            ("A04", "user", "0:0"),
            ("A04", "readonly", False),
            ("A04", "cap_drop", []),
            ("A04", "cap_add", ["NET_ADMIN"]),
            ("A04", "security", []),
            ("A04", "memory", 0),
            ("A04", "nano", 0),
            ("A04", "pids", 0),
            ("A07-ZIELE", "mounts", []),
            ("P-B11-03", "privileged", True),
            ("P-B11-03", "network_mode", "host"),
            ("P-B11-03", "mounts", [{"Source": "/var/run/docker.sock", "Destination": "/socket"}]),
        ]
        for kennung, feld, wert in faelle:
            with self.subTest(kennung=kennung, feld=feld):
                schlecht = copy.deepcopy(gut)
                schlecht[feld] = wert
                self.assertFalse(pc.pruefe_felder(soll, schlecht)[kennung])
        del gut["user"]
        with self.assertRaises(pc.NichtPruefbar):
            pc.pruefe_felder(soll, gut)

    def test_statische_ipv4_adresse_wird_mit_laufendem_netz_abgeglichen(self):
        soll, ist = fixture()
        soll["network_ipv4"] = {"intern": "192.0.2.10"}
        ist["networks"]["intern"]["IPAddress"] = "192.0.2.10"
        self.assertTrue(pc.pruefe_felder(soll, ist)["A02-NETZE"])
        self.assertTrue(pc.pruefe_felder(soll, ist)["P-B11-04-NETZE"])

        ist["networks"]["intern"]["IPAddress"] = "192.0.2.11"
        self.assertFalse(pc.pruefe_felder(soll, ist)["A02-NETZE"])
        self.assertFalse(pc.pruefe_felder(soll, ist)["P-B11-04-NETZE"])

    def test_secret_dateieigenschaften_und_fehler(self):
        soll, ist = fixture()
        with tempfile.TemporaryDirectory() as temp:
            datei = Path(temp) / "synthetisch"
            datei.touch()
            datei.chmod(0o600)
            ist["mounts"][0]["Source"] = str(datei)
            self.assertEqual([("synthetisch", os.getuid(), os.getgid(), 0o600)],
                             pc.secret_metadaten(soll, ist))
            datei.chmod(0o644)
            self.assertEqual(0o644, pc.secret_metadaten(soll, ist)[0][3])
            datei.unlink()
            with self.assertRaises(pc.NichtPruefbar):
                pc.secret_metadaten(soll, ist)

    def test_sicherung_zaehlt_alter_und_erkennt_unlesbare_angaben(self):
        with tempfile.TemporaryDirectory() as temp:
            wurzel = Path(temp)
            self.assertEqual((0, 0, 0), pc.sicherungsartefakte(wurzel, jetzt=10000))
            arbeit = wurzel / ".arbeit.abcdefgh"
            arbeit.mkdir()
            datei = arbeit / "synthetisch"
            datei.touch()
            os.utime(datei, (1000, 1000))
            os.utime(arbeit, (1000, 1000))
            self.assertEqual((1, 1, 2), pc.sicherungsartefakte(wurzel, jetzt=10000))
            (arbeit / "link").symlink_to(datei)
            with self.assertRaises(pc.NichtPruefbar):
                pc.sicherungsartefakte(wurzel)
            with self.assertRaises(pc.NichtPruefbar):
                pc.sicherungsartefakte(wurzel / "fehlt")

    def test_docker_verwendet_feste_felder_und_verdeckt_fehler(self):
        geheim = "synthetischer-privater-inhalt"
        with patch.object(pc.subprocess, "run", return_value=subprocess.CompletedProcess([], 1, geheim, geheim)) as lauf:
            with self.assertRaises(pc.NichtPruefbar) as fehler:
                pc.docker("inspect", "--format", pc.FELDER, "a" * 64)
        self.assertNotIn(geheim, str(fehler.exception))
        self.assertNotIn(".Config.Env", pc.FELDER)
        self.assertTrue(lauf.call_args.kwargs["capture_output"])
        self.assertEqual(30, lauf.call_args.kwargs["timeout"])

    def test_hilfspruefung_status(self):
        for code, erwartet in [(0, "OK"), (1, "ABWEICHUNG"), (2, "NICHT PRÜFBAR")]:
            with self.subTest(code=code), patch.object(pb.subprocess, "run",
                    return_value=subprocess.CompletedProcess([], code, "privat", "privat")):
                status, text = pb.status_hilfspruefung(Path("ueberwachung_pruefen.py"))
                self.assertEqual(erwartet, status)
                self.assertNotIn("privat", text)
        with patch.object(pb.subprocess, "run", side_effect=PermissionError("privat")):
            self.assertEqual("NICHT PRÜFBAR", pb.status_hilfspruefung(Path("x"))[0])

    def test_routenvergleich_mit_abweichungen_und_fehlenden_angaben(self):
        pfad = ROOT / "deploy/infomaniak/oeffentliche-routen.json"
        soll = pr.soll_lesen(pfad)
        laufend = {dienst: (regeln, 1) for dienst, regeln in copy.deepcopy(soll).items()}
        with patch.object(pr, "laufende_dienste", return_value=laufend):
            self.assertEqual(["S01-ROUTEN api OK Soll=5 Ist=5 Hosts Soll=1 Ist=1",
                              "S01-ROUTEN kc OK Soll=1 Ist=1 Hosts Soll=1 Ist=1"], pr.pruefen(pfad))
        geaendert = {
            "api": (soll["api"] + ["Path(`/gegenprobe`)"], 1),
            "kc": (["Path(`/gegenprobe`)"], 1),
            "weiterer": (["Path(`/gegenprobe`)"], 1),
        }
        with patch.object(pr, "laufende_dienste", return_value=geaendert):
            meldungen = pr.pruefen(pfad)
        self.assertEqual(["S01-ROUTEN api ABWEICHUNG Soll=5 Ist=6 Hosts Soll=1 Ist=1",
                          "S01-ROUTEN kc ABWEICHUNG Soll=1 Ist=1 Hosts Soll=1 Ist=1",
                          "S01-ROUTEN weiterer ABWEICHUNG Soll=0 Ist=1 Hosts Soll=0 Ist=1"], meldungen)
        mit_zwei_hosts = {
            "api": (soll["api"], 2),
            "kc": (soll["kc"], 1),
        }
        with patch.object(pr, "laufende_dienste", return_value=mit_zwei_hosts):
            meldungen = pr.pruefen(pfad)
        self.assertEqual("S01-ROUTEN api ABWEICHUNG Soll=5 Ist=5 Hosts Soll=1 Ist=2", meldungen[0])
        self.assertNotIn("privat", "\n".join(meldungen))
        with patch.object(pr, "laufende_dienste", return_value={"api": None, "kc": ([], 0)}):
            self.assertEqual(["S01-ROUTEN api NICHT PRÜFBAR Soll=5 Ist=? Hosts Soll=1 Ist=?",
                              "S01-ROUTEN kc NICHT PRÜFBAR Soll=1 Ist=? Hosts Soll=1 Ist=?"], pr.pruefen(pfad))
        with patch.object(pr, "laufende_dienste", side_effect=pc.NichtPruefbar):
            self.assertEqual(["S01-ROUTEN NICHT PRÜFBAR Soll=? Ist=?"], pr.pruefen(pfad))

    def test_routenlabels_unterstuetzte_und_unvollstaendige_regeln(self):
        labels = {
            "traefik.http.routers.test.rule": "Host(`privat`) && (Path(`/x`) || !PathPrefix(`/y/`))",
            "traefik.http.routers.weiter.rule": "Host(`PRIVAT`) && Path(`/z`)",
        }
        ergebnis = pr.regeln_lesen(labels)
        self.assertEqual((["(Path(`/x`)||!PathPrefix(`/y/`))", "Path(`/z`)"], 1), ergebnis)
        self.assertNotIn("privat", repr(ergebnis))
        labels["traefik.http.routers.andere.rule"] = "Host(`anderer`) && Path(`/a`)"
        self.assertEqual(2, pr.regeln_lesen(labels)[1])
        for ungueltig in ("Host(`privat`)", "Host(`privat`) || Path(`/x`)",
                           "Host(`privat`) && Path(`/x`) || Method(`GET`)",
                           "Host(`privat`) && (Path(`/x`)",
                           "Host(`privat`) && Path(`/x`) &&"):
            with self.subTest(regel=ungueltig), self.assertRaises(pc.NichtPruefbar):
                pr.regeln_lesen({"traefik.http.routers.test.rule": ungueltig})
        with self.assertRaises(pc.NichtPruefbar):
            pr.regeln_lesen({"traefik.http.routers.test.service": "privat"})

    def test_routen_docker_liest_nur_labels_und_unterdrueckt_daten(self):
        import json
        container_id = "a" * 64
        daten = {"running": True, "labels": {
            "com.docker.compose.service": "api",
            "traefik.http.routers.test.rule": "Host(`privat`) && Path(`/x`)",
        }}
        with patch.object(pc, "docker", side_effect=[container_id, json.dumps(daten)]) as docker:
            self.assertEqual({"api": (["Path(`/x`)"], 1)}, pr.laufende_dienste())
        self.assertEqual("ps", docker.call_args_list[0].args[0])
        self.assertEqual(("inspect", "--format", pr.FELDER, container_id),
                         docker.call_args_list[1].args)
        self.assertNotIn(".Config.Env", pr.FELDER)
        with patch.object(pc, "docker", side_effect=[container_id, "privat"]):
            with self.assertRaises(pc.NichtPruefbar) as fehler:
                pr.laufende_dienste()
        self.assertNotIn("privat", str(fehler.exception))

    def test_ausgabe_und_exit_behandeln_unvollstaendige_pruefung(self):
        with patch("sys.argv", ["pruefliste_betrieb.py"]), \
             patch.object(pb, "status_hilfspruefung", return_value=("OK", "synthetisch")), \
             patch.object(pb, "container_pruefen", return_value=["A02 NICHT PRÜFBAR"]), \
             patch("sys.stdout", new_callable=io.StringIO) as ausgabe:
            self.assertEqual(2, pb.main())
        self.assertIn("A02 NICHT PRÜFBAR", ausgabe.getvalue())
        self.assertIn("A02 VON HAND", ausgabe.getvalue())
        self.assertIn("B13-P9 NICHT PRÜFBAR", ausgabe.getvalue())

    def test_abweichung_einer_hilfspruefung_fuehrt_zu_exitcode_eins(self):
        with tempfile.TemporaryDirectory() as temp, \
             patch("sys.argv", ["pruefliste_betrieb.py", "--sicherungsverzeichnis", temp]), \
             patch.object(pb, "status_hilfspruefung", return_value=("ABWEICHUNG", "synthetisch")), \
             patch.object(pb, "container_pruefen", return_value=[]), \
             patch.object(pb.pr, "pruefen", return_value=[]), \
             patch.object(pb.pc, "sicherungsartefakte", return_value=(0, 0, 0)), \
             patch("sys.stdout", new_callable=io.StringIO) as ausgabe:
            self.assertEqual(1, pb.main())
        self.assertIn("ABWEICHUNG", ausgabe.getvalue())

    def test_ausgabe_zeigt_keine_docker_daten_und_ordnungen_pro_datei(self):
        soll, ist = fixture()
        with tempfile.TemporaryDirectory() as temp:
            datei = Path(temp) / "synthetisch"
            datei.touch()
            ist["mounts"][0]["Source"] = str(datei)
            ist["networks"]["intern"]["unbekannt"] = "synthetischer-privater-inhalt"
            with patch.object(pc, "compose_lesen", return_value={"api": soll}), \
                 patch.object(pc, "container", return_value=ist):
                meldungen = pb.container_pruefen()
            ausgabe = "\n".join(meldungen)
            self.assertIn("A07-DATEI api synthetisch OK", ausgabe)
            self.assertIn("P-B11-05 api synthetisch VON HAND", ausgabe)
            for privat in (str(datei), "synthetischer-privater-inhalt"):
                self.assertNotIn(privat, ausgabe)
            ist["mounts"][0]["RW"] = True
            with patch.object(pc, "compose_lesen", return_value={"api": soll}), \
                 patch.object(pc, "container", return_value=ist):
                self.assertIn("A07-DATEI api synthetisch ABWEICHUNG", pb.container_pruefen())
            del ist["mounts"][0]["RW"]
            with patch.object(pc, "compose_lesen", return_value={"api": soll}), \
                 patch.object(pc, "container", return_value=ist):
                self.assertIn("A07-DATEI api synthetisch NICHT PRÜFBAR", pb.container_pruefen())

    def test_ungueltiger_aufruf_zeigt_keine_argumente_und_startet_nichts(self):
        with patch("sys.argv", ["pruefliste_betrieb.py", "--privates-argument"]), \
             patch.object(pb.subprocess, "run") as aufruf, \
             patch("sys.stderr", new_callable=io.StringIO) as fehler:
            with self.assertRaises(SystemExit) as ende:
                pb.main()
        self.assertEqual(2, ende.exception.code)
        aufruf.assert_not_called()
        self.assertNotIn("privates-argument", fehler.getvalue())


if __name__ == "__main__":
    unittest.main()
