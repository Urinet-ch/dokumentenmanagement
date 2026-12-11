"""Tests für tools/archiv_client.py (Req 11.4, 11.5, 11.9) gegen einen lokalen HTTP-Server; nur synthetische Daten.

Aufruf: python3 -m unittest tools/test_archiv_client.py
"""

from __future__ import annotations

import http.client
import json
import os
import socket
import sys
import tempfile
import threading
import unittest
from contextlib import redirect_stderr, redirect_stdout
from email.parser import BytesParser
from email.policy import HTTP
from io import StringIO
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))

import archiv_client  # noqa: E402
from tools.probelauf import stapelprotokoll_exportieren as stapelprotokoll_export  # noqa: E402

TOKEN = "urn_probe_token"


class _Archiv(BaseHTTPRequestHandler):
    antworten: list[tuple[int, dict]] = []
    empfangen: list[dict] = []
    weitergeleitet: list[dict] = []
    quellenanfragen: list[dict] = []
    vorhandene_pruefsummen: set[str] = set()
    lauf_zaehler = {"neu": 0, "dublettePruefsumme": 0, "fehler": 0}
    lauf_id = "865335ab-8ea9-4c50-a1dd-ff7c2748e3ee"

    def do_GET(self):
        self.weitergeleitet.append({"pfad": self.path, "token": self.headers["Authorization"]})
        self.send_response(200)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_POST(self):
        laenge = int(self.headers["Content-Length"])
        roh = self.rfile.read(laenge)
        if self.path == "/api/v1/dokumente/pruefsummen":
            anfrage = json.loads(roh.decode("utf-8"))
            self.quellenanfragen.append({"pfad": self.path, "token": self.headers["Authorization"],
                                         "inhalt": anfrage})
            vorhanden = sorted(set(anfrage["sha256"]) & self.vorhandene_pruefsummen)
            self._antwort(200, {"vorhanden": vorhanden})
            return
        if self.path.startswith("/api/v1/quellen/") and self.path.endswith("/laeufe"):
            inhalt = json.loads(roh.decode("utf-8"))
            self.quellenanfragen.append({"pfad": self.path, "token": self.headers["Authorization"],
                                         "inhalt": inhalt})
            self._antwort(201, {"id": self.lauf_id, "status": "LAEUFT"})
            return
        if self.path.endswith("/abschliessen"):
            inhalt = json.loads(roh.decode("utf-8"))
            self.quellenanfragen.append({"pfad": self.path, "token": self.headers["Authorization"],
                                         "inhalt": inhalt})
            zaehler = inhalt.get("zaehler") or {
                "gefunden": self.lauf_zaehler["neu"] + self.lauf_zaehler["dublettePruefsumme"]
                + self.lauf_zaehler["fehler"] + inhalt.get("uebersprungen", 0),
                "neu": self.lauf_zaehler["neu"],
                "dublettePruefsumme": self.lauf_zaehler["dublettePruefsumme"],
                "dubletteFachlich": 0,
                "uebersprungen": inhalt.get("uebersprungen", 0),
                "fehler": self.lauf_zaehler["fehler"],
            }
            self._antwort(200, {"id": self.lauf_id, "status": "FERTIG", "zaehler": zaehler})
            return
        nachricht = BytesParser(policy=HTTP).parsebytes(
            f"Content-Type: {self.headers['Content-Type']}\r\n\r\n".encode("ascii") + roh)
        teile = {teil.get_param("name", header="content-disposition"): teil for teil in nachricht.iter_parts()}
        if self.path == "/api/v1/dokumente/generator":
            auftrag = {
                "pfad": self.path,
                "token": self.headers["Authorization"],
                "dateiname": teile["datei"].get_filename(),
                "pdf": teile["datei"].get_payload(decode=True),
                "metadaten": json.loads(teile["metadaten"].get_payload(decode=True).decode("utf-8")),
                "quelllauf": (teile["quelllauf"].get_payload(decode=True).decode("ascii")
                              if "quelllauf" in teile else None),
            }
        else:
            auftrag = {
                "pfad": self.path,
                "token": self.headers["Authorization"],
                "dateiname": teile["dateien"].get_filename(),
                "pdf": teile["dateien"].get_payload(decode=True),
                "quelllauf": teile["quelllauf"].get_payload(decode=True).decode("ascii"),
            }
        self.empfangen.append(auftrag)
        status, inhalt = self.antworten.pop(0)
        ergebnisse = inhalt if isinstance(inhalt, list) else inhalt.get("ergebnisse", [])
        if self.path == "/api/v1/dokumente" and ergebnisse:
            for ergebnis in ergebnisse:
                statusname = ergebnis.get("status")
                if statusname == "NEU":
                    self.lauf_zaehler["neu"] += 1
                elif statusname == "DUBLETTE":
                    self.lauf_zaehler["dublettePruefsumme"] += 1
                elif statusname == "ABGELEHNT":
                    self.lauf_zaehler["fehler"] += 1
        self._antwort(status, inhalt)

    def _antwort(self, status: int, inhalt: dict | list):
        daten = json.dumps(inhalt).encode("utf-8")
        self.send_response(status)
        if isinstance(inhalt, dict) and "Location" in inhalt:
            self.send_header("Location", inhalt["Location"])
        self.send_header("Content-Type", "application/json" if status < 400 else "application/problem+json")
        self.send_header("Content-Length", str(len(daten)))
        self.end_headers()
        self.wfile.write(daten)

    def log_message(self, *argumente):
        pass


