import http.client
import io
import json
import stat
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

from tools.probelauf import stapelprotokoll_exportieren as export

STAPEL_ID = "2ebd02d3-a0a5-4d9f-91f7-f7e448ab8401"
PROTOKOLL = b'{"stapel":{"status":"GETRENNT"},"dokumente":[]}'


class Antwort:
    status = 200

    def __init__(self, inhalt):
        self._inhalt = io.BytesIO(inhalt)

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self._inhalt.close()

    def read(self, groesse=-1):
        return self._inhalt.read(groesse)


class Oeffner:
    def __init__(self, antwort=None, fehler=None):
        self.antwort = antwort
        self.fehler = fehler
        self.anfragen = []

    def open(self, anfrage, timeout):
        self.anfragen.append((anfrage, timeout))
        if self.fehler:
            raise self.fehler
        return self.antwort


@pytest.fixture
def einrichtung(tmp_path, monkeypatch):
    ordner = tmp_path / "urinet-archiv-probelauf"
    ordner.mkdir()
    (ordner / export.MARKER).write_text("generator\n", encoding="utf-8")
    token_datei = tmp_path / "token"
    token_datei.write_text("token-aus-datei\n", encoding="utf-8")
    token_datei.chmod(stat.S_IRUSR | stat.S_IWUSR)
    monkeypatch.setattr(export, "AUSGABEORDNER", ordner)
    monkeypatch.setattr(export, "TOKEN_DATEI", token_datei)
    oeffner = Oeffner(Antwort(PROTOKOLL))
    monkeypatch.setattr(export, "_OEFFNER", oeffner)
    return ordner, token_datei, oeffner


def test_export_schreibt_json_lokal_und_nutzt_token_aus_datei(einrichtung, monkeypatch):
    ordner, _, oeffner = einrichtung
    monkeypatch.setenv("ARCHIV_TOKEN", "token-aus-umgebung")
    monkeypatch.setenv("ARCHIV_TOKEN_DATEI", "/tmp/anderes-token")

    ziel = export.exportieren("https://archiv.example", STAPEL_ID)

    assert ziel == ordner / "stapelprotokoll.json"
    assert json.loads(ziel.read_text(encoding="utf-8")) == {"stapel": {"status": "GETRENNT"}, "dokumente": []}
    anfrage, timeout = oeffner.anfragen[0]
    assert anfrage.full_url == f"https://archiv.example/api/v1/stapel/{STAPEL_ID}"
    assert anfrage.get_header("Authorization") == "Bearer token-aus-datei"
    assert timeout == 120


def test_token_datei_mit_unsicheren_rechten_wird_abgewiesen(einrichtung, capsys):
    _, token_datei, oeffner = einrichtung
    token_datei.chmod(stat.S_IRUSR | stat.S_IWUSR | stat.S_IRGRP)

    ergebnis = export.main(["--basis-url", "https://archiv.example", "--stapel-id", STAPEL_ID])

    assert ergebnis == 2
    assert "Token-Datei ist für andere lesbar" in capsys.readouterr().err
    assert not oeffner.anfragen


@pytest.mark.parametrize(
    "token",
    [
        "datei-geheim\nzweite-zeile\n",
        "datei-geheim mit-leerzeichen\n",
        "datei-geheim\rzweite-zeile\n",
        "datei-geheim-é\n",
    ],
)
def test_token_datei_muss_eine_ascii_zeile_sein_und_inhalt_bleibt_geheim(einrichtung, capsys, token):
    _, token_datei, oeffner = einrichtung
    token_datei.write_bytes(token.encode("utf-8"))

    ergebnis = export.main(["--basis-url", "https://archiv.example", "--stapel-id", STAPEL_ID])

    fehler = capsys.readouterr().err
    assert ergebnis == 2
    assert "genau eine Zeile druckbares ASCII ohne Leerzeichen" in fehler
    assert "datei-geheim" not in fehler
    assert "zweite-zeile" not in fehler
    assert "mit-leerzeichen" not in fehler
    assert not oeffner.anfragen


def test_weiterleitung_wird_mit_dem_echten_oeffner_nicht_verfolgt(monkeypatch):
    class Weiterleitung(BaseHTTPRequestHandler):
        def do_GET(self):
            self.server.anfragen += 1
            self.send_response(302)
            self.send_header("Location", "/ziel")
            self.end_headers()

        def log_message(self, *_):
            pass

    server = ThreadingHTTPServer(("127.0.0.1", 0), Weiterleitung)
    server.anfragen = 0
    threading.Thread(target=server.serve_forever, daemon=True).start()
    monkeypatch.setenv("http_proxy", "http://127.0.0.1:1")
    url = f"http://127.0.0.1:{server.server_address[1]}/protokoll"
    try:
        with pytest.raises(ValueError, match="Weiterleitung"):
            export._protokoll_abrufen(url, "token")
    finally:
        server.shutdown()
        server.server_close()
    assert server.anfragen == 1


def test_http_protokollfehler_ergibt_feste_meldung(einrichtung):
    _, _, oeffner = einrichtung
    oeffner.fehler = http.client.RemoteDisconnected("verdeckte HTTP-Details")

    with pytest.raises(ValueError, match="HTTP-Antwort ist unvollständig") as fehler:
        export._protokoll_abrufen("https://archiv.example/api/v1/stapel", "token")

    assert "verdeckte HTTP-Details" not in str(fehler.value)
    assert len(oeffner.anfragen) == 1


def test_teildatei_wird_nach_schreibfehler_entfernt(einrichtung, monkeypatch):
    ordner, _, _ = einrichtung
    ziel = ordner / "stapelprotokoll.json"
    echtes_oeffnen = type(ziel).open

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
        if pfad == ziel and mode == "xb":
            return Schreibfehler(datei)
        return datei

    monkeypatch.setattr(type(ziel), "open", open_mit_schreibfehler)

    with pytest.raises(ValueError, match="Speicherplatz"):
        export.exportieren("https://archiv.example", STAPEL_ID)

    assert not ziel.exists()


@pytest.mark.parametrize(
    ("basis_url", "stapel_id"),
    [
        ("http://archiv.example", STAPEL_ID),
        ("https://benutzer:geheim@archiv.example", STAPEL_ID),
        ("https://archiv.example?token=geheim", STAPEL_ID),
        ("https://archiv.example", "nicht-eine-uuid"),
    ],
)
def test_ungueltige_parameter_werden_vor_dem_abruf_abgewiesen(einrichtung, basis_url, stapel_id):
    _, _, oeffner = einrichtung

    with pytest.raises(ValueError):
        export.exportieren(basis_url, stapel_id)

    assert not oeffner.anfragen


def test_bestehende_ausgabe_wird_nicht_ueberschrieben(einrichtung):
    ordner, _, oeffner = einrichtung
    vorhandene_datei = ordner / "stapelprotokoll.json"
    vorhandene_datei.write_text("bestehend", encoding="utf-8")

    with pytest.raises(ValueError, match="existiert bereits"):
        export.exportieren("https://archiv.example", STAPEL_ID)

    assert vorhandene_datei.read_text(encoding="utf-8") == "bestehend"
    assert not oeffner.anfragen
