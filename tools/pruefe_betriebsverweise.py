#!/usr/bin/env python3
"""Prüft statisch erkennbare Verweise, Konfigurationsschlüssel und Skriptoptionen.

Die Erkennung folgt festen Java- und Dokumentmustern; sie wertet weder Java vollständig aus noch löst sie dynamische
Konfigurationsnamen, zusammengesetzte Aufrufe oder zur Laufzeit erzeugte Optionen auf.
"""

import html
import re
import sys
import unicodedata
from pathlib import Path
from urllib.parse import unquote, urlsplit

REPO = Path(__file__).resolve().parents[1]
DOKUMENTENORDNER = ("docs/betrieb", "docs/abnahme", "docs/sicherheit")
ZUSATZDOKUMENTE = (
    "deploy/backup/README.md",
    "docs/wiederherstellung.md",
    "docs/notfall/notfallunterlagen.md",
    "docs/alarme.md",
    "docs/manifest-schluessel.md",
    "docs/geheimnisse-rotieren.md",
)
APPLICATION_PROPERTIES = "backend/src/main/resources/application.properties"
JAVA_CONFIG = "backend/src/main/java"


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


def pruefe_konfigurationsschluessel(root=REPO):
    root = Path(root).resolve()
    properties = (root / APPLICATION_PROPERTIES).read_text(encoding="utf-8")
    bekannte = set(re.findall(
        r"(?m)^\s*(?:%[\w,.-]+\.)?(archiv\.[\w.-]+)\s*=", properties
    ))
    for pfad in (root / JAVA_CONFIG).rglob("*.java"):
        inhalt = pfad.read_text(encoding="utf-8")
        konstante_schluessel = dict(re.findall(
            r"\b(?:static\s+)?final\s+String\s+(\w+)\s*=\s*\"(archiv\.[\w.-]+)\"",
            inhalt,
        ))
        bekannte.update(re.findall(
            r'@ConfigProperty\s*\(\s*name\s*=\s*"(archiv\.[\w.-]+)"', inhalt
        ))
        bekannte.update(re.findall(
            r'\.\s*(?:getValue|getOptionalValue|getValues|getOptionalValues|getConfigValue)'
            r'\s*\(\s*"(archiv\.[\w.-]+)"',
            inhalt,
        ))
        bekannte.update(
            schluessel for konstante, schluessel in konstante_schluessel.items()
            if re.search(
                r"\.\s*(?:getValue|getOptionalValue|getValues|getOptionalValues|getConfigValue)"
                r"\s*\(\s*" + re.escape(konstante) + r"\s*,",
                inhalt,
            )
        )

    befunde = set()
    for dokument in _dokumente(root):
        dokument = root / dokument
        relativ = dokument.relative_to(root).as_posix()
        for nummer, zeile in enumerate(dokument.read_text(encoding="utf-8").splitlines(), 1):
            for code in re.findall(r"`([^`]+)`", zeile):
                if not code.startswith("archiv."):
                    continue
                schluessel = code.split("=", 1)[0].rstrip()
                if schluessel in bekannte:
                    continue
                if schluessel.endswith(".*"):
                    praefix = schluessel[:-1]
                elif schluessel.endswith("-*"):
                    praefix = schluessel[:-1]
                else:
                    praefix = None
                if praefix and any(name.startswith(praefix) for name in bekannte):
                    continue
                if schluessel.count(".") < 2:
                    continue
                befunde.add((
                    relativ, nummer, schluessel,
                    "Einstellung nicht in application.properties oder als ConfigProperty gefunden.",
                ))
    return sorted(befunde)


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
LINK = re.compile(r"\]\(\s*(?P<ziel><[^>\n]*>|(?:\\.|[^()\s]|\([^()\n]*\))+)")
AUFRUF = re.compile(
    r"(?<![\w/.-])(?:(?:bash|python3)\s+"
    r"(?:(?:-m\s+(?P<modul>[\w.]+))|(?P<pfad>(?!-)[^\s`]+))|"
    r"(?P<direkt>(?:\./)?(?:deploy|tools)/[^\s`]+\.(?:sh|py)))"
    r"(?P<argumente>[^\n`;&|]*)"
)
OPTION = re.compile(r"(?<![\w-])--[a-zA-Z][\w-]*")
UEBERSCHRIFT = re.compile(r"^ {0,3}#{1,6}\s+(.+?)\s*#*\s*$")
QUELLZEILEN = re.compile(r":\d+(?:[-\u2013]\d+)?(?:,\d+(?:[-\u2013]\d+)?)*$")

