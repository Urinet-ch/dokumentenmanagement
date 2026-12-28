"""Lesende Teilprüfungen der freigegebenen Compose-Dienste."""

import ipaddress
import json
import os
import re
import stat
import subprocess
import time
from fractions import Fraction
from pathlib import Path

FELDER = (
    '{"user":{{json .Config.User}},"running":{{json .State.Running}},'
    '"networks":{{json .NetworkSettings.Networks}},'
    '"ports":{{json .HostConfig.PortBindings}},"published":{{json .NetworkSettings.Ports}},'
    '"publish_all":{{json .HostConfig.PublishAllPorts}},'
    '"readonly":{{json .HostConfig.ReadonlyRootfs}},'
    '"cap_drop":{{json .HostConfig.CapDrop}},"cap_add":{{json .HostConfig.CapAdd}},'
    '"security":{{json .HostConfig.SecurityOpt}},'
    '"memory":{{json .HostConfig.Memory}},"nano":{{json .HostConfig.NanoCpus}},'
    '"period":{{json .HostConfig.CpuPeriod}},"quota":{{json .HostConfig.CpuQuota}},'
    '"pids":{{json .HostConfig.PidsLimit}},"privileged":{{json .HostConfig.Privileged}},'
    '"network_mode":{{json .HostConfig.NetworkMode}},"mounts":{{json .Mounts}}}'
)
NAME = re.compile(r"^[a-zA-Z0-9_-]+$")
ALIAS = r"""(?:[a-zA-Z0-9_.-]+|'[a-zA-Z0-9_.-]+'|"[a-zA-Z0-9_.-]+")"""
RELEVANT = {"user", "read_only", "cap_drop", "cap_add", "security_opt", "mem_limit",
            "cpus", "pids_limit", "secrets", "networks", "ports"}


class NichtPruefbar(Exception):
    pass


