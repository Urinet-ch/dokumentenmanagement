"""Tests der vorbereiteten Lese-Token-Probe mit lokalen HTTP-Attrappen."""

import contextlib
import io
import json
import subprocess
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest import mock

from tools import archiv_lesen, lese_token_probe

TOKEN = "ua_" + "a" * 12 + "_" + "b" * 43
ID = "0b9f1c4e-2d3a-4f5b-8c6d-7e8f9a0b1c2d"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def antwort(self):
        server = self.server
        with server.sperre:
            server.anfragen.append((self.command, self.path, dict(self.headers)))
            nummer = len(server.anfragen)
        status = server.routen.get((self.command, self.path, "X-Archiv-Zugangsweg" in self.headers),
                                   server.routen.get((self.command, self.path)))
        if status is None:
            if server.oeffentlich:
                status = 401
            elif self.path == "/lese-token-probe":
                status = 404
            elif self.path in ("/api/v1/chat/gespraeche", "/api/v1/wissensseiten"):
                status = 403
            elif self.command != "GET":
                status = 405
            elif server.grenze and nummer > server.grenze:
                status = 429
            else:
                status = 200
        self.send_response(status)
        if status == 302:
            self.send_header("Location", "/weiterleitung")
        self.send_header("Content-Length", "0")
        self.end_headers()

    do_GET = antwort
    do_POST = antwort
    do_PUT = antwort
    do_DELETE = antwort


class LeseTokenProbeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = []
        for oeffentlich in (False, True):
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            server.oeffentlich = oeffentlich
            server.sperre = threading.Lock()
            threading.Thread(target=server.serve_forever, daemon=True).start()
            cls.server.append(server)

    @classmethod
    def tearDownClass(cls):
        for server in cls.server:
            server.shutdown()
            server.server_close()

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.pfad = Path(self.tmp.name)
        for server in self.server:
            server.anfragen = []
            server.routen = {}
            server.grenze = None
        self.intern = self.pfad / "intern.json"
        self.extern = self.pfad / "extern.json"
        for datei, server in zip((self.intern, self.extern), self.server):
            datei.write_text(json.dumps({"url": f"http://127.0.0.1:{server.server_port}", "konto": "synthetisch"}))
        patch = mock.patch.object(archiv_lesen.subprocess, "run",
                                 return_value=subprocess.CompletedProcess([], 0, (TOKEN + "\n").encode(), b""))
        self.security = patch.start()
        self.addCleanup(patch.stop)

    def lauf(self, *args):
        aus, fehler = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
            code = lese_token_probe.main(["--konfiguration", str(self.intern), "--oeffentlich-konfiguration",
                                          str(self.extern), "--dokument-id", ID, *args])
        self.assertNotIn(TOKEN, aus.getvalue() + fehler.getvalue())
        return code, aus.getvalue(), fehler.getvalue()

    def test_alle_proben_und_schluesselbund(self):
        code, aus, _ = self.lauf()
        self.assertEqual(0, code)
        self.assertEqual(11, aus.count("OK:"))
        self.assertNotIn("WARNUNG:", aus)
        self.assertIn("NICHT AUSGEFÜHRT: Anfragegrenze", aus)
        self.assertEqual("security", self.security.call_args.args[0][0])
        self.assertEqual(9, len(self.server[0].anfragen))
        self.assertEqual(2, len(self.server[1].anfragen))
        for methode, pfad, kopf in self.server[0].anfragen:
            self.assertEqual("Bearer " + TOKEN, kopf["Authorization"])
            if methode != "GET":
                self.assertEqual("/api/v1/dokumentarten", pfad)
        mit_merkmal, ohne_merkmal = self.server[1].anfragen
        self.assertEqual("tailnet", mit_merkmal[2]["X-Archiv-Zugangsweg"])
        self.assertNotIn("X-Archiv-Zugangsweg", ohne_merkmal[2])
        for _, _, kopf in self.server[1].anfragen:
            self.assertNotEqual("Bearer " + TOKEN, kopf["Authorization"])
            self.assertRegex(kopf["Authorization"], r"^Bearer ua_[a-z0-9]{12}_[A-Za-z0-9_-]{43}$")
        self.assertIn("OK: Öffentlicher Weg ohne Merkmal", aus)
        self.assertTrue(all("X-Archiv-Zugangsweg" not in a[2] for a in self.server[0].anfragen))

    def test_echtes_token_oeffentlich_nur_mit_option_und_merkmal(self):
        code, aus, _ = self.lauf("--oeffentlich-mit-echtem-token")
        self.assertEqual(0, code)
        self.assertIn("WARNUNG:", aus)
        mit_merkmal, ohne_merkmal = self.server[1].anfragen
        self.assertEqual("Bearer " + TOKEN, mit_merkmal[2]["Authorization"])
        self.assertEqual("tailnet", mit_merkmal[2]["X-Archiv-Zugangsweg"])
        self.assertNotEqual("Bearer " + TOKEN, ohne_merkmal[2]["Authorization"])
        self.assertNotIn("X-Archiv-Zugangsweg", ohne_merkmal[2])

    def test_oeffentlicher_weg_ohne_merkmal_erwartet_401(self):
        self.server[1].routen[("GET", "/api/v1/dokumentarten", False)] = 200
        code, aus, _ = self.lauf()
        self.assertEqual(1, code)
        self.assertIn("FEHLER: Öffentlicher Weg ohne Merkmal (HTTP 200; erwartet 401)", aus)
        self.assertIn("OK: Öffentlicher Weg (HTTP 401; erwartet 401)", aus)

    def test_zufallstoken_darf_nicht_dem_echten_token_gleichen(self):
        token = archiv_lesen._Geheimnis(TOKEN)
        with mock.patch.object(lese_token_probe.secrets, "choice", return_value="a"), \
             mock.patch.object(lese_token_probe.secrets, "token_urlsafe",
                               side_effect=["b" * 43, "c" * 43]) as zufall:
            ungueltig = lese_token_probe._ungueltiges_token(token)
        self.assertNotEqual(TOKEN, ungueltig.wert())
        self.assertEqual(2, zufall.call_count)

    def test_jede_abweichung_ist_fehler(self):
        faelle = ((0, "GET", "/api/v1/dokumentarten", 401),
                  (0, "GET", "/api/v1/dokumente", 429),
                  (0, "GET", "/api/v1/dokumente/" + ID, 404),
                  (1, "GET", "/api/v1/dokumentarten", 200),
                  (0, "GET", "/api/v1/chat/gespraeche", 200),
                  (0, "GET", "/api/v1/wissensseiten", 404),
                  (0, "POST", "/api/v1/dokumentarten", 200),
                  (0, "PUT", "/api/v1/dokumentarten", 404),
                  (0, "DELETE", "/api/v1/dokumentarten", 500),
                  (0, "GET", "/lese-token-probe", 200))
        for index, methode, pfad, status in faelle:
            with self.subTest(methode=methode, pfad=pfad, status=status):
                self.server[index].routen[(methode, pfad)] = status
                code, aus, _ = self.lauf()
                self.assertEqual(1, code)
                self.assertIn("FEHLER:", aus)
                self.server[index].routen.clear()

    def test_grenzprobe_begrenzt_und_optional(self):
        self.server[0].grenze = 9 + 3
        code, aus, _ = self.lauf("--spitze", "4")
        self.assertEqual(0, code)
        self.assertIn("OK: Anfragegrenze", aus)
        self.assertEqual(9 + 4 + lese_token_probe.UEBER_SPITZE, len(self.server[0].anfragen))

    def test_grenzprobe_ohne_429_und_bei_vorherigem_fehler(self):
        code, aus, _ = self.lauf("--spitze", "2")
        self.assertEqual(1, code)
        self.assertIn("kein HTTP 429", aus)
        self.server[0].anfragen.clear()
        self.server[0].routen[("GET", "/api/v1/wissensseiten")] = 200
        code, aus, _ = self.lauf("--spitze", "2")
        self.assertEqual(1, code)
        self.assertIn("nicht ausgeführt", aus)
        self.assertEqual(9, len(self.server[0].anfragen))

    def test_grenzprobe_mit_429_und_zusaetzlichem_fehler(self):
        original = lese_token_probe._status
        zaehler = 0
        sperre = threading.Lock()

        def status(*args):
            nonlocal zaehler
            with sperre:
                zaehler += 1
                nummer = zaehler
            if nummer <= 11:
                return original(*args)
            return 500 if nummer == 12 else 429

        with mock.patch.object(lese_token_probe, "_status", side_effect=status):
            code, aus, _ = self.lauf("--spitze", "2")
        self.assertEqual(1, code)
        self.assertIn("FEHLER: Anfragegrenze (unerwartete Antwort)", aus)

    def test_weiterleitung_wird_nicht_verfolgt(self):
        self.server[0].routen[("GET", "/api/v1/dokumentarten")] = 302
        code, aus, _ = self.lauf()
        self.assertEqual(1, code)
        self.assertIn("HTTP 302", aus)
        self.assertFalse(any(pfad == "/weiterleitung" for _, pfad, _ in self.server[0].anfragen))

    def test_konfiguration_vor_token_und_netzwerk_pruefen(self):
        for daten in ({"url": "http://example.invalid", "konto": "synthetisch"},
                      {"url": "https://example.invalid/pfad", "konto": "synthetisch"},
                      {"url": "https://example.invalid", "token": TOKEN},
                      json.loads(self.intern.read_text())):
            with self.subTest(daten=list(daten)):
                self.extern.write_text(json.dumps(daten))
                code, _, fehler = self.lauf()
                self.assertEqual(1, code)
                self.assertIn("FEHLER", fehler)
        self.security.assert_not_called()
        self.assertEqual([], self.server[0].anfragen)
        self.assertEqual([], self.server[1].anfragen)

    def test_ungueltige_id_und_spitze(self):
        args = ["--oeffentlich-konfiguration", str(self.extern), "--dokument-id"]
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertEqual(1, lese_token_probe.main(args + ["../fremd"]))
            for wert in ("0", "1001", "abc"):
                with self.assertRaises(SystemExit):
                    lese_token_probe.main(args + [ID, "--spitze", wert])
        self.security.assert_not_called()
        self.assertEqual([], self.server[0].anfragen)

    def test_token_rueckfall_und_fehler_ohne_wert(self):
        token_datei = self.pfad / "token"
        token_datei.write_text(TOKEN)
        token_datei.chmod(0o600)
        daten = json.loads(self.intern.read_text())
        daten["token_datei"] = str(token_datei)
        self.intern.write_text(json.dumps(daten))
        self.assertEqual(0, self.lauf()[0])
        self.security.assert_not_called()
        token_datei.chmod(0o644)
        self.assertEqual(1, self.lauf()[0])


if __name__ == "__main__":
    unittest.main()
