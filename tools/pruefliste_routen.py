"""Lesender Vergleich der HTTP-Routen aus Docker-Labels."""

import json
import re
from pathlib import Path

try:
    from tools import pruefliste_container as pc
except ModuleNotFoundError:
    import pruefliste_container as pc

HOST = re.compile(r"^\s*Host\(`([^`]+)`\)\s*&&\s*")
HOST_ANZAHL_SOLL = 1
TOKEN = re.compile(r"Path(?:Prefix)?\(`/[^`\s]*`\)|&&|\|\||[!()]")
ROUTER = re.compile(r"traefik\.http\.routers\.([^.]+)\.(.+)", re.IGNORECASE)
FELDER = '{"running":{{json .State.Running}},"labels":{{json .Config.Labels}}}'


def pfadausdruck(text: str) -> str:
    token = []
    pos = 0
    while pos < len(text):
        if text[pos].isspace():
            pos += 1
            continue
        match = TOKEN.match(text, pos)
        if not match:
            raise pc.NichtPruefbar
        token.append(match.group())
        pos = match.end()

    def faktor(index):
        if index >= len(token):
            raise pc.NichtPruefbar
        if token[index] == "!":
            return faktor(index + 1)
        if token[index] == "(":
            index = ausdruck(index + 1)
            if index >= len(token) or token[index] != ")":
                raise pc.NichtPruefbar
            return index + 1
        if token[index].startswith("Path"):
            return index + 1
        raise pc.NichtPruefbar

    def ausdruck(index):
        index = faktor(index)
        while index < len(token) and token[index] in ("&&", "||"):
            index = faktor(index + 1)
        return index

    if ausdruck(0) != len(token):
        raise pc.NichtPruefbar
    return "".join(token)


def soll_lesen(pfad: Path) -> dict[str, list[str]]:
    try:
        daten = json.loads(pfad.read_text(encoding="utf-8"))
        if not isinstance(daten, dict) or not daten:
            raise pc.NichtPruefbar
        for dienst, regeln in daten.items():
            if (not isinstance(dienst, str) or not pc.NAME.fullmatch(dienst)
                    or not isinstance(regeln, list) or not regeln
                    or any(not isinstance(regel, str) or pfadausdruck(regel) != regel for regel in regeln)):
                raise pc.NichtPruefbar
        return {dienst: sorted(regeln) for dienst, regeln in daten.items()}
    except (OSError, UnicodeError, ValueError, TypeError) as exc:
        raise pc.NichtPruefbar from exc


def regeln_lesen(labels: dict) -> tuple[list[str], int]:
    router = {}
    for key, wert in labels.items():
        if not isinstance(key, str) or not isinstance(wert, str):
            raise pc.NichtPruefbar
        match = ROUTER.fullmatch(key)
        if match:
            felder = router.setdefault(match.group(1).lower(), {})
            feld = match.group(2).lower()
            if feld in felder:
                raise pc.NichtPruefbar
            felder[feld] = wert
    ergebnis = []
    hosts = set()
    for felder in router.values():
        regel = felder.get("rule")
        if regel is None:
            raise pc.NichtPruefbar
        match = HOST.match(regel)
        if not match:
            raise pc.NichtPruefbar
        hosts.add(match.group(1).casefold())
        ergebnis.append(pfadausdruck(regel[match.end():]))
    return sorted(ergebnis), len(hosts)


def laufende_dienste() -> dict[str, tuple[list[str], int] | None]:
    ids = pc.docker("ps", "-q", "--no-trunc", "--filter",
                    "label=com.docker.compose.project=archiv").splitlines()
    dienste = {}
    for container_id in ids:
        if not re.fullmatch(r"[a-f0-9]{64}", container_id):
            raise pc.NichtPruefbar
        try:
            daten = json.loads(pc.docker("inspect", "--format", FELDER, container_id))
            labels = daten["labels"]
            if daten["running"] is not True or not isinstance(labels, dict):
                raise pc.NichtPruefbar
            dienst = labels["com.docker.compose.service"]
            if not isinstance(dienst, str) or not pc.NAME.fullmatch(dienst) or dienst in dienste:
                raise pc.NichtPruefbar
            try:
                dienste[dienst] = regeln_lesen(labels)
            except pc.NichtPruefbar:
                dienste[dienst] = None
        except (ValueError, KeyError, TypeError) as exc:
            raise pc.NichtPruefbar from exc
    return dienste


def pruefen(pfad: Path) -> list[str]:
    try:
        soll = soll_lesen(pfad)
        ist = laufende_dienste()
    except pc.NichtPruefbar:
        return ["S01-ROUTEN NICHT PRÜFBAR Soll=? Ist=?"]
    meldungen = []
    for dienst in sorted(soll.keys() | ist.keys()):
        erwartet = soll.get(dienst, [])
        aktuell = ist.get(dienst)
        hosts_soll = HOST_ANZAHL_SOLL if dienst in soll else 0
        if aktuell is None or (dienst in soll and not aktuell[0]):
            status, anzahl = "NICHT PRÜFBAR", "?"
            hosts_ist = "?"
        else:
            regeln, hosts_ist = aktuell
            status = "OK" if regeln == erwartet and hosts_ist == hosts_soll else "ABWEICHUNG"
            anzahl = str(len(regeln))
            hosts_ist = str(hosts_ist)
        if erwartet or aktuell is None or (aktuell and aktuell[0]):
            meldungen.append(
                f"S01-ROUTEN {dienst} {status} Soll={len(erwartet)} Ist={anzahl} "
                f"Hosts Soll={hosts_soll} Ist={hosts_ist}"
            )
    return meldungen