# Diese absoluten Skriptpfade gehören zum Infra-Checkout beziehungsweise Zielsystem,
# nicht zu diesem Repository. Neue Ausnahmen benötigen eine eigene Begründung.
EXTERNE_SKRIPTE = {
    "/usr/local/sbin/probe-secrets": "Infra-Werkzeug auf dem Zielsystem",
}
GEO_CH_DEPLOY_VORBEDINGUNG = (
    "nicht vor Urinet-ch/infomaniak-vps#73 und #77 + einrichten.sh deployen"
)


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


def pruefe_restore_rollen(root=REPO):
    root = Path(root)
    anleitung = (root / "docs/wiederherstellung.md").read_text(encoding="utf-8")
    probe = (root / "deploy/probe/compose.yml").read_text(encoding="utf-8")
    init = (root / "deploy/infomaniak/db/10-archiv-rollen.sh").read_text(encoding="utf-8")
    test_init = (root / "deploy/backup/test/restore-db-init.sh").read_text(encoding="utf-8")
    befunde = []

    def restore_optionen(text):
        befehle = re.findall(
            r"pg_restore\s+--exit-on-error\b.*?--use-list=[^\s\\;]+",
            text, flags=re.DOTALL,
        )
        return [
            {option for option in re.findall(r"--[a-z][a-z-]*(?:=[^\s\\;]+)?", befehl)
             if not option.startswith(("--host=", "--use-list="))}
            for befehl in befehle
        ]

    dokument_befehle = restore_optionen(anleitung)
    probe_befehle = restore_optionen(probe)
    if len(dokument_befehle) != 2 or dokument_befehle != probe_befehle:
        befunde.append("Restore-Befehle der Anleitung stimmen nicht mit der Probe überein.")

    genannte_rollen = set(re.findall(
        r"`(archiv_[a-z0-9_]+|keycloak(?:_[a-z0-9_]+)?)`", anleitung
    ))
    for quelle, text in (("Initialisierung", init), ("Test-Initialisierung", test_init)):
        rollen = set(re.findall(r"\bcreate\s+role\s+(\w+)", text, flags=re.IGNORECASE))
        eigentuemer = dict(re.findall(
            r"\bcreate\s+database\s+(\w+)\s+owner\s+(\w+)", text, flags=re.IGNORECASE
        ))
        for rolle in sorted(genannte_rollen - rollen):
            befunde.append(f"Rolle {rolle} fehlt in {quelle}.")
        for optionen in dokument_befehle:
            werte = dict(option[2:].split("=", 1) for option in optionen if "=" in option)
            rolle = werte.get("role")
            if (not rolle or rolle not in rollen or werte.get("username") != rolle
                    or eigentuemer.get(werte.get("dbname")) != rolle):
                befunde.append(f"Restore-Rolle oder Datenbankeigentümer stimmt nicht mit {quelle} überein.")
    return befunde