def compose_lesen(pfad: Path) -> dict:
    """Liest nur die einfachen, hier verwendeten Compose-Felder; anderes bleibt offen."""
    dienste = {}
    netze = {}
    bereich = dienst = feld = netz = None
    netzoptionen = set()
    alias_liste = False
    alias_block = False
    projekt = False
    try:
        zeilen = pfad.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeError) as exc:
        raise NichtPruefbar from exc
    for zeile in zeilen:
        if not zeile.strip() or zeile.lstrip().startswith("#"):
            continue
        if "\t" in zeile:
            raise NichtPruefbar
        tiefe = len(zeile) - len(zeile.lstrip())
        text = zeile.strip()
        if alias_liste and tiefe <= 8:
            raise NichtPruefbar("Aliasliste ist leer.")
        if tiefe <= 8:
            alias_block = False
        if tiefe == 0:
            if text == "name: archiv":
                projekt = True
            bereich = text[:-1] if text.endswith(":") else None
            dienst = feld = netz = None
        elif bereich == "services" and tiefe == 2:
            if not text.endswith(":") or not NAME.fullmatch(text[:-1]) or text[:-1] in dienste:
                raise NichtPruefbar
            dienst = text[:-1]
            dienste[dienst] = {}
        elif bereich == "services" and dienst and tiefe == 4:
            netz = None
            schluessel, trenn, wert = text.partition(":")
            feld = schluessel if trenn and schluessel in RELEVANT else None
            if feld:
                if feld in dienste[dienst]:
                    raise NichtPruefbar
                wert = wert.strip()
                if feld in {"secrets", "networks", "ports"}:
                    if wert:
                        raise NichtPruefbar
                    dienste[dienst][feld] = []
                elif feld in {"cap_drop", "cap_add", "security_opt"}:
                    if not (wert.startswith("[") and wert.endswith("]")):
                        raise NichtPruefbar
                    dienste[dienst][feld] = [x.strip().strip("\"'") for x in wert[1:-1].split(",") if x.strip()]
                else:
                    dienste[dienst][feld] = wert.strip("\"'")
        elif bereich == "services" and dienst and feld in {"secrets", "networks", "ports"}:
            if feld == "networks":
                if tiefe == 6:
                    match = re.fullmatch(r"([a-zA-Z0-9_-]+):\s*(\{\})?", text)
                    if not match or match.group(1) in dienste[dienst][feld]:
                        raise NichtPruefbar
                    netz = match.group(1) if not match.group(2) else None
                    netzoptionen = set()
                    dienste[dienst][feld].append(match.group(1))
                elif tiefe == 8 and netz:
                    key, trenn, wert = text.partition(":")
                    if not trenn or key not in {"aliases", "gw_priority", "ipv4_address"}:
                        raise NichtPruefbar("Unbekannte Netzoption.")
                    if key in netzoptionen:
                        raise NichtPruefbar("Netzoption mehrfach angegeben.")
                    netzoptionen.add(key)
                    wert = wert.strip()
                    if key == "gw_priority":
                        if not re.fullmatch(r"[+-]?[0-9]+", wert):
                            raise NichtPruefbar("Ungültige Netzoption.")
                    elif key == "ipv4_address":
                        try:
                            adresse = ipaddress.IPv4Address(wert.strip("\"'"))
                        except ipaddress.AddressValueError as exc:
                            raise NichtPruefbar("Ungültige IPv4-Netzoption.") from exc
                        dienste[dienst].setdefault("network_ipv4", {})[netz] = str(adresse)
                    elif not wert:
                        alias_liste = True
                        alias_block = True
                    elif not re.fullmatch(rf"\[\s*(?:{ALIAS}(?:\s*,\s*{ALIAS})*)?\s*\]", wert):
                        raise NichtPruefbar("Ungültige Aliasliste.")
                elif tiefe == 10 and netz and alias_block:
                    if not re.fullmatch(rf"-\s+{ALIAS}", text):
                        raise NichtPruefbar("Ungültige Aliasliste.")
                    alias_liste = False
                else:
                    raise NichtPruefbar
            else:
                if tiefe != 6:
                    raise NichtPruefbar
                match = re.fullmatch(r"-\s+([a-zA-Z0-9_-]+)", text)
                if not match:
                    raise NichtPruefbar
                dienste[dienst][feld].append(match.group(1))
        elif bereich == "networks" and tiefe == 2:
            if not text.endswith(":") or not NAME.fullmatch(text[:-1]):
                raise NichtPruefbar
            netz = text[:-1]
            if netz in netze:
                raise NichtPruefbar
            netze[netz] = {"name": None, "external": False}
        elif bereich == "networks" and netz and tiefe == 4:
            key, _, wert = text.partition(":")
            if key == "name":
                if not NAME.fullmatch(wert.strip()):
                    raise NichtPruefbar
                netze[netz]["name"] = wert.strip()
            elif key == "external":
                if wert.strip() not in ("true", "false"):
                    raise NichtPruefbar
                netze[netz]["external"] = wert.strip() == "true"
    if alias_liste or not projekt or not dienste or not netze or any("networks" not in d for d in dienste.values()):
        raise NichtPruefbar
    for soll in dienste.values():
        try:
            namen = {
                n: netze[n]["name"] or (n if netze[n]["external"] else f"archiv_{n}")
                for n in soll.get("networks", [])
            }
            soll["networks"] = {
                namen[n] for n in soll.get("networks", [])
            }
            soll["network_ipv4"] = {
                namen[n]: adresse for n, adresse in soll.get("network_ipv4", {}).items()
            }
        except KeyError as exc:
            raise NichtPruefbar from exc
    return dienste


def docker(*args: str) -> str:
    try:
        lauf = subprocess.run(["docker", *args], capture_output=True, text=True, timeout=30, check=False)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise NichtPruefbar from exc
    if lauf.returncode != 0:
        raise NichtPruefbar
    return lauf.stdout.strip()


def container(dienst: str) -> dict:
    ids = docker("ps", "-aq", "--no-trunc", "--filter", "label=com.docker.compose.project=archiv",
                 "--filter", f"label=com.docker.compose.service={dienst}").splitlines()
    if len(ids) != 1 or not re.fullmatch(r"[a-f0-9]{64}", ids[0]):
        raise NichtPruefbar
    try:
        daten = json.loads(docker("inspect", "--format", FELDER, ids[0]))
        if not isinstance(daten, dict) or daten["running"] is not True:
            raise NichtPruefbar
        return daten
    except (ValueError, KeyError, TypeError) as exc:
        raise NichtPruefbar from exc


