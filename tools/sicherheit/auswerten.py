#!/usr/bin/env python3
"""Wertet die Ergebnisse des Sicherheits-Laufs aus (Spec 13, Req 4.1 bis 4.5).

Das Repository ist öffentlich, also auch die Logs, Zusammenfassungen und Artefakte des Workflows. Die Ausgabe nennt
darum nur Zählungen je Stufe, nie Pakete, Versionen, Kennungen, Dateien oder Zeilen. Einzelheiten zeigt nur der
lokale Aufruf mit --details; sie gehören in den privaten Befundordner, nie ins Repo (Entscheid Fabian 07.12.2026).

Aufrufe:
  auswerten.py abhaengigkeiten <osv.json> ...   rot bei Stufe «hoch» oder «kritisch»
  auswerten.py images <image-NAME.json> ...     rot bei Stufe «hoch» oder «kritisch», ausser eine gültige Ausnahme in
                                                ausnahmen-images.toml deckt die Meldung und es gibt keine Korrektur
  auswerten.py semgrep <semgrep.json>           rot bei einem Treffer einer eigenen Regel mit Schweregrad ERROR
  auswerten.py spotbugs <spotbugsXml.xml> ...   rot bei einer Meldung mit Rang 1 bis 4
  auswerten.py ausnahmen <osv-scanner.toml>     rot, wenn eine Ausnahme ohne Ablaufdatum oder Grund ist
  auswerten.py ausnahmen-images <datei.toml>    rot, wenn eine Ausnahme unvollständig, doppelt oder zu weit gefasst ist
"""

import argparse
import json
import os
import re
import sys
import tomllib
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import date, datetime
from pathlib import Path

STUFEN = ("kritisch", "hoch", "mittel", "tief", "ohne Bewertung")
RAENGE = (("Rang 1–4", 1, 4), ("Rang 5–9", 5, 9), ("Rang 10–14", 10, 14), ("Rang 15–20", 15, 20))
EIGENE_REGEL = "archiv-"
IMAGES = ("api", "api-werkzeuge", "sftp", "db", "kc")
AUSNAHMEN_IMAGES = Path(__file__).resolve().parent / "ausnahmen-images.toml"
AUSNAHME_FELDER = {"image", "paket", "id", "bis", "grund"}
KENNUNG = re.compile(r"[A-Z][A-Za-z0-9]*(-[A-Za-z0-9]+)+")


def stufe(cvss):
    """Stufe aus dem höchsten CVSS-Wert, den OSV-Scanner je Lücke meldet (max_severity, Text oder leer)."""
    try:
        wert = float(cvss)
    except (TypeError, ValueError):
        return "ohne Bewertung"
    if wert >= 9.0:
        return "kritisch"
    if wert >= 7.0:
        return "hoch"
    if wert >= 4.0:
        return "mittel"
    if wert > 0:
        return "tief"
    return "ohne Bewertung"


def abhaengigkeiten(dateien):
    """Lücken je Stufe; eine Gruppe von OSV-Scanner (Kennung mit Aliasen) zählt einmal je Paket."""
    zaehler, details = Counter(), []
    for datei in dateien:
        with open(datei, encoding="utf-8") as f:
            daten = json.load(f)
        for ergebnis in daten.get("results") or []:
            for paket in ergebnis.get("packages") or []:
                for gruppe in paket.get("groups") or []:
                    s = stufe(gruppe.get("max_severity"))
                    zaehler[s] += 1
                    p = paket.get("package", {})
                    details.append((s, p.get("name"), p.get("version"), ",".join(gruppe.get("ids") or []),
                                    (ergebnis.get("source") or {}).get("path")))
    rot = zaehler["kritisch"] + zaehler["hoch"] > 0
    return {s: zaehler[s] for s in STUFEN}, rot, details


# Sprachpakete, die das Betriebssystem installiert (z. B. python3-pil aus apt): Die Distribution bessert sie nach, ohne
# die Version anzuheben, und meldet die Lücken unter ihrem eigenen Ökosystem, das der Lauf schon zählt.
OS_PFADE = ("/usr/lib/python3/dist-packages/", "usr/lib/python3/dist-packages/")


