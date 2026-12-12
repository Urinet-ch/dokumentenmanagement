#!/usr/bin/env python3
"""Prüft Pfade, Skriptoptionen und Markdown-Anker in Betriebsdokumenten."""

import html
import re
import sys
import unicodedata
from pathlib import Path
from urllib.parse import unquote, urlsplit

REPO = Path(__file__).resolve().parents[1]
DOKUMENTENORDNER = ("docs/betrieb", "docs/abnahme", "docs/sicherheit")
ZUSATZDOKUMENTE = ("deploy/backup/README.md",)


def _dokumente(root):
    dokumente = {
        pfad.relative_to(root).as_posix()
        for ordner in DOKUMENTENORDNER
        for pfad in (root / ordner).rglob("*.md")
    }
    dokumente.update(
        pfad for pfad in ZUSATZDOKUMENTE if (root / pfad).is_file()
    )
    return tuple(sorted(dokumente))


DOKUMENTE = _dokumente(REPO)
# Externe Artefakte und Interpreter-Module sind ausserhalb dieses Repositorys
# nicht prüfbar. Alle Markdown-Dateien in DOKUMENTENORDNER bleiben eingeschlossen.
AUSNAHMEN = {
    "pfade": {
        "tests/probe-gate-test.sh": "Test liegt im separaten Wartungs-Repository.",
        "tests/probe-compose-test.sh": "Test liegt im separaten Wartungs-Repository.",
        "tests/probe-hash-schreiber-test.sh": "Test liegt im separaten Wartungs-Repository.",
        "tests/test_archiv_restore_probe.py": "Test liegt im separaten Wartungs-Repository.",
        "tests/compose-policy-test.sh": "Test liegt im separaten Infrastruktur-Repository.",
        "scripts/archiv-restore-probe.sh": "Skript liegt im separaten Wartungs-Repository.",
        ".github/workflows/archiv-restore-probe.yml":
            "Workflow liegt im separaten Wartungs-Repository.",
    },
    "module": {
        "pip": "Externes Python-Modul.",
        "unittest": "Python-Standardbibliothek.",
        "venv": "Python-Standardbibliothek.",
    },
    "generierte_ordner": {
        "target": "Build-Ausgaben, die lokal erst durch einen Build entstehen.",
        "node_modules": "Installierte Frontend-Abhängigkeiten.",
        "coverage": "Lokal erzeugte Testabdeckung.",
    },
}
REPO_PFAD = re.compile(
    r"(?<![\w./-])(?P<pfad>(?:deploy|tools|docs|scripts|tests|backend|frontend|"
    r"wordpress|\.kiro|\.github/workflows)/[^\s`\"'|)\]#]*)"
)
LINK = re.compile(r"\]\(\s*(?P<ziel>[^)\s]+)")
AUFRUF = re.compile(
    r"(?<![\w/.-])(?:(?:bash|python3)\s+"
    r"(?:(?:-m\s+(?P<modul>[\w.]+))|(?P<pfad>(?!-)[^\s`]+))|"
    r"(?P<direkt>(?:\./)?(?:deploy|tools)/[^\s`]+\.(?:sh|py)))"
    r"(?P<argumente>[^\n`;&|]*)"
)
OPTION = re.compile(r"(?<![\w-])--[a-zA-Z][\w-]*")
UEBERSCHRIFT = re.compile(r"^ {0,3}#{1,6}\s+(.+?)\s*#*\s*$")
QUELLZEILEN = re.compile(r":\d+(?:[-–]\d+)?(?:,\d+(?:[-–]\d+)?)*$")

# Diese absoluten Skriptpfade gehören zum Infra-Checkout beziehungsweise Zielsystem,
# nicht zu diesem Repository. Neue Ausnahmen benötigen eine eigene Begründung.
EXTERNE_SKRIPTE = {
    "/usr/local/sbin/probe-secrets": "Infra-Werkzeug auf dem Zielsystem",
}


def _platzhalter(pfad):
    return bool(re.search(r"<[^>]*>|\$\{?[\w]|[*…]", pfad))


def _slug(titel):
    titel = re.sub(r"!?\[([^\]]*)\]\([^)]+\)", r"\1", titel)
    titel = html.unescape(titel)
    titel = re.sub(r"<[^>]+>", "", titel).lower()
    titel = "".join(
        zeichen for zeichen in titel
        if zeichen in "-_ " or unicodedata.category(zeichen)[0] in "LN"
    )
    return titel.replace(" ", "-")


