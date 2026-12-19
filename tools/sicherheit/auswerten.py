#!/usr/bin/env python3
"""Wertet die Ergebnisse des Sicherheits-Laufs aus (Spec 13, Req 4.1 bis 4.5).

Das Repository ist öffentlich, also auch die Logs, Zusammenfassungen und Artefakte des Workflows. Die Ausgabe nennt
darum nur Zählungen je Stufe, nie Pakete, Versionen, Kennungen, Dateien oder Zeilen. Einzelheiten zeigt nur der
lokale Aufruf mit --details; sie gehören in den privaten Befundordner, nie ins Repo (Entscheid Fabian 07.12.2026).

Aufrufe:
  auswerten.py abhaengigkeiten <osv.json> ...   rot bei Stufe «hoch» oder «kritisch» oder weniger Quellen als --quellen
  auswerten.py images <osv.json> ...            rot bei Stufe «hoch» oder «kritisch» mit verfügbarer Korrektur
  auswerten.py semgrep <semgrep.json>           rot bei einem Treffer einer eigenen Regel mit Schweregrad ERROR
  auswerten.py spotbugs <spotbugsXml.xml> ...   rot bei einer Meldung mit Rang 1 bis 4
  auswerten.py ausnahmen <osv-scanner.toml>     rot, wenn die Datei etwas anderes als vollständige, befristete
                                                Ausnahmen (IgnoredVulns) enthält

Leere Ergebnisse sind rot: OSV-Scanner läuft mit --all-packages und nennt darum auch Pakete ohne Lücke, Semgrep die
gelesenen Dateien, SpotBugs das Plugin und die Anzahl Klassen.
"""

import argparse
import json
import os
import sys
import tomllib
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import date, datetime, timedelta
from pathlib import Path

STUFEN = ("kritisch", "hoch", "mittel", "tief", "ohne Bewertung")
RAENGE = (("Rang 1–4", 1, 4), ("Rang 5–9", 5, 9), ("Rang 10–14", 10, 14), ("Rang 15–20", 15, 20))
EIGENE_REGEL = "archiv-"
FINDSECBUGS = "com.h3xstream.findsecbugs"
AUSNAHME_FELDER = {"id", "ignoreUntil", "reason"}
HOECHSTENS = timedelta(days=90)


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


def abhaengigkeiten(dateien, quellen=1):
    """Lücken je Stufe; eine Gruppe von OSV-Scanner (Kennung mit Aliasen) zählt einmal je Paket.

    Rot auch, wenn weniger Quellen mit Paketen vorliegen als erwartet: OSV-Scanner lässt leere Quellen weg.
    """
    zaehler, details, gelesen = Counter(), [], 0
    for datei in dateien:
        with open(datei, encoding="utf-8") as f:
            daten = json.load(f)
        for ergebnis in daten.get("results") or []:
            gelesen += bool(ergebnis.get("packages"))
            for paket in ergebnis.get("packages") or []:
                for gruppe in paket.get("groups") or []:
                    s = stufe(gruppe.get("max_severity"))
                    zaehler[s] += 1
                    p = paket.get("package", {})
                    details.append((s, p.get("name"), p.get("version"), ",".join(gruppe.get("ids") or []),
                                    (ergebnis.get("source") or {}).get("path")))
    rot = zaehler["kritisch"] + zaehler["hoch"] > 0 or gelesen < quellen
    zahlen = {s: zaehler[s] for s in STUFEN}
    zahlen["Quellen mit Paketen"] = gelesen
    zahlen["Quellen erwartet"] = quellen
    return zahlen, rot, details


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


def images(dateien):
    """Lücken der Images je Stufe; rot nur bei «hoch» oder «kritisch» mit verfügbarer Korrektur.

    Req 4.5, geändert 07.12.2026 (Entscheid Fabian): Lücken im Betriebssystem eines Basis-Images ohne Korrektur kann
    niemand beheben; sie werden gezählt und im Befundprozess bewertet, machen den Lauf aber nicht rot. Ihre Anzahl steht
    je Image in der Ausgabe; der Name stammt aus dem Dateinamen (image-NAME.json).
    """
    zaehler, art, offen, unbewertet, system, details = Counter(), Counter(), {}, {}, Counter(), []
    for datei in dateien:
        image = Path(datei).stem.removeprefix("image-")
        offen.setdefault(image, 0)
        unbewertet.setdefault(image, 0)
        with open(datei, encoding="utf-8") as f:
            daten = json.load(f)
        for ergebnis in daten.get("results") or []:
            quelle = (ergebnis.get("source") or {}).get("path") or ""
            for paket in ergebnis.get("packages") or []:
                system[image] += (paket.get("package") or {}).get("ecosystem", "").startswith(("Debian:", "Ubuntu:"))
                for gruppe in paket.get("groups") or []:
                    s = stufe(gruppe.get("max_severity"))
                    zaehler[s] += 1
                    k = korrektur(paket, gruppe, paket.get("vulnerabilities") or [], quelle)
                    if s in ("kritisch", "hoch"):
                        art[k] += 1
                        offen[image] += k == "ohne Korrektur"
                    unbewertet[image] += s == "ohne Bewertung" and k == "Korrektur"
                    p = paket.get("package", {})
                    details.append((s, k, p.get("ecosystem"), p.get("name"), p.get("version"),
                                    ",".join(gruppe.get("ids") or [])))
    zahlen = {s: zaehler[s] for s in STUFEN}
    zahlen["hoch/kritisch mit Korrektur"] = art["Korrektur"]
    zahlen["hoch/kritisch ohne Korrektur"] = art["ohne Korrektur"]
    zahlen.update({f"hoch/kritisch ohne Korrektur, Image {image}": anzahl for image, anzahl in offen.items()})
    zahlen["hoch/kritisch in Sprachpaketen des Betriebssystems"] = art["über Betriebssystem"]
    zahlen.update({f"ohne Bewertung mit Korrektur, Image {image}": anzahl for image, anzahl in unbewertet.items()})
    leer = sum(not system[image] for image in offen)
    zahlen["Images ohne gelesene Systempakete"] = leer
    return zahlen, art["Korrektur"] > 0 or leer > 0, details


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
    gelesen = len((daten.get("paths") or {}).get("scanned") or [])
    zahlen["gelesene Dateien"] = gelesen
    return zahlen, eigene["ERROR"] > 0 or fehler > 0 or gelesen == 0, details