def oekosystem_norm(oekosystem):
    """«Ubuntu:24.04:LTS» in den Datensätzen entspricht «Ubuntu:24.04» beim installierten Paket."""
    return oekosystem[:-4] if oekosystem.endswith(":LTS") else oekosystem


def korrektur(paket, gruppe, lueckenliste, quelle=""):
    """«Korrektur», «ohne Korrektur» oder «über Betriebssystem» für eine Lücke eines installierten Pakets.

    Massgeblich sind die Einträge «affected» im selben Ökosystem samt Version (z. B. «Debian:13», «Ubuntu:24.04»): Die
    Datensätze nennen auch Korrekturen anderer Versionen (Debian 12 und 14, Ubuntu 26.04, Ubuntu Pro), die dem Image
    nichts nützen. Nennt ein Datensatz andere Versionen derselben Distribution, aber nicht die eigene, gibt es für sie
    keine Korrektur. Nennt er keine Version der Distribution (oder ein Ökosystem ohne Version wie PyPI ohne Eintrag),
    gilt die Lücke als korrigierbar, damit nichts still grün bleibt.
    """
    p = paket.get("package") or {}
    oekosystem, name = p.get("ecosystem") or "", p.get("name")
    if oekosystem == "PyPI" and str(quelle).startswith(OS_PFADE):
        return "über Betriebssystem"
    nach_id = {v.get("id"): v for v in lueckenliste}
    eintraege = [a for i in gruppe.get("ids") or [] for a in (nach_id.get(i) or {}).get("affected") or []]
    eigene = [a for a in eintraege if oekosystem_norm((a.get("package") or {}).get("ecosystem") or "") == oekosystem]
    gleicher_name = [a for a in eigene if (a.get("package") or {}).get("name") == name]
    passend = gleicher_name or eigene
    if passend:
        hat_fix = any("fixed" in ereignis for a in passend for bereich in a.get("ranges") or []
                      for ereignis in bereich.get("events") or [])
        return "Korrektur" if hat_fix else "ohne Korrektur"
    familie = oekosystem.split(":", 1)[0]
    andere_version = ":" in oekosystem and any(
        ((a.get("package") or {}).get("ecosystem") or "").split(":", 1)[0] == familie for a in eintraege)
    return "ohne Korrektur" if andere_version else "Korrektur"


def lade_ausnahmen_images(datei):
    """Ausnahmen als {(Image, Paket, Kennung): Ablaufdatum}; ValueError bei einem unvollständigen oder weiten Eintrag."""
    with open(datei, "rb") as f:
        daten = tomllib.load(f)
    if set(daten) != {"ausnahmen"}:
        raise ValueError("erwartet wird nur die Liste «ausnahmen»")
    ergebnis = {}
    for nr, e in enumerate(daten["ausnahmen"], 1):
        if set(e) != AUSNAHME_FELDER:
            raise ValueError(f"Ausnahme {nr}: genau die Felder {', '.join(sorted(AUSNAHME_FELDER))}")
        if e["image"] not in IMAGES:
            raise ValueError(f"Ausnahme {nr}: unbekanntes Image")
        if type(e["bis"]) is not date:
            raise ValueError(f"Ausnahme {nr}: «bis» ist kein Datum")
        if not KENNUNG.fullmatch(e["id"]) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9.+:/_-]*", e["paket"]):
            raise ValueError(f"Ausnahme {nr}: Kennung und Paket einzeln und ohne Platzhalter")
        if not e["grund"].strip():
            raise ValueError(f"Ausnahme {nr}: Grund fehlt")
        schluessel = (e["image"], e["paket"], e["id"])
        if schluessel in ergebnis:
            raise ValueError(f"Ausnahme {nr}: doppelt")
        ergebnis[schluessel] = e["bis"]
    return ergebnis