class ArchivClientTest(unittest.TestCase):

    def setUp(self):
        self.ordner = Path(tempfile.mkdtemp(prefix="archiv-client-")).resolve()
        token = self.ordner / "token"
        token.write_text(TOKEN + "\n", encoding="utf-8")
        token.chmod(0o600)
        self.umgebung = {k: os.environ.get(k) for k in ("ARCHIV_TOKEN_DATEI", "ARCHIV_URL")}
        os.environ["ARCHIV_TOKEN_DATEI"] = str(token)
        os.environ.pop("ARCHIV_URL", None)
        _Archiv.antworten = []
        _Archiv.empfangen = []
        _Archiv.weitergeleitet = []
        _Archiv.quellenanfragen = []
        _Archiv.vorhandene_pruefsummen = set()
        _Archiv.lauf_zaehler = {"neu": 0, "dublettePruefsumme": 0, "fehler": 0}
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), _Archiv)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.ausgabe = self.ordner / "ausgabe"
        self.ausgabe.mkdir()
        self.stderr = sys.stderr
        sys.stderr = open(os.devnull, "w")

    def tearDown(self):
        sys.stderr.close()
        sys.stderr = self.stderr
        self.server.shutdown()
        self.server.server_close()
        for name, wert in self.umgebung.items():
            if wert is None:
                os.environ.pop(name, None)
            else:
                os.environ[name] = wert
        for pfad in sorted(self.ordner.rglob("*"), reverse=True):
            pfad.rmdir() if pfad.is_dir() else pfad.unlink()
        self.ordner.rmdir()

    def pdf(self, name: str) -> Path:
        pfad = self.ausgabe / name
        pfad.write_bytes(b"%PDF-1.4\n% synthetisch " + name.encode("ascii") + b"\n%%EOF\n")
        return pfad

    def rechnung_gen(self, name: str, *, pdf_name: str | None = None, metadaten: dict | None = None) -> Path:
        pdf_name = pdf_name or name.removesuffix(".json") + ".pdf"
        self.pdf(pdf_name)
        json_datei = self.ausgabe / name
        json_datei.write_text(json.dumps({
            "pdf": pdf_name,
            "metadaten": metadaten or self.metadaten("2026-901"),
        }), encoding="utf-8")
        return json_datei

    @staticmethod
    def metadaten(belegnummer: str) -> dict:
        return {"art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnüng", "datum": "2026-03-10",
                "partner": {"crmId": "K-PROBE"},
                "finanz": {"belegnummer": belegnummer, "richtung": "EINNAHME", "betrag": "1.00", "waehrung": "CHF"}}

    def unerreichbar(self) -> str:
        with socket.socket() as frei:
            frei.bind(("127.0.0.1", 0))
            return f"http://127.0.0.1:{frei.getsockname()[1]}"

    def test_req_11_12_ersetzt_zeichen_nach_req_3_10_im_dateinamen(self):
        faelle = {
            "Rechnung\u202efdp.pdf": "Rechnung_fdp.pdf",
            "a\u2028b\u2029c.pdf": "a_b_c.pdf",
            "a\tb\r\n\x7f.pdf": "a_b___.pdf",
            "a\udcffb.pdf": "a_b.pdf",
            "a\u200bb\ufeff.pdf": "a_b_.pdf",
            'Zitat "x".pdf': "Zitat _x_.pdf",
            "Team \U0001F468\u200d\U0001F4BB \u05e9\u05dc\u05d5\u05dd.pdf":
                "Team \U0001F468\u200d\U0001F4BB \u05e9\u05dc\u05d5\u05dd.pdf",
            "Rechnung_2026-901.pdf": "Rechnung_2026-901.pdf",
        }
        for name, erwartet in faelle.items():
            with self.subTest(name=ascii(name)):
                self.assertEqual(erwartet, archiv_client._dateiname(name))

    def test_req_11_12_sendet_den_bereinigten_dateinamen(self):
        _Archiv.antworten = [(202, {"id": "d-1", "status": "NEU"})]
        pdf = self.ausgabe / "Rechnung\u202efdp.pdf"
        pdf.write_bytes(b"%PDF-1.4\n% synthetisch\n%%EOF\n")

        archiv_client.archivieren(pdf, self.metadaten("2026-902"), url=self.url)

        self.assertEqual("Rechnung_fdp.pdf", _Archiv.empfangen[0]["dateiname"])

    def test_req_11_4_sendet_pdf_und_metadaten_mit_einer_zeile(self):
        _Archiv.antworten = [(202, {"id": "d-1", "status": "NEU"})]
        pdf = self.pdf("rechnung-2026-901.pdf")

        ergebnis = archiv_client.archivieren(pdf, self.metadaten("2026-901"), url=self.url)

        self.assertEqual(("ANGENOMMEN", "d-1", "NEU"), (ergebnis.zustand, ergebnis.id, ergebnis.status))
        anfrage = _Archiv.empfangen[0]
        self.assertEqual("/api/v1/dokumente/generator", anfrage["pfad"])
        self.assertEqual(f"Bearer {TOKEN}", anfrage["token"])
        self.assertEqual("rechnung-2026-901.pdf", anfrage["dateiname"])
        self.assertEqual(pdf.read_bytes(), anfrage["pdf"])
        self.assertEqual(self.metadaten("2026-901"), anfrage["metadaten"])
        self.assertTrue(pdf.is_file())

    def test_req_11_8_vorhandenes_dokument_gilt_als_erfolg(self):
        _Archiv.antworten = [(200, {"id": "d-1", "status": "ARCHIVIERT"})]

        ergebnis = archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertEqual(("VORHANDEN", "d-1"), (ergebnis.zustand, ergebnis.id))

    def test_nachlauf_sendet_json_zuordnung_und_quelllauf_ohne_dateien_zu_verschieben(self):
        self.rechnung_gen("erste.json", metadaten=self.metadaten("2026-901"))
        self.rechnung_gen("zweite.json", metadaten=self.metadaten("2026-902"))
        self.rechnung_gen("dritte.json", metadaten=self.metadaten("2026-903"))
        _Archiv.antworten = [
            (202, {"id": "d-1", "status": "NEU"}),
            (200, {"id": "d-2", "status": "ARCHIVIERT"}),
            (409, {"fehlercode": "BELEGNUMMER_VERGEBEN", "detail": "Bereits vergeben."}),
        ]

        ergebnis = archiv_client.nachlauf(self.ausgabe, quelllauf=_Archiv.lauf_id, url=self.url)

        self.assertEqual({"gefunden": 3, "neu": 1, "schonVorhanden": 2, "fehler": 0}, ergebnis["anzahl"])
        self.assertEqual(["NEU", "SCHON_VORHANDEN", "SCHON_VORHANDEN"],
                         [eintrag["status"] for eintrag in ergebnis["ergebnisse"]])
        self.assertEqual(3, len(_Archiv.empfangen))
        self.assertTrue(all(anfrage["quelllauf"] == _Archiv.lauf_id for anfrage in _Archiv.empfangen))
        self.assertTrue(all((self.ausgabe / f"{name}.pdf").is_file()
                            for name in ("erste", "zweite", "dritte")))
        self.assertFalse((self.ausgabe / archiv_client.KONFLIKT).exists())

    def test_nachlauf_zaehlt_fehler_und_gibt_bei_abbruch_den_zwischenstand_aus(self):
        self.rechnung_gen("erste.json", metadaten=self.metadaten("2026-901"))
        self.rechnung_gen("zweite.json", metadaten=self.metadaten("2026-902"))
        self.rechnung_gen("dritte.json", metadaten=self.metadaten("2026-903"))
        _Archiv.antworten = [
            (202, {"id": "d-1", "status": "NEU"}),
            (422, {"fehlercode": "PFLICHTFELD_FEHLT", "felder": ["betrag"]}),
        ]
        os.environ["ARCHIV_URL"] = self.url
        ausgabe = StringIO()
        fehlerausgabe = StringIO()

        with redirect_stdout(ausgabe), redirect_stderr(fehlerausgabe):
            status = archiv_client.main(["nachlauf", "--rechnungen", str(self.ausgabe)])

        zwischenstand = json.loads(ausgabe.getvalue())
        self.assertEqual(1, status)
        self.assertEqual({"gefunden": 2, "neu": 1, "schonVorhanden": 0, "fehler": 1},
                         zwischenstand["anzahl"])
        self.assertEqual(["NEU", "FEHLER"], [eintrag["status"] for eintrag in zwischenstand["ergebnisse"]])
        self.assertEqual(2, len(_Archiv.empfangen))
        self.assertIn("PFLICHTFELD_FEHLT", fehlerausgabe.getvalue())

    def test_nachlauf_trocken_prueft_pruefsummen_und_sendet_nichts(self):
        self.rechnung_gen("rechnung.json")
        pdf = self.ausgabe / "rechnung.pdf"
        _Archiv.vorhandene_pruefsummen = {archiv_client._sha256(pdf)}

        ergebnis = archiv_client.nachlauf(self.ausgabe, trocken=True, url=self.url)

        self.assertEqual({"gefunden": 1, "neu": 0, "schonVorhanden": 1, "fehler": 0}, ergebnis["anzahl"])
        self.assertEqual("SCHON_VORHANDEN", ergebnis["ergebnisse"][0]["status"])
        self.assertEqual([], _Archiv.empfangen)
        self.assertEqual(["/api/v1/dokumente/pruefsummen"],
                         [anfrage["pfad"] for anfrage in _Archiv.quellenanfragen])

    def test_nachlauf_bricht_bei_fehlenden_json_feldern_vor_dem_senden_ab(self):
        (self.ausgabe / "unvollstaendig.json").write_text(json.dumps({"pdf": "fehlt.pdf"}), encoding="utf-8")

        with self.assertRaisesRegex(archiv_client.ArchivFehler, "fehlende JSON-Felder: metadaten"):
            archiv_client.nachlauf(self.ausgabe, url=self.url)

        self.assertEqual([], _Archiv.empfangen)

    def test_nachlauf_verhindert_pdf_pfade_ausserhalb_des_ausgabeordners(self):
        ausserhalb = self.ordner / "ausserhalb.pdf"
        ausserhalb.write_bytes(b"%PDF-1.4\n% synthetisch\n%%EOF\n")
        (self.ausgabe / "pfad.json").write_text(json.dumps({
            "pdf": "../ausserhalb.pdf",
            "metadaten": self.metadaten("2026-901"),
        }), encoding="utf-8")

        with self.assertRaisesRegex(archiv_client.ArchivFehler, "muss im Ausgabeordner liegen"):
            archiv_client.nachlauf(self.ausgabe, url=self.url)

        self.assertEqual([], _Archiv.empfangen)

    def test_quelllauf_trocken_fragt_pruefsumme_ab_und_speichert_zaehler(self):
        pdf = self.pdf("probe.pdf")
        _Archiv.vorhandene_pruefsummen = {archiv_client._sha256(pdf)}

        ergebnis = archiv_client.quelle_importieren(pdf, "drive", trocken=True, url=self.url)

        self.assertEqual(_Archiv.lauf_id, ergebnis.id)
        self.assertEqual("FERTIG", ergebnis.status)
        self.assertEqual(1, ergebnis.zaehler["gefunden"])
        self.assertEqual(1, ergebnis.zaehler["dublettePruefsumme"])
        self.assertEqual(0, ergebnis.zaehler["neu"])
        self.assertEqual([], _Archiv.empfangen)
        self.assertEqual([
            "/api/v1/dokumente/pruefsummen",
            "/api/v1/quellen/drive/laeufe",
            f"/api/v1/quellen/laeufe/{_Archiv.lauf_id}/abschliessen",
        ], [anfrage["pfad"] for anfrage in _Archiv.quellenanfragen])
        self.assertEqual({"art": "TROCKEN"}, _Archiv.quellenanfragen[1]["inhalt"])
        self.assertEqual(1, _Archiv.quellenanfragen[2]["inhalt"]["zaehler"]["dublettePruefsumme"])
        self.assertTrue(all(anfrage["token"] == f"Bearer {TOKEN}" for anfrage in _Archiv.quellenanfragen))

    def test_quelllauf_echt_ordnet_upload_zu_und_zeigt_serverzaehler(self):
        _Archiv.antworten = [(202, [{"datei": "probe.pdf", "status": "NEU", "id": "d-1"}])]
        pdf = self.pdf("probe.pdf")

        ergebnis = archiv_client.quelle_importieren(pdf, "mac-ordner", url=self.url)

        self.assertEqual(1, ergebnis.zaehler["neu"])
        self.assertEqual(1, ergebnis.zaehler["gefunden"])
        self.assertEqual("/api/v1/dokumente", _Archiv.empfangen[0]["pfad"])
        self.assertEqual(_Archiv.lauf_id, _Archiv.empfangen[0]["quelllauf"])
        self.assertEqual(pdf.read_bytes(), _Archiv.empfangen[0]["pdf"])

    def test_req_11_5_ohne_archiv_ausstehend_ablegen_und_beim_naechsten_aufruf_senden(self):
        erstes = self.pdf("rechnung-2026-901.pdf")

        ergebnis = archiv_client.archivieren(erstes, self.metadaten("2026-901"), url=self.unerreichbar())

        ausstehend = self.ausgabe / "archiv-ausstehend"
        self.assertEqual("AUSSTEHEND", ergebnis.zustand)
        self.assertEqual(erstes.read_bytes(), (ausstehend / erstes.name).read_bytes())
        self.assertEqual(self.metadaten("2026-901"),
                         json.loads((ausstehend / "rechnung-2026-901.json").read_text(encoding="utf-8")))

        _Archiv.antworten = [(202, {"id": "d-1", "status": "NEU"}), (202, {"id": "d-2", "status": "NEU"})]
        ergebnis = archiv_client.archivieren(self.pdf("rechnung-2026-902.pdf"), self.metadaten("2026-902"),
                                             url=self.url)

        self.assertEqual("d-2", ergebnis.id)
        self.assertEqual(["2026-901", "2026-902"],
                         [a["metadaten"]["finanz"]["belegnummer"] for a in _Archiv.empfangen])
        self.assertEqual([], list(ausstehend.iterdir()))

    def test_req_11_5_serverfehler_gilt_als_nicht_erreichbar(self):
        _Archiv.antworten = [(503, {"fehlercode": "ABLAGE_NICHT_ERREICHBAR"})]

        ergebnis = archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertEqual("AUSSTEHEND", ergebnis.zustand)
        self.assertTrue((self.ausgabe / "archiv-ausstehend" / "r.pdf").is_file())

    def test_req_11_5_bleibt_das_archiv_weg_wird_das_neue_pdf_ohne_versuch_angehaengt(self):
        weg = self.unerreichbar()
        archiv_client.archivieren(self.pdf("a.pdf"), self.metadaten("2026-901"), url=weg)

        ergebnis = archiv_client.archivieren(self.pdf("b.pdf"), self.metadaten("2026-902"), url=weg)

        self.assertEqual("AUSSTEHEND", ergebnis.zustand)
        self.assertEqual(["a.json", "a.pdf", "b.json", "b.pdf"],
                         sorted(p.name for p in (self.ausgabe / "archiv-ausstehend").iterdir()))

    def test_req_11_9_bei_409_nach_archiv_konflikt_verschieben_und_nicht_erneut_senden(self):
        _Archiv.antworten = [(409, {"fehlercode": "BELEGNUMMER_VERGEBEN", "detail": "Die Belegnummer ist vergeben."})]
        pdf = self.pdf("rechnung-2026-901.pdf")

        ergebnis = archiv_client.archivieren(pdf, self.metadaten("2026-901"), url=self.url)

        konflikt = self.ausgabe / "archiv-konflikt" / "rechnung-2026-901.pdf"
        self.assertEqual(("KONFLIKT", konflikt), (ergebnis.zustand, ergebnis.pfad))
        self.assertIn("BELEGNUMMER_VERGEBEN", ergebnis.meldung)
        self.assertFalse(pdf.exists())
        self.assertTrue(konflikt.is_file())

        _Archiv.antworten = [(202, {"id": "d-2", "status": "NEU"})]
        archiv_client.archivieren(self.pdf("andere.pdf"), self.metadaten("2026-902"), url=self.url)

        self.assertEqual(2, len(_Archiv.empfangen))
        self.assertTrue(konflikt.is_file())

    def test_req_11_9_ausstehendes_pdf_mit_409_wandert_nach_archiv_konflikt(self):
        archiv_client.archivieren(self.pdf("a.pdf"), self.metadaten("2026-901"), url=self.unerreichbar())
        _Archiv.antworten = [(409, {"fehlercode": "BELEGNUMMER_VERGEBEN"}), (202, {"id": "d-2", "status": "NEU"})]

        archiv_client.archivieren(self.pdf("b.pdf"), self.metadaten("2026-902"), url=self.url)

        self.assertEqual([], list((self.ausgabe / "archiv-ausstehend").iterdir()))
        self.assertEqual(["a.json", "a.pdf"], sorted(p.name for p in (self.ausgabe / "archiv-konflikt").iterdir()))

    def test_req_11_6_abgelehnte_metadaten_ergeben_einen_fehler_mit_feldern(self):
        _Archiv.antworten = [(422, {"fehlercode": "PFLICHTFELD_FEHLT", "felder": ["betrag"]})]
        pdf = self.pdf("r.pdf")

        with self.assertRaises(archiv_client.ArchivFehler) as fehler:
            archiv_client.archivieren(pdf, {"art": "AUSGANGSRECHNUNG"}, url=self.url)

        self.assertEqual((422, "PFLICHTFELD_FEHLT", ["betrag"]),
                         (fehler.exception.status, fehler.exception.code, fehler.exception.felder))
        self.assertIn("PFLICHTFELD_FEHLT", str(fehler.exception))
        self.assertTrue(pdf.is_file())
        self.assertFalse((self.ausgabe / "archiv-ausstehend").exists())

    def test_http_nur_fuer_localhost_sonst_wird_nichts_gesendet(self):
        for adresse in ("http://archiv.example.ch", "ftp://127.0.0.1", "archiv.apps.urinet.ch"):
            with self.subTest(adresse=adresse), self.assertRaisesRegex(archiv_client.ArchivFehler, "https://"):
                archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=adresse)

        self.assertFalse((self.ausgabe / "archiv-ausstehend").exists())
        self.assertEqual("https://archiv.apps.urinet.ch", archiv_client._adresse(None))

    def test_weiterleitungen_folgt_der_client_nicht(self):
        _Archiv.antworten = [(302, {"Location": self.url + "/umgeleitet"})]
        pdf = self.pdf("r.pdf")

        with self.assertRaises(archiv_client.ArchivFehler) as fehler:
            archiv_client.archivieren(pdf, self.metadaten("2026-901"), url=self.url)

        self.assertEqual(302, fehler.exception.status)
        self.assertEqual([], _Archiv.weitergeleitet)
        self.assertTrue(pdf.is_file())
        self.assertFalse((self.ausgabe / "archiv-ausstehend").exists())

    def test_token_datei_muss_rechte_600_haben(self):
        Path(os.environ["ARCHIV_TOKEN_DATEI"]).chmod(0o644)

        with self.assertRaisesRegex(archiv_client.ArchivFehler, "chmod 600"):
            archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertEqual([], _Archiv.empfangen)

    def test_token_datei_muss_eine_ascii_zeile_sein_ohne_inhalt_in_fehlermeldung(self):
        geheim = "datei-geheimwert"
        Path(os.environ["ARCHIV_TOKEN_DATEI"]).write_text(f"{geheim}\nzweite-zeile\n", encoding="utf-8")

        with self.assertRaises(archiv_client.ArchivFehler) as fehler:
            archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertIn("genau eine Zeile druckbares ASCII ohne Leerzeichen", str(fehler.exception))
        self.assertNotIn(geheim, str(fehler.exception))
        self.assertNotIn("zweite-zeile", str(fehler.exception))
        self.assertEqual([], _Archiv.empfangen)

    def test_fehlermeldung_gibt_token_oder_authorization_header_nicht_aus(self):
        _Archiv.antworten = [(401, {"detail": f"Authorization: Bearer {TOKEN}"})]

        with self.assertRaises(archiv_client.ArchivFehler) as fehler:
            archiv_client.archivieren(self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertNotIn(TOKEN, str(fehler.exception))
        self.assertNotIn("Authorization: Bearer", str(fehler.exception))

    def test_lokaler_host_ignoriert_proxy_umgebung(self):
        _Archiv.antworten = [(201, {"id": "d-1", "status": "NEU"})]

        class FalscherOeffner:
            def open(self, *_argumente, **_benannt):
                raise AssertionError("Der globale Proxy-Öffner darf für lokale Adressen nicht verwendet werden.")

        with patch.object(archiv_client, "_OEFFNER", FalscherOeffner()), patch.dict(os.environ, {
            "http_proxy": "http://127.0.0.1:1",
            "HTTP_PROXY": "http://127.0.0.1:1",
            "no_proxy": "",
            "NO_PROXY": "",
        }):
            ergebnis = archiv_client.archivieren(
                self.pdf("r.pdf"), self.metadaten("2026-901"), url=self.url)

        self.assertEqual("ANGENOMMEN", ergebnis.zustand)
        self.assertEqual(1, len(_Archiv.empfangen))


class StapelprotokollExportTest(unittest.TestCase):

    def setUp(self):
        self.ordner = Path(tempfile.mkdtemp(prefix="stapelprotokoll-export-"))
        self.zielordner = self.ordner / "urinet-archiv-probelauf"
        self.zielordner.mkdir()
        (self.zielordner / stapelprotokoll_export.MARKER).write_text("generator\n", encoding="utf-8")
        self.token_datei = self.ordner / "token"
        self.token_datei.write_text("testzugriffstoken\n", encoding="ascii")
        self.token_datei.chmod(0o600)
        self.patches = [
            patch.object(stapelprotokoll_export, "AUSGABEORDNER", self.zielordner),
            patch.object(stapelprotokoll_export, "TOKEN_DATEI", self.token_datei),
        ]
        for item in self.patches:
            item.start()

        class AntwortHandler(BaseHTTPRequestHandler):
            def do_GET(handler):
                handler.server.anfragen += 1
                status = getattr(handler.server, "status", 200)
                handler.send_response(status)
                if status == 302:
                    handler.send_header("Location", "/ziel")
                handler.send_header("Content-Type", "application/json")
                handler.send_header("Content-Length", str(len(handler.server.inhalt)))
                handler.end_headers()
                handler.wfile.write(handler.server.inhalt)

            def log_message(self, *_):
                pass

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), AntwortHandler)
        self.server.anfragen = 0
        self.server.status = 200
        self.server.inhalt = b'{"stapel":{"status":"GETRENNT"}}'
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}/api/v1/stapel"

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        for item in self.patches:
            item.stop()
        for pfad in sorted(self.ordner.rglob("*"), reverse=True):
            pfad.rmdir() if pfad.is_dir() else pfad.unlink()
        self.ordner.rmdir()

    def test_lokaler_oeffner_ignoriert_proxy_und_verfolgt_keine_weiterleitung(self):
        class FalscherOeffner:
            def open(self, *_argumente, **_benannt):
                raise AssertionError("Der globale Proxy-Öffner darf für lokale Adressen nicht verwendet werden.")

        with patch.object(stapelprotokoll_export, "_OEFFNER", FalscherOeffner()), patch.dict(os.environ, {
            "http_proxy": "http://127.0.0.1:1",
            "HTTP_PROXY": "http://127.0.0.1:1",
            "no_proxy": "",
            "NO_PROXY": "",
        }):
            self.assertEqual(
                self.server.inhalt,
                stapelprotokoll_export._protokoll_abrufen(self.url, "testzugriffstoken"),
            )
            self.server.status = 302
            with self.assertRaisesRegex(ValueError, "Weiterleitung"):
                stapelprotokoll_export._protokoll_abrufen(self.url, "testzugriffstoken")
        self.assertEqual(2, self.server.anfragen)

    def test_ungültiges_tokenformat_gibt_keinen_dateiinhalt_aus(self):
        geheim = "datei-geheimwert"
        self.token_datei.write_text(f"{geheim}\nzweite-zeile\n", encoding="utf-8")

        with self.assertRaises(ValueError) as fehler:
            stapelprotokoll_export._token_lesen()

        self.assertNotIn(geheim, str(fehler.exception))
        self.assertNotIn("zweite-zeile", str(fehler.exception))

    def test_http_protokollfehler_zeigt_keine_http_details(self):
        class Oeffner:
            def open(self, *_args, **_kwargs):
                raise http.client.RemoteDisconnected("verdeckte HTTP-Details")

        with patch.object(stapelprotokoll_export, "_OEFFNER", Oeffner()):
            with self.assertRaises(ValueError) as fehler:
                stapelprotokoll_export._protokoll_abrufen("https://archiv.example/stapel", "token")

        self.assertNotIn("verdeckte HTTP-Details", str(fehler.exception))

    def test_teildatei_wird_nach_schreibfehler_entfernt(self):
        ziel = self.zielordner / "stapelprotokoll.json"
        echtes_oeffnen = Path.open

        class Schreibfehler:
            def __init__(self, datei):
                self.datei = datei

            def __enter__(self):
                return self

            def __exit__(self, *argumente):
                self.datei.__exit__(*argumente)

            def write(self, inhalt):
                self.datei.write(inhalt[:4])
                raise OSError("disk full")

        def open_mit_schreibfehler(pfad, mode="r", *argumente, **benannt):
            datei = echtes_oeffnen(pfad, mode, *argumente, **benannt)
            if pfad.resolve() == ziel.resolve() and mode == "xb":
                return Schreibfehler(datei)
            return datei

        with patch.object(Path, "open", new=open_mit_schreibfehler), \
                patch.object(stapelprotokoll_export, "_protokoll_abrufen", return_value=b'{"stapel":{}}'):
            with self.assertRaisesRegex(ValueError, "Speicherplatz"):
                stapelprotokoll_export.exportieren("https://archiv.example", "2ebd02d3-a0a5-4d9f-91f7-f7e448ab8401")

        self.assertFalse(ziel.exists())


if __name__ == "__main__":
    unittest.main()
