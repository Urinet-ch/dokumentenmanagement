#!/usr/bin/env python3
"""Prüft Anforderungs- und Aufgabenverweise in Code, Tests und Feature-Dateien."""

import re
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
QUELLORDNER = ("backend", "frontend", "tools", "deploy", "wordpress")
GENERIERTE_ORDNER = {"target", "node_modules", "dist", "coverage", "openapi"}
ENDUNGEN = {
    ".feature", ".html", ".java", ".js", ".json", ".md", ".mjs", ".properties",
    ".py", ".scss", ".sh", ".ts", ".tsx", ".xml", ".yaml", ".yml",
}
REQUIREMENT_KOPF = re.compile(r"#{2,4}\s+Requirement\s+(\d+)\b")
KRITERIUM = re.compile(r"^(\d+)\.\s+")
AUFGABE = re.compile(r"^\s*-\s+\[[ xX]]\*?\s+(\d+\.\d+[a-z]?)\b", re.MULTILINE)
SPEC_TAG = re.compile(r"@spec-(\d{2})\b")
SPEZIFISCHER_REQ = re.compile(
    r"(?i)\bSpec\s+(\d{1,2})\s*[,;:]\s*Req(?:uirement)?\s+(\d+\.\d+)\b"
)
SPEZIFISCHE_AUFGABE = re.compile(
    r"(?i)\bSpec\s+(\d{1,2})\s*[,;:]\s*Aufgabe\s+(\d+\.\d+[a-z]?)\b"
)
ANFORDERUNG = re.compile(r"(?i)(?:@req-|req-|req(?:uirement)?\s+)(\d+\.\d+)\b")
AUFGABEN_VERWEIS = re.compile(r"(?i)\bAufgabe\s+(\d+\.\d+[a-z]?)\b")


def _spezifikationen(root):
    kriterien = {}
    aufgaben = {}
    for spec in sorted((root / ".kiro/specs").iterdir()):
        nummer = spec.name.split("-", 1)[0]
        requirements = spec / "requirements.md"
        tasks = spec / "tasks.md"
        if not requirements.is_file():
            continue
        aktuelle_anforderung = None
        ids = set()
        for zeile in requirements.read_text(encoding="utf-8").splitlines():
            kopf = REQUIREMENT_KOPF.match(zeile)
            if kopf:
                aktuelle_anforderung = kopf.group(1)
            elif aktuelle_anforderung:
                kriterium = KRITERIUM.match(zeile)
                if kriterium:
                    ids.add(f"{aktuelle_anforderung}.{kriterium.group(1)}")
        kriterien[nummer] = ids
        aufgaben[nummer] = (
            set(AUFGABE.findall(tasks.read_text(encoding="utf-8")))
            if tasks.is_file() else set()
        )
    return kriterien, aufgaben


def _dateien(root):
    for ordner in QUELLORDNER:
        basis = root / ordner
        if not basis.is_dir():
            continue
        for datei in sorted(basis.rglob("*")):
            if (
                datei.is_file()
                and datei.suffix.lower() in ENDUNGEN
                and not GENERIERTE_ORDNER.intersection(datei.parts)
            ):
                yield datei