def images(dateien, ausnahmen_datei=AUSNAHMEN_IMAGES, heute=None):
    """Lücken der Images je Stufe; rot bei jeder Lücke «hoch» oder «kritisch», die keine Ausnahme deckt.

    Eine Ausnahme gilt für genau ein Image, ein Paket und eine Kennung, bis und mit Ablaufdatum und nur, solange es keine
    Korrektur gibt. Fasst OSV-Scanner mehrere Kennungen zu einer Lücke zusammen, muss jede davon ausgenommen sein. Der
    Name des Images stammt aus dem Dateinamen (image-NAME.json); ohne bekannten Namen gilt keine Ausnahme.
    """
    heute = heute or date.today()
    gueltig = {k for k, bis in lade_ausnahmen_images(ausnahmen_datei).items() if heute <= bis}
    zaehler, art, details, getroffen, geprueft = Counter(), Counter(), [], set(), set()
    for datei in dateien:
        image = Path(datei).stem.removeprefix("image-")
        geprueft.add(image)
        with open(datei, encoding="utf-8") as f:
            daten = json.load(f)
        for ergebnis in daten.get("results") or []:
            quelle = (ergebnis.get("source") or {}).get("path") or ""
            for paket in ergebnis.get("packages") or []:
                p = paket.get("package", {})
                for gruppe in paket.get("groups") or []:
                    s = stufe(gruppe.get("max_severity"))
                    zaehler[s] += 1
                    k = korrektur(paket, gruppe, paket.get("vulnerabilities") or [], quelle)
                    schluessel = {(image, p.get("name"), i) for i in gruppe.get("ids") or []}
                    getroffen |= schluessel & gueltig
                    if k == "ohne Korrektur" and schluessel and schluessel <= gueltig:
                        k = "angenommen"
                    if s in ("kritisch", "hoch"):
                        art[k] += 1
                    details.append((s, k, image, p.get("ecosystem"), p.get("name"), p.get("version"),
                                    ",".join(gruppe.get("ids") or [])))
    zahlen = {s: zaehler[s] for s in STUFEN}
    zahlen["hoch/kritisch mit Korrektur"] = art["Korrektur"]
    zahlen["hoch/kritisch ohne Korrektur, nicht angenommen"] = art["ohne Korrektur"]
    zahlen["hoch/kritisch ohne Korrektur, befristet angenommen"] = art["angenommen"]
    zahlen["hoch/kritisch in Sprachpaketen des Betriebssystems"] = art["über Betriebssystem"]
    zahlen["Ausnahmen ohne Treffer (entfernen)"] = len({k for k in gueltig if k[0] in geprueft} - getroffen)
    return zahlen, art["Korrektur"] + art["ohne Korrektur"] > 0, details


def semgrep(datei):
    """Eigene Regeln je Schweregrad und Sicherheitsregeln des Regelwerks je Schweregrad; Ladefehler zählen mit."""
    with open(datei, encoding="utf-8") as f:
        daten = json.load(f)
    eigene, fremde, details = Counter(), Counter(), []
    for treffer in daten.get("results") or []:
        regel = treffer.get("check_id", "")
        extra = treffer.get("extra") or {}
        grad = extra.get("severity", "?")
        if regel.rsplit(".", 1)[-1].startswith(EIGENE_REGEL):
            eigene[grad] += 1
        elif (extra.get("metadata") or {}).get("category") == "security":
            fremde[grad] += 1
        else:
            continue
        details.append((grad, regel, treffer.get("path"), (treffer.get("start") or {}).get("line")))
    fehler = len(daten.get("errors") or [])
    zahlen = {f"eigene Regeln {g}": eigene[g] for g in ("ERROR", "WARNING", "INFO")}
    zahlen.update({f"Regelwerk {g}": fremde[g] for g in ("ERROR", "WARNING", "INFO")})
    zahlen["Ladefehler"] = fehler
    return zahlen, eigene["ERROR"] > 0 or fehler > 0, details


