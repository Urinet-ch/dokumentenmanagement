#!/usr/bin/env python3
"""Prüft, ob die dokumentierten Java-Regressionstests im Testquelltext vorhanden sind."""

import re
import sys
from collections import defaultdict
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
TITEL = "Regressionstests zu nachgeprüften Befunden"
INLINE_CODE = re.compile(r"(?<!`)`([^`\n]+)`(?!`)")
KLASSE_METHODE = re.compile(
    r"(?<![\w$])(?P<klasse>[A-Za-z_$][\w$]*)#(?P<methode>[A-Za-z_$][\w$]*)"
)
NUR_METHODE = re.compile(r"(?<![\w$])#(?P<methode>[A-Za-z_$][\w$]*)")


def zuordnung_datei(root):
    treffer = [
        pfad
        for pfad in sorted((root / "docs").rglob("regressionstests*.md"))
        if TITEL in pfad.read_text(encoding="utf-8")
    ]
    if len(treffer) != 1:
        raise ValueError(
            "Erwartet wird genau eine Regressionstest-Zuordnung "
            f"mit dem Titel «{TITEL}», gefunden: {len(treffer)}."
        )
    return treffer[0]


def extrahiere_referenzen(text):
    referenzen = set()
    for zeile in text.splitlines():
        klasse = None
        for code in INLINE_CODE.finditer(zeile):
            for teil in code.group(1).split(","):
                explizit = KLASSE_METHODE.search(teil)
                if explizit:
                    klasse = explizit.group("klasse")
                    referenzen.add((klasse, explizit.group("methode")))
                elif klasse:
                    methode = NUR_METHODE.search(teil)
                    if methode:
                        referenzen.add((klasse, methode.group("methode")))
    return sorted(referenzen)


def fehlende_referenzen(root=REPO):
    root = Path(root).resolve()
    zuordnung = zuordnung_datei(root)
    referenzen = extrahiere_referenzen(zuordnung.read_text(encoding="utf-8"))
    if not referenzen:
        raise ValueError(f"Keine Klasse#Methode-Referenzen in {zuordnung.relative_to(root)} gefunden.")

    testverzeichnis = root / "backend/src/test"
    quellen = defaultdict(list)
    for pfad in testverzeichnis.rglob("*.java"):
        quellen[pfad.stem].append(pfad.read_text(encoding="utf-8"))

    fehlend = []
    for klasse, methode in referenzen:
        methoden_deklaration = re.compile(
            rf"(?m)^\s*(?:(?:public|protected|private)\s+)?"
            rf"(?:(?:static|final|synchronized)\s+)*"
            rf"[\w$.<>?, \[\]]+\s+{re.escape(methode)}\s*\("
        )
        feld_deklaration = re.compile(
            rf"(?m)^\s*(?:(?:public|protected|private)\s+)?"
            rf"(?:(?:static|final|transient|volatile)\s+)*"
            rf"[\w$.<>?, \[\]]+\s+{re.escape(methode)}\s*(?:=|;)"
        )
        if not any(
            methoden_deklaration.search(inhalt) or feld_deklaration.search(inhalt)
            for inhalt in quellen.get(klasse, [])
        ):
            fehlend.append(f"{klasse}#{methode}")
    return fehlend


def main():
    try:
        fehlend = fehlende_referenzen()
    except (OSError, ValueError) as fehler:
        print(f"Regressionstest-Zuordnung konnte nicht geprüft werden: {fehler}", file=sys.stderr)
        return 2
    if fehlend:
        print("Fehlende Regressionstest-Methoden:")
        for referenz in fehlend:
            print(f"- {referenz}")
        return 1
    print("Alle dokumentierten Regressionstest-Methoden sind im Testquelltext vorhanden.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
