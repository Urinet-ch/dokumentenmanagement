import io
import json
import stat
import urllib.error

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


def test_weiterleitung_wird_nicht_verfolgt(einrichtung):
    _, _, oeffner = einrichtung
    oeffner.fehler = urllib.error.HTTPError("https://archiv.example", 302, "redirect", {}, None)

    with pytest.raises(ValueError, match="Weiterleitung"):
        export.exportieren("https://archiv.example", STAPEL_ID)

    assert len(oeffner.anfragen) == 1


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