def _anker(datei):
    anker = set()
    zaehler = {}
    zaun = None
    vorher = ""
    for zeile in datei.read_text(encoding="utf-8").splitlines():
        marker = re.match(r"^ {0,3}(`{3,}|~{3,})", zeile)
        if marker:
            folge = marker.group(1)
            if zaun is None:
                zaun = folge
            elif folge[0] == zaun[0] and len(folge) >= len(zaun):
                zaun = None
            vorher = ""
            continue
        if zaun is not None:
            continue
        treffer = UEBERSCHRIFT.match(zeile)
        titel = treffer.group(1) if treffer else None
        if not titel and vorher and re.fullmatch(r" {0,3}(?:=+|-+)\s*", zeile):
            titel = vorher
        if titel:
            slug = _slug(titel)
            nummer = zaehler.get(slug, 0)
            kandidat = f"{slug}-{nummer}" if nummer else slug
            while kandidat in anker:
                nummer += 1
                kandidat = f"{slug}-{nummer}"
            anker.add(kandidat)
            zaehler[slug] = nummer + 1
        vorher = "" if titel else zeile.strip()
    return anker


def _pfad(root, quelle, ziel, relativ=False):
    ziel = ziel.rstrip(".,;:!?")
    if _platzhalter(ziel):
        return None
    if ziel in EXTERNE_SKRIPTE:
        return None
    pfad = Path(ziel)
    if not pfad.is_absolute():
        pfad = (quelle.parent if relativ else root) / pfad
    return pfad.resolve()


def pruefe_verweise(root=REPO, dokumente=DOKUMENTE):
    root = Path(root).resolve()
    befunde = set()

    def melden(quelle, zeile, ziel, grund):
        befunde.add((quelle.relative_to(root).as_posix(), zeile, ziel, grund))

    def pruefe_pfad(quelle, zeile, ziel, relativ=False):
        ziel = QUELLZEILEN.sub("", ziel)
        if ziel in AUSNAHMEN["pfade"]:
            return None
        if set(Path(ziel).parts) & AUSNAHMEN["generierte_ordner"].keys():
            return None
        pfad = _pfad(root, quelle, ziel, relativ)
        if pfad is None:
            return None
        if not pfad.is_relative_to(root):
            melden(quelle, zeile, ziel, "Pfad liegt ausserhalb des Repositorys.")
        elif not pfad.exists():
            melden(quelle, zeile, ziel, "Datei oder Verzeichnis fehlt.")
        else:
            return pfad
        return None

    for dokument in dokumente:
        quelle = root / dokument
        zeilen = quelle.read_text(encoding="utf-8").splitlines()
        for nummer, zeile in enumerate(zeilen, 1):
            links = list(LINK.finditer(zeile))
            for treffer in REPO_PFAD.finditer(zeile):
                if not any(link.start("ziel") <= treffer.start() < link.end("ziel") for link in links):
                    pruefe_pfad(quelle, nummer, treffer.group("pfad"))
            for treffer in links:
                ziel = treffer.group("ziel").strip("<>")
                teile = urlsplit(ziel)
                if teile.scheme or teile.netloc:
                    continue
                linkpfad = unquote(teile.path)
                if linkpfad.startswith("/"):
                    pfad = pruefe_pfad(quelle, nummer, linkpfad.lstrip("/"))
                else:
                    pfad = (pruefe_pfad(quelle, nummer, linkpfad, relativ=True)
                            if linkpfad else quelle)
                anker = unquote(teile.fragment)
                if anker and pfad and pfad.suffix.lower() == ".md" and pfad.is_file():
                    if anker not in _anker(pfad):
                        melden(quelle, nummer, ziel, "Überschrift nicht gefunden.")

        nummer = 0
        while nummer < len(zeilen):
            start = nummer + 1
            befehl = zeilen[nummer]
            while befehl.rstrip().endswith("\\") and nummer + 1 < len(zeilen):
                befehl = befehl.rstrip()[:-1] + " " + zeilen[nummer + 1].strip()
                nummer += 1
            nummer += 1
            for treffer in AUFRUF.finditer(befehl):
                modul = treffer.group("modul")
                if modul in AUSNAHMEN["module"]:
                    continue
                ziel = (modul.replace(".", "/") + ".py" if modul
                        else treffer.group("pfad") or treffer.group("direkt"))
                if not ziel:
                    continue
                ziel = ziel.rstrip(".,;:!?")
                pfad = pruefe_pfad(quelle, start, ziel)
                if pfad and not pfad.is_file():
                    melden(quelle, start, ziel, "Skript ist keine Datei.")
                elif pfad:
                    inhalt = pfad.read_text(encoding="utf-8")
                    for option in OPTION.findall(treffer.group("argumente")):
                        if not re.search(rf"(?<![\w-]){re.escape(option)}(?![\w-])", inhalt):
                            melden(quelle, start, f"{ziel} {option}", "Option im Skript nicht gefunden.")
    return sorted(befunde)


def main():
    try:
        befunde = pruefe_verweise()
    except (OSError, UnicodeError) as fehler:
        print(f"Betriebsverweise konnten nicht geprüft werden: {fehler}", file=sys.stderr)
        return 2
    if befunde:
        for datei, zeile, ziel, grund in befunde:
            print(f"{datei}:{zeile}: {ziel} — {grund}")
        return 1
    print("Alle erfassten Betriebsverweise, Skriptoptionen und Markdown-Anker sind vorhanden.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