def pruefe_felder(soll: dict, ist: dict) -> dict:
    try:
        speicher = re.fullmatch(r"([1-9][0-9]*)m", soll["mem_limit"], re.IGNORECASE)
        if not speicher:
            raise NichtPruefbar
        cpu = Fraction(soll["cpus"])
        cpu_ist = (Fraction(ist["nano"], 1_000_000_000) if ist["nano"]
                   else Fraction(ist["quota"], ist["period"]) if ist["period"] and ist["quota"] > 0
                   else Fraction(0))
        security = {x.split(":", 1)[0].split("=", 1)[0] for x in (ist["security"] or [])}
        if (not isinstance(ist["networks"], dict) or not isinstance(ist["mounts"], list)
                or not isinstance(ist["privileged"], bool) or not isinstance(ist["publish_all"], bool)
                or not isinstance(ist["network_mode"], str)
                or not isinstance(ist["published"], (dict, type(None)))):
            raise NichtPruefbar
        mount_ziel = {m["Destination"] for m in ist["mounts"] if m["Destination"].startswith("/run/secrets/")}
        secret_soll = {f"/run/secrets/{s}" for s in soll.get("secrets", [])}
        haertung = (ist["user"] == soll["user"] and
                    ist["readonly"] == (soll["read_only"] == "true") and
                    set(ist["cap_drop"] or []) == set(soll["cap_drop"]) and
                    set(ist["cap_add"] or []) == set(soll.get("cap_add", [])) and
                    security == set(soll["security_opt"]) and
                    ist["memory"] == int(speicher.group(1)) * 1024 * 1024 and cpu == cpu_ist and
                    ("pids_limit" not in soll or ist["pids"] == int(soll["pids_limit"])))
        socket = any(m.get("Source", "").endswith("/docker.sock") or
                     m.get("Destination", "").endswith("/docker.sock") for m in ist["mounts"])
        netze_ok = set(ist["networks"]) == soll["networks"]
        for netz, adresse in soll.get("network_ipv4", {}).items():
            netzwerk_ist = ist["networks"].get(netz)
            netze_ok &= isinstance(netzwerk_ist, dict) and netzwerk_ist.get("IPAddress") == adresse
        return {
            "A02-NETZE": netze_ok,
            "P-B11-04-NETZE": netze_ok,
            "A02-PORTS": (not ist["ports"] and not ist["publish_all"] and
                          not any((ist["published"] or {}).values()) and not soll.get("ports")),
            "A04": haertung,
            "A07-ZIELE": mount_ziel == secret_soll,
            "P-B11-03": not ist["privileged"] and not socket and ist["network_mode"] != "host",
        }
    except (KeyError, TypeError, ValueError, ZeroDivisionError, AttributeError) as exc:
        raise NichtPruefbar from exc


def secret_metadaten(soll: dict, ist: dict) -> list:
    """Liest ausschliesslich Dateieigenschaften der tatsächlich zugewiesenen Secrets."""
    erwartet = {f"/run/secrets/{s}" for s in soll.get("secrets", [])}
    gefunden = [m for m in ist["mounts"] if m.get("Destination", "").startswith("/run/secrets/")]
    if {m["Destination"] for m in gefunden} != erwartet:
        raise NichtPruefbar
    daten = []
    try:
        for mount in gefunden:
            eig = os.stat(mount["Source"], follow_symlinks=False)
            if not stat.S_ISREG(eig.st_mode):
                raise NichtPruefbar
            daten.append((Path(mount["Destination"]).name, eig.st_uid, eig.st_gid, stat.S_IMODE(eig.st_mode)))
    except (OSError, KeyError, TypeError) as exc:
        raise NichtPruefbar from exc
    return daten


def sicherungsartefakte(wurzel: Path, jetzt: float | None = None) -> tuple[int, int, int]:
    """Zählt Arbeitsverzeichnisse und Dateien, ohne Inhalte zu lesen."""
    jetzt = time.time() if jetzt is None else jetzt
    verzeichnisse, anzahl, aeltestes = 0, 0, 0
    try:
        if wurzel.is_symlink() or not wurzel.is_dir():
            raise NichtPruefbar
        for eintrag in wurzel.iterdir():
            if not re.fullmatch(r"\.arbeit\.[A-Za-z0-9]{8}", eintrag.name):
                continue
            if eintrag.is_symlink() or not eintrag.is_dir():
                raise NichtPruefbar
            verzeichnisse += 1
            eig = eintrag.stat(follow_symlinks=False)
            if eig.st_mtime > jetzt:
                raise NichtPruefbar
            aeltestes = max(aeltestes, int((jetzt - eig.st_mtime) // 3600))
            def fehler(exc):
                raise NichtPruefbar from exc
            for ordner, dirs, dateien in os.walk(eintrag, followlinks=False, onerror=fehler):
                for name in dirs + dateien:
                    eig = os.stat(Path(ordner) / name, follow_symlinks=False)
                    if stat.S_ISLNK(eig.st_mode):
                        raise NichtPruefbar
                    if stat.S_ISREG(eig.st_mode):
                        if eig.st_mtime > jetzt:
                            raise NichtPruefbar
                        anzahl += 1
                        aeltestes = max(aeltestes, int((jetzt - eig.st_mtime) // 3600))
    except OSError as exc:
        raise NichtPruefbar from exc
    return verzeichnisse, anzahl, aeltestes