def _ohne_java_zeichenketten(text):
    zeichen = list(text)
    zustand = "code"
    i = 0
    while i < len(text):
        if zustand == "zeile":
            if text[i] == "\n":
                zustand = "code"
            i += 1
            continue
        if zustand == "block":
            if text.startswith("*/", i):
                zustand = "code"
                i += 2
            else:
                i += 1
            continue
        if zustand in {"textblock", "zeichenkette", "zeichen"}:
            ende = '"""' if zustand == "textblock" else ('"' if zustand == "zeichenkette" else "'")
            if zustand == "textblock" and text.startswith(ende, i):
                backslashes = len(text[:i]) - len(text[:i].rstrip("\\"))
                if backslashes % 2 == 0:
                    for j in range(i, i + 3):
                        zeichen[j] = " "
                    i += 3
                    zustand = "code"
                    continue
            if zustand != "textblock" and text[i] == "\\":
                zeichen[i] = " "
                if i + 1 < len(text) and text[i + 1] != "\n":
                    zeichen[i + 1] = " "
                i += 2
                continue
            if zustand != "textblock" and text[i] == ende:
                zeichen[i] = " "
                zustand = "code"
            elif text[i] != "\n":
                zeichen[i] = " "
            i += 1
            continue
        if text.startswith("//", i):
            zustand = "zeile"
            i += 2
        elif text.startswith("/*", i):
            zustand = "block"
            i += 2
        elif text.startswith('"""', i):
            for j in range(i, i + 3):
                zeichen[j] = " "
            zustand = "textblock"
            i += 3
        elif text[i] == '"':
            zeichen[i] = " "
            zustand = "zeichenkette"
            i += 1
        elif text[i] == "'":
            zeichen[i] = " "
            zustand = "zeichen"
            i += 1
        else:
            i += 1
    return "".join(zeichen)


def pruefe_verweise(root=REPO):
    root = Path(root).resolve()
    kriterien, aufgaben = _spezifikationen(root)
    alle_kriterien = set().union(*kriterien.values())
    alle_aufgaben = set().union(*aufgaben.values())
    befunde = []

    for datei in _dateien(root):
        text = datei.read_text(encoding="utf-8")
        if datei.suffix == ".java":
            text = _ohne_java_zeichenketten(text)
        zeilen = text.splitlines()
        feature_specs = {
            spec for zeile in zeilen for spec in SPEC_TAG.findall(zeile)
        } if datei.suffix == ".feature" else set()
        for nummer, zeile in enumerate(zeilen, 1):
            for verweis in ANFORDERUNG.finditer(zeile):
                kriterium = verweis.group(1)
                spec = next(
                    (
                        f"{int(gefunden.group(1)):02d}"
                        for gefunden in SPEZIFISCHER_REQ.finditer(zeile)
                        if gefunden.group(2) == kriterium
                    ),
                    None,
                )
                if datei.suffix == ".feature" and verweis.group(0).lower().startswith("@req-"):
                    if len(feature_specs) != 1:
                        befunde.append(
                            f"{datei.relative_to(root)}:{nummer}: @req-{kriterium} braucht genau ein @spec-NN"
                        )
                        continue
                    spec = next(iter(feature_specs))
                gueltig = (
                    kriterium in kriterien.get(spec, set())
                    if spec else
                    kriterium in alle_kriterien
                )
                if not gueltig:
                    befund = f"{datei.relative_to(root)}:{nummer}: Req {kriterium}"
                    if spec:
                        befund += f" existiert nicht in Spec {spec}"
                    else:
                        befund += " existiert in keiner Spec"
                    befunde.append(befund)
            for verweis in AUFGABEN_VERWEIS.finditer(zeile):
                aufgabe = verweis.group(1)
                spec = next(
                    (
                        f"{int(gefunden.group(1)):02d}"
                        for gefunden in SPEZIFISCHE_AUFGABE.finditer(zeile)
                        if gefunden.group(2) == aufgabe
                    ),
                    None,
                )
                gueltig = (
                    aufgabe in aufgaben.get(spec, set())
                    if spec else
                    aufgabe in alle_aufgaben
                )
                if not gueltig:
                    befund = f"{datei.relative_to(root)}:{nummer}: Aufgabe {aufgabe}"
                    if spec:
                        befund += f" existiert nicht in Spec {spec}"
                    else:
                        befund += " existiert in keiner Spec"
                    befunde.append(befund)
    return befunde


def main():
    try:
        befunde = pruefe_verweise()
    except (OSError, UnicodeError) as fehler:
        print(f"Anforderungsverweise konnten nicht geprüft werden: {fehler}", file=sys.stderr)
        return 2
    if befunde:
        print("\n".join(befunde))
        return 1
    print("Alle erkannten Anforderungs- und Aufgabenverweise existieren.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