def spotbugs(dateien):
    """Meldungen der Kategorie SECURITY je Ranggruppe (SpotBugs: 1 = am gefährlichsten)."""
    zaehler, details, unvollstaendig = Counter(), [], 0
    for datei in dateien:
        wurzel = ET.parse(datei).getroot()
        plugin = any(p.get("id") == FINDSECBUGS and p.get("enabled") == "true" for p in wurzel.iter("Plugin"))
        klassen = sum(int(z.get("total_classes", "0")) for z in wurzel.iter("FindBugsSummary"))
        unvollstaendig += not plugin or klassen == 0
        for bug in wurzel.iter("BugInstance"):
            rang = int(bug.get("rank", "20"))
            for name, von, bis in RAENGE:
                if von <= rang <= bis:
                    zaehler[name] += 1
            klasse = bug.find("Class")
            details.append((rang, bug.get("type"), klasse.get("classname") if klasse is not None else None))
    zahlen = {name: zaehler[name] for name, _, _ in RAENGE}
    zahlen["Berichte ohne FindSecBugs oder ohne Klassen"] = unvollstaendig
    return zahlen, zaehler["Rang 1–4"] > 0 or unvollstaendig > 0, details


def ausnahmen(datei, heute=None):
    """Nur IgnoredVulns, je mit Kennung, Ablaufdatum (ignoreUntil, höchstens 90 Tage voraus) und Grund (reason)."""
    with open(datei, "rb") as f:
        daten = tomllib.load(f)
    eintraege = daten.get("IgnoredVulns") or []
    heute = heute or datetime.now().astimezone()
    fremd = len(set(daten) - {"IgnoredVulns"})
    fehlerhaft, abgelaufen = 0, 0
    for e in eintraege:
        bis = e.get("ignoreUntil")
        if type(bis) is date:
            bis = datetime(bis.year, bis.month, bis.day)
        if set(e) != AUSNAHME_FELDER or not e["id"] or not str(e["reason"]).strip() or not isinstance(bis, datetime):
            fehlerhaft += 1
            continue
        if bis.tzinfo is None:
            bis = bis.astimezone()
        if bis > heute + HOECHSTENS:
            fehlerhaft += 1
        elif bis < heute:
            abgelaufen += 1
    zahlen = {"Ausnahmen": len(eintraege), "unvollständig oder über 90 Tage": fehlerhaft, "abgelaufen": abgelaufen,
              "andere Schlüssel": fremd}
    return zahlen, fehlerhaft + fremd > 0, []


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
    parser.add_argument("art", choices=("abhaengigkeiten", "images", "semgrep", "spotbugs", "ausnahmen"))
    parser.add_argument("dateien", nargs="+")
    parser.add_argument("--details", action="store_true", help="nur lokal: Einzelheiten ausgeben")
    parser.add_argument("--quellen", type=int, default=1, help="abhaengigkeiten: erwartete Anzahl Quellen mit Paketen")
    args = parser.parse_args(argv)
    if args.art == "abhaengigkeiten":
        titel, ergebnis = "Abhängigkeiten", abhaengigkeiten(args.dateien, args.quellen)
    elif args.art == "images":
        titel, ergebnis = "Images", images(args.dateien)
    elif args.art == "semgrep":
        titel, ergebnis = "Semgrep", semgrep(args.dateien[0])
    elif args.art == "spotbugs":
        titel, ergebnis = "SpotBugs mit FindSecBugs", spotbugs(args.dateien)
    else:
        titel, ergebnis = "Ausnahmen", ausnahmen(args.dateien[0])
    zahlen, rot, details = ergebnis
    ausgeben(titel, zahlen, rot, details, args.details)
    return 1 if rot else 0


if __name__ == "__main__":
    sys.exit(main())