# SR-B16-03: api und kc haben in web-archiv eine feste Adresse, die der laufende Dienst hält. Ein Wegwerf-Container
# (compose run) gegen die produktive Compose-Datei braucht darum die Ergänzung ohne feste Adresse, sonst scheitert er
# mit «Address already in use». Gilt für dokumentierte Befehle und die tägliche Sicherung.
RUN_ERGAENZUNG = "/srv/etc/archiv-compose-run.yml"
PRODUKTIV_COMPOSE = re.compile(
    r"/srv/apps/archiv/compose\.yml|<compose-datei>|<bereitgestellte-compose-datei>|\$\{?COMPOSE_FILE\b"
)
COMPOSE_RUN = re.compile(r"\bcompose\b.*\srun\s")
OHNE_ERGAENZUNG_ERLAUBT = re.compile(r"\srun\s.*\bmigration\b")   # migration hängt nicht an web-archiv
TAEGLICH = "deploy/backup/taeglich.sh"


def _befehle(text):
    zeilen = text.splitlines()
    nummer = 0
    while nummer < len(zeilen):
        start, befehl = nummer + 1, zeilen[nummer]
        while befehl.rstrip().endswith("\\") and nummer + 1 < len(zeilen):
            befehl = befehl.rstrip()[:-1] + " " + zeilen[nummer + 1].strip()
            nummer += 1
        nummer += 1
        yield start, befehl


def pruefe_wegwerf_container(root=REPO):
    root = Path(root)
    dateien = sorted(
        pfad for pfad in [root / "README.md", *(root / "docs").rglob("*.md"), *(root / "deploy").rglob("*.md")]
        if pfad.is_file()
    )
    befunde = []
    for pfad in dateien:
        quelle = pfad.relative_to(root).as_posix()
        for nummer, befehl in _befehle(pfad.read_text(encoding="utf-8")):
            if (COMPOSE_RUN.search(befehl) and PRODUKTIV_COMPOSE.search(befehl)
                    and RUN_ERGAENZUNG not in befehl and not OHNE_ERGAENZUNG_ERLAUBT.search(befehl)):
                befunde.append((quelle, nummer, "compose run", f"Ohne -f {RUN_ERGAENZUNG} (feste Adresse, SR-B16-03)."))
    taeglich = root / TAEGLICH
    if taeglich.is_file():
        for nummer, befehl in _befehle(taeglich.read_text(encoding="utf-8")):
            if re.match(r"\s*compose\s.*\brun\s", befehl) and '--file "$ohne_feste_adresse" run ' not in befehl:
                befunde.append((TAEGLICH, nummer, "compose run", "Ohne --file \"$ohne_feste_adresse\" (SR-B16-03)."))
    return befunde


def pruefe_geo_ch_deploy_voraussetzung(root=REPO):
    root = Path(root)
    datei = root / "docs/betrieb/deploy-environment.md"
    text = re.sub(r"\s+", " ", datei.read_text(encoding="utf-8")).casefold()
    if GEO_CH_DEPLOY_VORBEDINGUNG.casefold() in text:
        return []
    return [("docs/betrieb/deploy-environment.md", 1, "geo-ch deploy",
             "Die Voraussetzung aus Urinet-ch/infomaniak-vps#73 und #77 sowie einrichten.sh fehlt.")]


def main():
    try:
        befunde = (
            pruefe_verweise()
            + pruefe_wegwerf_container()
            + pruefe_geo_ch_deploy_voraussetzung()
            + pruefe_konfigurationsschluessel()
        )
        rollen_befunde = pruefe_restore_rollen()
    except (OSError, UnicodeError) as fehler:
        print(f"Betriebsverweise konnten nicht geprüft werden: {fehler}", file=sys.stderr)
        return 2
    if befunde or rollen_befunde:
        for datei, zeile, ziel, grund in befunde:
            print(f"{datei}:{zeile}: {ziel} — {grund}")
        for befund in rollen_befunde:
            print(f"docs/wiederherstellung.md: {befund}")
        return 1
    print("Alle Betriebsverweise, Einstellungsschlüssel, Skriptoptionen, "
          "Markdown-Anker und Restore-Rollen sind geprüft.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
