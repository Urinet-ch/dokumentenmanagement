"""Tests für tools/archiv_lesen.py (Spec 15, Requirement 9.1–9.3, Aufgabe 51.2).

Lokaler Testserver auf 127.0.0.1, Attrappe statt macOS-Schlüsselbund, nur synthetische Tokens.
Aufruf: python3 -m unittest tools/tests/test_archiv_lesen.py
"""

import ast
import contextlib
import io
import json
import os
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest import mock

from tools import archiv_lesen

SKRIPT = Path(__file__).resolve().parents[1] / "archiv_lesen.py"
TOKEN = "synthetisch-lesetoken-0123456789abcdef"
ID = "0b9f1c4e-2d3a-4f5b-8c6d-7e8f9a0b1c2d"
PDF = b"%PDF-1.7\n" + b"x" * 200_000 + b"\n%%EOF\n"


class _Handler(BaseHTTPRequestHandler):
    routen: dict = {}
    anfragen: list = []

    def log_message(self, *argumente):
        pass

    def do_GET(self):
        pfad = self.path.split("?", 1)[0]
        type(self).anfragen.append({"pfad": self.path, "kopf": dict(self.headers)})
        status, kopf, inhalt = type(self).routen.get(pfad, (404, {"Content-Type": "application/problem+json"},
                                                            b'{"fehlercode":"NICHT_GEFUNDEN"}'))
        self.send_response(status)
        for name, wert in kopf.items():
            self.send_header(name, wert)
        self.send_header("Content-Length", str(len(inhalt)))
        self.end_headers()
        self.wfile.write(inhalt)


class _Proxy(BaseHTTPRequestHandler):
    anfragen: list = []

    def log_message(self, *argumente):
        pass

    def do_GET(self):
        type(self).anfragen.append(self.path)
        self.send_response(502)
        self.send_header("Content-Length", "0")
        self.end_headers()

    do_CONNECT = do_GET


def _json(daten, status=200, **kopf):
    return status, {"Content-Type": "application/json", **kopf}, json.dumps(daten).encode()


class ArchivLesenTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), _Handler)
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()
        cls.url = f"http://127.0.0.1:{cls.server.server_address[1]}"

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def setUp(self):
        _Handler.routen = {}
        _Handler.anfragen = []
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(lambda: __import__("shutil").rmtree(self.tmp, ignore_errors=True))
        self.security = []
        self.schluesselbund = (0, TOKEN.encode() + b"\n")
        patch = mock.patch.object(archiv_lesen.subprocess, "run", side_effect=self._security)
        patch.start()
        self.addCleanup(patch.stop)
        rueckfall = mock.patch.object(archiv_lesen, "STANDARD_TOKEN_DATEI", self.tmp / "fehlt")
        rueckfall.start()
        self.addCleanup(rueckfall.stop)

    def _security(self, befehl, **benannt):
        self.security.append(befehl)
        code, ausgabe = self.schluesselbund
        return subprocess.CompletedProcess(befehl, code, ausgabe, b"security: SecKeychainSearch... not found")

    def lauf(self, *argumente):
        aus, fehler = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
            code = archiv_lesen.main(["--url", self.url, "--konfiguration", str(self.tmp / "keine.json"),
                                      "--konto", "firma", *argumente])
        ausgabe = aus.getvalue() + fehler.getvalue()
        self.assertNotIn(TOKEN, ausgabe)
        self.assertNotIn(TOKEN[8:24], ausgabe)
        return code, aus.getvalue(), fehler.getvalue()

    # Req 9.1: Schlüsselbund als Standard, Token nie als Argument
    def test_token_aus_schluesselbund_ohne_wert_in_der_kommandozeile(self):
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID, "titel": "Beleg"})
        code, aus, _ = self.lauf("--konto", "firma", "zeigen", ID)
        self.assertEqual(0, code)
        self.assertEqual([["security", "find-generic-password", "-s", "urinet-archiv-lesen", "-a", "firma", "-w"]],
                         self.security)
        self.assertEqual("Bearer " + TOKEN, _Handler.anfragen[0]["kopf"]["Authorization"])
        self.assertIn('"titel": "Beleg"', aus)

    def test_konto_ist_pflicht_und_wird_gemeldet(self):
        aus, fehler = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
            code = archiv_lesen.main(["--url", self.url, "--konfiguration", str(self.tmp / "k.json"), "zeigen", ID])
        self.assertEqual(1, code)
        self.assertIn("Kein Mandant", fehler.getvalue())
        self.assertEqual([], self.security)
        self.assertEqual([], _Handler.anfragen)

        konfiguration = self.tmp / "lesen.json"
        konfiguration.write_text(json.dumps({"url": self.url, "konto": "privat"}))
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID})
        aus, fehler = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
            code = archiv_lesen.main(["--konfiguration", str(konfiguration), "zeigen", ID])
        self.assertEqual(0, code)
        self.assertEqual(["-a", "privat"], self.security[0][4:6])
        self.assertIn("Mandant «privat»", fehler.getvalue())
        self.assertIn("Mandant «firma»", self.lauf("zeigen", ID)[2])

    def test_dienstname_konfigurierbar(self):
        _Handler.routen["/api/v1/dokumentarten"] = _json([])
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID})
        self.assertEqual(0, self.lauf("--dienst", "anderer-dienst", "zeigen", ID)[0])
        self.assertEqual("anderer-dienst", self.security[0][3])

    def test_kein_eintrag_im_schluesselbund_und_keine_datei(self):
        self.schluesselbund = (44, b"")
        code, _, fehler = self.lauf("zeigen", ID)
        self.assertEqual(1, code)
        self.assertIn("Kein Token im Schlüsselbund", fehler)
        self.assertEqual([], _Handler.anfragen)

    def test_rueckfall_datei_mit_rechten_600(self):
        self.schluesselbund = (44, b"")
        datei = self.tmp / "lesen-token"
        datei.write_text(TOKEN + "\n")
        datei.chmod(0o600)
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID})
        self.assertEqual(0, self.lauf("--token-datei", str(datei), "zeigen", ID)[0])
        self.assertEqual([], self.security)
        self.assertEqual("Bearer " + TOKEN, _Handler.anfragen[0]["kopf"]["Authorization"])

    def test_rueckfall_datei_mit_falschen_rechten_bricht_ab(self):
        datei = self.tmp / "lesen-token"
        datei.write_text(TOKEN)
        for rechte in (0o644, 0o640, 0o604):
            with self.subTest(rechte=oct(rechte)):
                datei.chmod(rechte)
                code, _, fehler = self.lauf("--token-datei", str(datei), "zeigen", ID)
                self.assertEqual(1, code)
                self.assertIn("chmod 600", fehler)
        self.assertEqual([], _Handler.anfragen)

    def test_standard_rueckfall_wenn_schluesselbund_fehlt(self):
        self.schluesselbund = (44, b"")
        datei = self.tmp / "fehlt"
        datei.write_text(TOKEN)
        datei.chmod(0o644)
        code, _, fehler = self.lauf("zeigen", ID)
        self.assertEqual(1, code)
        self.assertIn("für andere lesbar", fehler)

    def test_konfiguration_nur_erlaubte_schluessel(self):
        for daten in ({"url": self.url, "token": TOKEN}, {"url": self.url, "konto": "firma", "bearer": TOKEN},
                      {"url": self.url, "konto": "firma", TOKEN: "x"}, {"url": self.url, "konto": ["firma"]}):
            with self.subTest(schluessel=sorted(daten)[0][:5]):
                konfiguration = self.tmp / "lesen.json"
                konfiguration.write_text(json.dumps(daten))
                aus, fehler = io.StringIO(), io.StringIO()
                with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
                    code = archiv_lesen.main(["--konfiguration", str(konfiguration), "zeigen", ID])
                self.assertEqual(1, code)
                self.assertNotIn(TOKEN[8:24], aus.getvalue() + fehler.getvalue())
        self.assertEqual([], self.security)
        self.assertEqual([], _Handler.anfragen)

    def test_token_datei_als_symlink_abgelehnt(self):
        echt = self.tmp / "echt"
        echt.write_text(TOKEN)
        echt.chmod(0o600)
        verweis = self.tmp / "verweis"
        verweis.symlink_to(echt)
        code, _, fehler = self.lauf("--token-datei", str(verweis), "zeigen", ID)
        self.assertEqual(1, code)
        self.assertIn("Symlink", fehler)
        self.assertEqual([], _Handler.anfragen)

    def test_kein_argument_und_keine_umgebungsvariable_fuer_das_token(self):
        hilfe = archiv_lesen.parser().format_help()
        self.assertNotIn("--token ", hilfe)
        quelltext = SKRIPT.read_text(encoding="utf-8")
        self.assertNotIn("os.environ", quelltext)
        self.assertNotIn("getenv", quelltext)

    # Req 9.3: Suchen, Metadaten, Datei
    def test_suchen_volltext_mit_seite(self):
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [
            {"id": ID, "datum": "2026-11-30", "art": "EINGANGSRECHNUNG", "titel": "Strom\x1b[31m", "status":
             "EINGANGSKORB"}], "gesamt": 41, "seite": 1, "groesse": 20})
        code, aus, _ = self.lauf("suchen", "Strom", "--seite", "2", "--art", "EINGANGSRECHNUNG")
        self.assertEqual(0, code)
        self.assertIn("41 Treffer, Seite 2", aus)
        self.assertNotIn("keine Treffer auf dieser Seite", aus)
        self.assertIn("Strom [ungeprüft]", aus)
        self.assertNotIn("\x1b", aus)
        pfad = _Handler.anfragen[0]["pfad"]
        self.assertIn("q=Strom", pfad)
        self.assertIn("seite=1", pfad)
        self.assertIn("art=EINGANGSRECHNUNG", pfad)
        self.assertNotIn("modus", pfad)

    def test_partner_verwendet_feldbeschraenkten_endpunkt_und_json(self):
        kontakt = {
            "id": ID,
            "name": "Probe AG",
            "vorname": None,
            "uid": "CHE123456789",
            "ort": "Seedorf",
            "kategorie": "Kunde",
        }
        _Handler.routen["/api/v1/kontakte/treffer"] = _json([kontakt])
        code, aus, _ = self.lauf("partner", "Probe AG", "--json")
        self.assertEqual(0, code)
        self.assertEqual([kontakt], json.loads(aus))
        self.assertIn("suche=Probe+AG", _Handler.anfragen[0]["pfad"])
        self.assertNotIn("q=", _Handler.anfragen[0]["pfad"])

    def test_suchen_seite_eins_ist_die_erste_seite(self):
        # Befund: «--seite 1» ging als seite=1 (zweite Seite der API) und zeigte «1 Treffer, Seite 1» ohne Zeile.
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [{"id": ID, "titel": "Rechnung"}], "gesamt": 1,
                                                     "seite": 0, "groesse": 20})
        code, aus, _ = self.lauf("suchen", "Rechnung", "--seite", "1")
        self.assertEqual(0, code)
        self.assertIn("seite=0", _Handler.anfragen[0]["pfad"])
        self.assertIn("1 Treffer, Seite 1", aus)
        self.assertIn(ID, aus)
        code, aus, _ = self.lauf("suchen", "Rechnung")
        self.assertNotIn("seite=", _Handler.anfragen[1]["pfad"])
        self.assertIn("1 Treffer, Seite 1", aus)

    def test_suchen_leere_seite_mit_hinweis(self):
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [], "gesamt": 1, "seite": 1, "groesse": 20})
        code, aus, _ = self.lauf("suchen", "Rechnung", "--seite", "2")
        self.assertEqual(0, code)
        self.assertIn("1 Treffer, Seite 2", aus)
        self.assertIn("keine Treffer auf dieser Seite", aus)
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [], "gesamt": 0, "seite": 0, "groesse": 20})
        code, aus, _ = self.lauf("suchen", "nichts")
        self.assertNotIn("keine Treffer auf dieser Seite", aus)

    def test_suchen_seite_unter_eins_abgelehnt(self):
        for wert in ("0", "-1", "x"):
            with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                archiv_lesen.parser().parse_args(["suchen", "x", "--seite", wert])

    def test_ausgabe_ohne_zeilenumbruch_und_richtungszeichen(self):
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [
            {"id": ID, "titel": "Rech\nnung\t\u202egnunhcer\u2066x\u2069", "art": "A\r\nB"}],
            "gesamt": 1, "seite": 0})
        code, aus, _ = self.lauf("suchen", "x")
        self.assertEqual(0, code)
        self.assertEqual(2, len(aus.splitlines()))
        for zeichen in ("\t", "\r", "\u202e", "\u2066", "\u2069"):
            self.assertNotIn(zeichen, aus)
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID, "titel": "a\u202bb\u2067c"})
        code, aus, _ = self.lauf("zeigen", ID)
        self.assertIn('"titel": "abc"', aus)

    def test_suchen_hybrid(self):
        _Handler.routen["/api/v1/dokumente"] = _json({"treffer": [], "gesamt": 0, "seite": 0, "groesse": 30,
                                                     "modus": "hybrid"})
        code, aus, _ = self.lauf("suchen", "Versicherung Auto", "--hybrid", "--json")
        self.assertEqual(0, code)
        self.assertEqual("hybrid", json.loads(aus)["modus"])
        self.assertIn("modus=hybrid", _Handler.anfragen[0]["pfad"])

    def test_suchen_hybrid_ohne_blaettern(self):
        code, _, fehler = self.lauf("suchen", "x", "--hybrid", "--seite", "1")
        self.assertEqual(1, code)
        self.assertIn("ohne Blättern", fehler)
        self.assertEqual([], _Handler.anfragen)

    def test_zeigen_lehnt_ungueltige_id_ab(self):
        code, _, fehler = self.lauf("zeigen", "../protokoll")
        self.assertEqual(1, code)
        self.assertIn("keine Dokument-ID", fehler)
        self.assertEqual([], _Handler.anfragen)

    def test_holen_streamt_auf_datei_ohne_ueberschreiben(self):
        _Handler.routen[f"/api/v1/dokumente/{ID}/datei"] = (200, {
            "Content-Type": "application/pdf",
            "Content-Disposition": 'attachment; filename="../../boese.pdf"'}, PDF)
        ziel = self.tmp / "beleg.pdf"
        code, aus, _ = self.lauf("holen", ID, "--ziel", str(ziel))
        self.assertEqual(0, code)
        self.assertEqual(PDF, ziel.read_bytes())
        anfrage = _Handler.anfragen[0]
        self.assertIn("variante=pdfa", anfrage["pfad"])
        self.assertIn("ansicht=download", anfrage["pfad"])
        self.assertEqual("application/octet-stream", anfrage["kopf"]["Accept"])

        ziel.write_bytes(b"alt")
        code, _, fehler = self.lauf("holen", ID, "--variante", "original", "--ziel", str(ziel))
        self.assertEqual(1, code)
        self.assertIn("--ueberschreiben", fehler)
        self.assertEqual(b"alt", ziel.read_bytes())
        self.assertIn("variante=original", _Handler.anfragen[1]["pfad"])

        self.assertEqual(0, self.lauf("holen", ID, "--ziel", str(ziel), "--ueberschreiben")[0])
        self.assertEqual(PDF, ziel.read_bytes())

        ordner = self.tmp / "ordner"
        ordner.mkdir()
        self.assertEqual(0, self.lauf("holen", ID, "--ziel", str(ordner))[0])
        self.assertEqual(["boese.pdf"], sorted(p.name for p in ordner.iterdir()))
        self.assertEqual([], [p for p in self.tmp.iterdir() if p.name.startswith(".archiv-lesen-")])
        self.assertNotIn(TOKEN.encode(), (ordner / "boese.pdf").read_bytes())

    def test_holen_dateiname_ohne_pfad_traversal(self):
        faelle = (('attachment; filename="../../../etc/passwd"', "passwd"),
                  ('attachment; filename="/tmp/abs.pdf"', "abs.pdf"),
                  ('attachment; filename="a/../../b.pdf"', "b.pdf"),
                  ("attachment; filename*=UTF-8''..%2F..%2Fkodiert.pdf", "kodiert.pdf"),
                  ('attachment; filename="..\\..\\win.pdf"', "win.pdf"),
                  ('attachment; filename=".."', ID + ".pdf"),
                  ('attachment; filename="...."', ID + ".pdf"),
                  ("attachment", ID + ".pdf"))
        for kopf, erwartet in faelle:
            with self.subTest(kopf=kopf):
                ordner = Path(tempfile.mkdtemp(dir=self.tmp))
                _Handler.routen[f"/api/v1/dokumente/{ID}/datei"] = (
                    200, {"Content-Type": "application/pdf", "Content-Disposition": kopf}, PDF)
                self.assertEqual(0, self.lauf("holen", ID, "--ziel", str(ordner))[0])
                self.assertEqual([erwartet], [p.name for p in ordner.iterdir()])
        self.assertFalse((self.tmp.parent / "kodiert.pdf").exists())

    def test_holen_lehnt_adresse_statt_stream_ab(self):
        _Handler.routen[f"/api/v1/dokumente/{ID}/datei"] = _json({"url": "https://speicher.example/x"})
        ziel = self.tmp / "x.pdf"
        code, _, fehler = self.lauf("holen", ID, "--ziel", str(ziel))
        self.assertEqual(1, code)
        self.assertIn("Stream", fehler)
        self.assertFalse(ziel.exists())

    def test_holen_nicht_ins_repository(self):
        code, _, fehler = self.lauf("holen", ID, "--ziel", str(SKRIPT.parent / "beleg.pdf"))
        self.assertEqual(1, code)
        self.assertIn("Repository", fehler)
        self.assertEqual([], _Handler.anfragen)

    # Req 9.2: Fehler ohne Token, keine Weiterleitung, nur https
    def test_fehlercodes(self):
        for status, text in ((401, "ungültig, abgelaufen oder widerrufen"), (403, "nicht stellen"),
                             (404, "Nicht gefunden")):
            with self.subTest(status=status):
                _Handler.routen["/api/v1/dokumente/" + ID] = _json(
                    {"fehlercode": "X", "detail": "Bearer " + TOKEN}, status=status)
                code, aus, fehler = self.lauf("zeigen", ID)
                self.assertEqual(1, code)
                self.assertIn(text, fehler)
                self.assertIn(f"HTTP {status}", fehler)
                self.assertEqual("", aus)

    def test_fehlertext_des_servers_ohne_token(self):
        _Handler.routen["/api/v1/dokumente/" + ID] = _json(
            {"fehlercode": "ANFRAGE_UNGUELTIG", "detail": f"Token {TOKEN} Authorization: Bearer {TOKEN}"}, status=400)
        code, _, fehler = self.lauf("zeigen", ID)
        self.assertEqual(1, code)
        self.assertIn("ANFRAGE_UNGUELTIG", fehler)

    def test_429_meldet_retry_after(self):
        _Handler.routen["/api/v1/dokumente"] = _json({"fehlercode": "ZU_VIELE_ANFRAGEN"}, status=429,
                                                     **{"Retry-After": "17"})
        code, _, fehler = self.lauf("suchen", "Strom")
        self.assertEqual(archiv_lesen.EXIT_ZU_VIELE, code)
        self.assertIn("Erneut versuchen in 17 Sekunden", fehler)
        self.assertIn("ZU_VIELE_ANFRAGEN", fehler)

    def test_weiterleitungen_aller_art_werden_nicht_verfolgt(self):
        _Handler.routen["/fremd"] = _json({"id": ID})
        for status in (301, 302, 303, 307, 308):
            with self.subTest(status=status):
                _Handler.routen["/api/v1/dokumente/" + ID] = (status, {"Location": self.url + "/fremd"}, b"")
                code, _, fehler = self.lauf("zeigen", ID)
                self.assertEqual(1, code)
                self.assertIn(f"Weiterleitung (HTTP {status})", fehler)
        self.assertEqual([], [a for a in _Handler.anfragen if a["pfad"] == "/fremd"])

    def test_proxy_aus_der_umgebung_wird_nicht_verwendet(self):
        proxy = ThreadingHTTPServer(("127.0.0.1", 0), _Proxy)
        threading.Thread(target=proxy.serve_forever, daemon=True).start()
        self.addCleanup(proxy.server_close)
        self.addCleanup(proxy.shutdown)
        adresse = f"http://127.0.0.1:{proxy.server_address[1]}"
        _Proxy.anfragen = []
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"id": ID})
        umgebung = {name: adresse for name in ("http_proxy", "HTTP_PROXY", "https_proxy", "HTTPS_PROXY",
                                               "all_proxy", "ALL_PROXY")}
        with mock.patch.dict(os.environ, umgebung):
            os.environ.pop("no_proxy", None)
            os.environ.pop("NO_PROXY", None)
            self.assertEqual(0, self.lauf("zeigen", ID)[0])
        self.assertEqual([], _Proxy.anfragen)
        self.assertEqual(1, len(_Handler.anfragen))

    def test_ungueltige_adresse_und_nicht_erreichbar(self):
        for url in ("http://127.0.0.1:99999", "http://127.0.0.1:abc", "http://[::1", "https://archiv.example:-1"):
            with self.subTest(url=url):
                code, _, fehler = self._ohne_lauf(url)
                self.assertEqual(1, code)
                self.assertIn("Adresse", fehler)
        frei = ThreadingHTTPServer(("127.0.0.1", 0), _Handler)
        port = frei.server_address[1]
        frei.server_close()
        code, _, fehler = self._ohne_lauf(f"http://127.0.0.1:{port}")
        self.assertEqual(1, code)
        self.assertIn("nicht erreichbar", fehler)

    def test_ungueltige_antwort_des_servers(self):
        with mock.patch.object(archiv_lesen.urllib.request.OpenerDirector, "open",
                               side_effect=archiv_lesen.http.client.BadStatusLine("x")):
            code, _, fehler = self.lauf("zeigen", ID)
        self.assertEqual(1, code)
        self.assertIn("nicht erreichbar", fehler)

    def _ohne_lauf(self, url):
        aus, fehler = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
            code = archiv_lesen.main(["--url", url, "--konfiguration", str(self.tmp / "k.json"), "--konto", "firma",
                                      "zeigen", ID])
        self.assertNotIn(TOKEN, aus.getvalue() + fehler.getvalue())
        return code, aus.getvalue(), fehler.getvalue()

    def test_weiterleitung_wird_nicht_verfolgt(self):
        _Handler.routen["/api/v1/dokumente/" + ID] = (302, {"Location": self.url + "/fremd"}, b"")
        _Handler.routen["/fremd"] = _json({"id": ID})
        for befehl in (["zeigen", ID], ["holen", ID, "--ziel", str(self.tmp / "w.pdf")]):
            if befehl[0] == "holen":
                _Handler.routen[f"/api/v1/dokumente/{ID}/datei"] = (
                    302, {"Location": "https://speicher.example/x"}, b"")
            code, _, fehler = self.lauf(*befehl)
            self.assertEqual(1, code)
            self.assertIn("Weiterleitung", fehler)
        self.assertEqual([], [a for a in _Handler.anfragen if a["pfad"] == "/fremd"])
        self.assertFalse((self.tmp / "w.pdf").exists())

    def test_nur_https_ausser_localhost(self):
        for url in ("http://archiv.example", "http://192.0.2.10:8080", "ftp://127.0.0.1",
                    "http://localhost.evil.example", "http://127.0.0.1@evil.example", "http://127.0.0.1.evil.example",
                    "http://evil.example#@127.0.0.1", "http://evil.example\\@127.0.0.1", "http://local host",
                    "https://nutzer:pw@archiv.example", "https://archiv.example/?x=1", "archiv.example"):
            with self.subTest(url=url):
                aus, fehler = io.StringIO(), io.StringIO()
                with contextlib.redirect_stdout(aus), contextlib.redirect_stderr(fehler):
                    code = archiv_lesen.main(["--url", url, "--konfiguration", str(self.tmp / "k.json"), "zeigen",
                                              ID])
                self.assertEqual(1, code)
                self.assertIn("nicht erlaubt", fehler.getvalue())
        self.assertEqual([], self.security)
        for url in ("http://localhost:1", "http://127.0.0.1:1", "http://[::1]:1", "https://archiv.example"):
            with self.subTest(url=url):
                self.assertTrue(archiv_lesen.adresse_pruefen(url))

    def test_tls_pruefung_immer_an(self):
        oeffner = archiv_lesen._oeffner()
        https = [h for h in oeffner.handlers if isinstance(h, archiv_lesen.urllib.request.HTTPSHandler)]
        self.assertEqual(1, len(https))
        kontext = https[0]._context
        self.assertEqual(archiv_lesen.ssl.CERT_REQUIRED, kontext.verify_mode)
        self.assertTrue(kontext.check_hostname)

    def test_nur_standardbibliothek(self):
        baum = ast.parse(SKRIPT.read_text(encoding="utf-8"))
        module = {alias.name.split(".")[0] for knoten in ast.walk(baum) if isinstance(knoten, ast.Import)
                  for alias in knoten.names}
        module |= {knoten.module.split(".")[0] for knoten in ast.walk(baum)
                   if isinstance(knoten, ast.ImportFrom) and knoten.module}
        self.assertEqual(set(), module - set(sys.stdlib_module_names) - {"__future__"})

    def test_geheimnis_ohne_wert_in_repr(self):
        geheimnis = archiv_lesen._Geheimnis(TOKEN)
        self.assertNotIn(TOKEN, repr(geheimnis) + str(geheimnis) + f"{geheimnis}")

    def test_als_eigener_prozess_ohne_token_in_ausgabe(self):
        datei = self.tmp / "lesen-token"
        datei.write_text(TOKEN)
        datei.chmod(0o600)
        _Handler.routen["/api/v1/dokumente/" + ID] = _json({"detail": TOKEN}, status=401)
        ergebnis = subprocess.Popen([sys.executable, "-I", str(SKRIPT), "--url", self.url, "--konfiguration",
                                     str(self.tmp / "k.json"), "--konto", "firma", "--token-datei", str(datei),
                                     "zeigen", ID],
                                    stdout=subprocess.PIPE, stderr=subprocess.PIPE, env={"PATH": os.defpath})
        aus, fehler = ergebnis.communicate(timeout=60)
        self.assertEqual(1, ergebnis.returncode)
        self.assertIn("HTTP 401", fehler.decode())
        self.assertNotIn(TOKEN.encode(), aus + fehler)


if __name__ == "__main__":
    unittest.main()
