"""Vergleich synthetischer Rohvorschläge mit erwartet.json, ohne Netzwerkzugriff."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import unicodedata
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
from pathlib import Path

FELDER = {
    "art": "art", "datum": "datum", "partnerName": "partner", "betrag": "betrag",
    "waehrung": "waehrung", "belegnummer": "belegnummer", "richtung": "richtung",
    "faelligkeit": "faelligkeit",
}
TEXT = set(FELDER) - {"betrag"} | {
    "titel", "partnerUid", "partnerIban", "partnerEmail", "qrReferenz", "vertraulichkeit",
}
OHNE_SICHERHEIT = {"partnerUid", "partnerIban", "partnerEmail", "qrReferenz", "tags"}
RECHTSFORMEN = set("ag gmbh sa sarl sagl kg klg verein genossenschaft stiftung ltd inc".split())


class EingabeFehler(Exception):
    pass


def _paare(paare):
    ergebnis = {}
    for key, wert in paare:
        if key in ergebnis:
            raise ValueError("Doppelter Schlüssel")
        ergebnis[key] = wert
    return ergebnis


def _json(daten):
    return json.loads(daten, parse_float=Decimal, parse_int=Decimal, object_pairs_hook=_paare,
                      parse_constant=lambda _: (_ for _ in ()).throw(ValueError()))


def _sauber(wert):
    if isinstance(wert, str):
        return len(wert) <= 1000 and not any(
            unicodedata.category(c) in {"Cc", "Cs"} for c in wert
        )
    if isinstance(wert, dict):
        return all(_sauber(k) and _sauber(v) for k, v in wert.items())
    if isinstance(wert, list):
        return all(_sauber(v) for v in wert)
    if isinstance(wert, Decimal):
        # Entspricht den Grenzen der Gleitkommazahlen im Formatleser.
        return wert.is_finite() and (wert == 0 or 0 < abs(float(wert)) < float("inf"))
    return wert is None or isinstance(wert, bool)


def _vorschlag(daten, checksumme):
    if len(daten) > 65536:
        raise ValueError()
    obj = _json(daten.decode("utf-8"))
    if (not isinstance(obj, dict) or set(obj) != {"format", "sha256", "modell", "felder"}
            or obj["format"] != "urinet-vorschlag-v1"
            or not isinstance(obj["sha256"], str)
            or not re.fullmatch(r"[0-9a-f]{64}", obj["sha256"])
            or obj["sha256"] != checksumme
            or not isinstance(obj["modell"], str) or not 1 <= len(obj["modell"]) <= 100
            or not isinstance(obj["felder"], dict) or len(obj["felder"]) > 100 or not _sauber(obj)):
        raise ValueError()
    for name, feld in obj["felder"].items():
        dynamisch = re.fullmatch(r"zusatz\.[a-z][a-z0-9_]{0,62}|klassifikationen\.[a-z][a-z0-9_]{0,39}", name)
        if (name not in TEXT | {"betrag", "tags"} and not dynamisch
                or not isinstance(feld, dict) or set(feld) - {"wert", "sicherheit"}
                or name in OHNE_SICHERHEIT and "sicherheit" in feld):
            raise ValueError()
        sicherheit, wert = feld.get("sicherheit"), feld.get("wert")
        if sicherheit is not None and (not isinstance(sicherheit, Decimal) or not 0 <= sicherheit <= 1):
            raise ValueError()
        if wert is None:
            continue
        if name in TEXT and (not isinstance(wert, str)
                             or len(wert) > (500 if name == "titel" else 200 if name == "partnerName" else 255)):
            raise ValueError()
        if name == "betrag" and not isinstance(wert, Decimal):
            raise ValueError()
        if name == "tags" and (not isinstance(wert, list) or len(wert) > 100
                               or any(not isinstance(tag, str) or len(tag) > 100 for tag in wert)):
            raise ValueError()
    return obj["felder"]


def _name(wert):
    wert = unicodedata.normalize("NFKC", wert).lower()
    for vorher, nachher in (("ä", "ae"), ("ö", "oe"), ("ü", "ue"), ("ß", "ss"), ("&", " und ")):
        wert = wert.replace(vorher, nachher)
    wert = "".join(c for c in unicodedata.normalize("NFD", wert) if not unicodedata.category(c).startswith("M"))
    wert = "".join(" " if unicodedata.category(c)[0] in "PS" else c for c in wert)
    return " ".join(wort for wort in wert.split() if wort not in RECHTSFORMEN)


def _leer(wert):
    return wert is None or isinstance(wert, str) and not wert.strip()


def _gleich(feld, erwartet, wert):
    if _leer(erwartet) or _leer(wert):
        return _leer(erwartet) and _leer(wert)
    if feld == "betrag":
        try:
            return Decimal(erwartet).quantize(Decimal(".01"), rounding=ROUND_HALF_UP) == wert.quantize(
                Decimal(".01"), rounding=ROUND_HALF_UP)
        except InvalidOperation:
            return False
    if feld == "partnerName":
        return _name(erwartet) == _name(wert)
    if feld == "belegnummer":
        return "".join(erwartet.split()) == "".join(wert.split())
    return erwartet == wert


def _einlesen(ordner):
    try:
        if not (ordner / ".golden-synth").is_file():
            raise EingabeFehler()
        daten = _json((ordner / "erwartet.json").read_text(encoding="utf-8"))
        if not isinstance(daten, dict) or daten.get("version") != 1 or not isinstance(daten.get("belege"), list):
            raise EingabeFehler()
        belege = {}
        for beleg in daten["belege"]:
            if not isinstance(beleg, dict) or beleg.get("teil") not in {"abstimmen", "zurueckgehalten"}:
                raise EingabeFehler()
            if beleg["teil"] != "abstimmen":
                continue
            datei = beleg.get("datei")
            if (not isinstance(datei, str)
                    or not re.fullmatch(r"belege/\d{2}_[a-z0-9_]+\.(?:pdf|jpg|heic)", datei)
                    or datei in belege or any(k not in beleg for k in FELDER.values())
                    or any(beleg[k] is not None and not isinstance(beleg[k], str) for k in FELDER.values())):
                raise EingabeFehler()
            if beleg["betrag"] is not None and not re.fullmatch(r"-?\d+\.\d{2}", beleg["betrag"]):
                raise EingabeFehler()
            pfad = ordner / datei
            if not pfad.resolve().is_relative_to(ordner.resolve()):
                raise EingabeFehler()
            with pfad.open("rb") as f:
                checksumme = hashlib.file_digest(f, "sha256").hexdigest()
            belege[datei] = (beleg, checksumme)
        if not belege:
            raise EingabeFehler()
        return belege
    except (OSError, ValueError, UnicodeError, TypeError, RecursionError):
        raise EingabeFehler() from None


def _auswerten(ordner, belege, schwelle):
    zaehler = {feld: [0, 0, 0, 0] for feld in FELDER}
    status = [0, 0, 0]  # gültig, fehlend, ungültig
    for datei, (erwartet, checksumme) in belege.items():
        pfad = ordner / (datei + ".vorschlag.json")
        try:
            with pfad.open("rb") as f:
                daten = f.read(65537)
        except FileNotFoundError:
            status[1] += 1
            continue
        except OSError:
            status[2] += 1
            continue
        try:
            felder = _vorschlag(daten, checksumme)
        except (ValueError, UnicodeError, TypeError, RecursionError, OverflowError):
            status[2] += 1
            continue
        status[0] += 1
        for feld, soll in FELDER.items():
            eintrag = felder.get(feld, {})
            wert = eintrag.get("wert")
            richtig = _gleich(feld, erwartet[soll], wert)
            zaehler[feld][0 if richtig else 1] += 1
            zaehler[feld][2] += int(_leer(wert))
            sicherheit = eintrag.get("sicherheit")
            zaehler[feld][3] += int(not richtig and (sicherheit if sicherheit is not None else 0) >= schwelle)
    return status, zaehler


class Parser(argparse.ArgumentParser):
    def error(self, message):
        self.exit(2, "Eingabe ungültig.\n")


def _dezimal(text):
    try:
        return Decimal(text)
    except InvalidOperation:
        raise argparse.ArgumentTypeError("Ungültige Zahl") from None


def main(argv=None):
    parser = Parser(description="Synthetische Rohvorschläge vergleichen.")
    parser.add_argument("ordner", nargs="+", type=Path, help="Ein oder zwei synthetische Datensätze")
    parser.add_argument("--schwelle", type=_dezimal, default=Decimal("0.8"))
    args = parser.parse_args(argv)
    if len(args.ordner) not in (1, 2) or not args.schwelle.is_finite() or not 0 <= args.schwelle <= 1:
        print("Eingabe ungültig.", file=sys.stderr)
        return 2
    try:
        datensaetze = [_einlesen(ordner) for ordner in args.ordner]
        if len(datensaetze) == 2 and datensaetze[0] != datensaetze[1]:
            raise EingabeFehler()
    except EingabeFehler:
        print("Datensatz ungültig oder nicht vergleichbar.", file=sys.stderr)
        return 2
    ergebnisse = [_auswerten(ordner, belege, args.schwelle)
                  for ordner, belege in zip(args.ordner, datensaetze)]
    print("Modell " + " | ".join(str(nr) for nr in range(1, len(ergebnisse) + 1)))
    for index, name in enumerate(("gültig", "fehlend", "ungültig")):
        print(f"{name} " + " | ".join(str(status[index]) for status, _ in ergebnisse))
    print("Feld " + " | ".join("richtig falsch leer falsch_ab_Schwelle" for _ in ergebnisse))
    for feld in FELDER:
        print(f"{feld} " + " | ".join(" ".join(map(str, zahlen[feld])) for _, zahlen in ergebnisse))
    return 0


if __name__ == "__main__":
    sys.exit(main())