def spotbugs(dateien):
    """Meldungen der Kategorie SECURITY je Ranggruppe (SpotBugs: 1 = am gefährlichsten)."""
    zaehler, details = Counter(), []
    for datei in dateien:
        for bug in ET.parse(datei).getroot().iter("BugInstance"):
            rang = int(bug.get("rank", "20"))
            for name, von, bis in RAENGE:
                if von <= rang <= bis:
                    zaehler[name] += 1
            klasse = bug.find("Class")
            details.append((rang, bug.get("type"), klasse.get("classname") if klasse is not None else None))
    return {name: zaehler[name] for name, _, _ in RAENGE}, zaehler["Rang 1–4"] > 0, details


def ausnahmen(datei, heute=None):
    """Jede Ausnahme braucht Kennung, Ablaufdatum (ignoreUntil) und Grund (reason)."""
    with open(datei, "rb") as f:
        daten = tomllib.load(f)
    eintraege = daten.get("IgnoredVulns") or []
    heute = heute or datetime.now().astimezone()
    fehlerhaft, abgelaufen = 0, 0
    for e in eintraege:
        bis = e.get("ignoreUntil")
        if not e.get("id") or not str(e.get("reason", "")).strip() or bis is None:
            fehlerhaft += 1
            continue
        if isinstance(bis, datetime):
            if bis.tzinfo is None:
                bis = bis.astimezone()
            if bis < heute:
                abgelaufen += 1
    zahlen = {"Ausnahmen": len(eintraege), "ohne Ablaufdatum oder Grund": fehlerhaft, "abgelaufen": abgelaufen}
    return zahlen, fehlerhaft > 0, []


def ausnahmen_images(datei, heute=None):
    """Zählt die Ausnahmen der Images; ein ungültiger Eintrag ist rot (Platzhalter gibt es nicht)."""
    eintraege = lade_ausnahmen_images(datei)
    je_image = Counter(image for image, _, _ in eintraege)
    zahlen = {f"Ausnahmen {image}": je_image[image] for image in IMAGES}
    zahlen["abgelaufen"] = sum(bis < (heute or date.today()) for bis in eintraege.values())
    return zahlen, False, []


def ausgeben(titel, zahlen, rot, details, mit_details):
    zeilen = [f"### {titel}: {'rot' if rot else 'grün'}", "", "| Zählung | Anzahl |", "| --- | --- |"]
    zeilen += [f"| {k} | {v} |" for k, v in zahlen.items()]
    text = "\n".join(zeilen) + "\n"
    print(text)
    zusammenfassung = os.environ.get("GITHUB_STEP_SUMMARY")
    if zusammenfassung:
        with open(zusammenfassung, "a", encoding="utf-8") as f:
            f.write(text + "\n")
    if mit_details:
        if os.environ.get("GITHUB_ACTIONS") == "true":
            sys.exit("--details ist in GitHub Actions gesperrt: Die Logs des öffentlichen Repos sind öffentlich.")
        for zeile in sorted(details, key=str):
            print("  ", *zeile)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("art", choices=("abhaengigkeiten", "images", "semgrep", "spotbugs", "ausnahmen", "ausnahmen-images"))
    parser.add_argument("dateien", nargs="+")
    parser.add_argument("--details", action="store_true", help="nur lokal: Einzelheiten ausgeben")
    args = parser.parse_args(argv)
    if args.art == "abhaengigkeiten":
        titel, ergebnis = "Abhängigkeiten", abhaengigkeiten(args.dateien)
    elif args.art == "images":
        titel, ergebnis = "Images", images(args.dateien)
    elif args.art == "semgrep":
        titel, ergebnis = "Semgrep", semgrep(args.dateien[0])
    elif args.art == "spotbugs":
        titel, ergebnis = "SpotBugs mit FindSecBugs", spotbugs(args.dateien)
    elif args.art == "ausnahmen-images":
        titel, ergebnis = "Ausnahmen der Images", ausnahmen_images(args.dateien[0])
    else:
        titel, ergebnis = "Ausnahmen", ausnahmen(args.dateien[0])
    zahlen, rot, details = ergebnis
    ausgeben(titel, zahlen, rot, details, args.details)
    return 1 if rot else 0


if __name__ == "__main__":
    sys.exit(main())
