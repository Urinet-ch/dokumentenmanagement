#!/usr/bin/env python3
"""Prüft Betriebsdokumente auf Verweise, Admin-Kommandos und Variablennamen."""

import re
import sys
from pathlib import Path

if __package__:
    from .pruefe_betriebsverweise import AUSGESCHLOSSENE_DOKUMENTE, pruefe_verweise
    from .pruefe_dokumentverweise import INLINE_CODE, LINK_DEFINITION, _fehler
else:
    from pruefe_betriebsverweise import AUSGESCHLOSSENE_DOKUMENTE, pruefe_verweise
    from pruefe_dokumentverweise import INLINE_CODE, LINK_DEFINITION, _fehler

REPO = Path(__file__).resolve().parents[1]
JAVA = Path("backend/src/main/java")
MAIN = JAVA / "ch/urinet/archiv/ArchivMain.java"
VERGLEICH = (".github/workflows/infomaniak-deploy.yml", "deploy/infomaniak/compose.yml")
KOMMANDO = re.compile(r"\barchiv[ \t]+([a-z][a-z-]+)[ \t]+([a-z][a-z-]+)\b")
UNTERBEFEHL = re.compile(
    r"\barchiv[ \t]+([a-z][a-z-]+)[ \t]+([a-z][a-z-]+)[ \t]+([a-z][a-z-]+)\b"
)
VARIABLE = re.compile(r"`((?:ARCHIV|KEYCLOAK|INFOMANIAK)_[A-Z0-9_]+)`")


def dokumente(root):
    root = Path(root)
    dateien = [
        pfad.relative_to(root).as_posix()
        for ordner in ("docs/betrieb", "docs/abnahme")
        for pfad in (root / ordner).glob("*.md")
        if pfad.relative_to(root).as_posix() not in AUSGESCHLOSSENE_DOKUMENTE
    ]
    dateien.extend(("docs/anleitung-verwaltung.md", "docs/alarme.md"))
    return tuple(sorted(dateien))


def kommandos(root):
    root = Path(root)
    main = (root / MAIN).read_text(encoding="utf-8")
    pruefung = main.split("static Optional<String> aufrufPruefen(", 1)[1].split(
        "static int mailPasswortVorabLesen(", 1
    )[0]
    gruppen = set(re.findall(r'case\s+"([a-z-]+)"\s*->', pruefung))
    result = set(KOMMANDO.findall(pruefung))
    result.update(
        (gruppe, befehl)
        for gruppe, block in re.findall(
            r'case\s+"([a-z-]+)"\s*->(.*?)(?=\n\s*(?:case\s+"|default\s*->))',
            pruefung, re.DOTALL,
        )
        for befehl in re.findall(r'rest\.(?:getFirst\(\)\.equals|equals\(List\.of)\("([a-z-]+)"\)', block)
    )
    imports = re.findall(r"import\s+([\w.]+Kommando);", main)
    for name in imports:
        klasse = name.rsplit(".", 1)[-1]
        if not re.search(r"\b" + re.escape(klasse) + r"\.(?:lesen|gueltig)\(", pruefung):
            continue
        text = (root / JAVA / (name.replace(".", "/") + ".java")).read_text(encoding="utf-8")
        definition = re.search(r"\bAUFRUF\s*=\s*(.*?);", text, re.DOTALL)
        if definition:
            hilfe = definition.group(1)
            aufrufe = KOMMANDO.findall(hilfe)
            result.update(aufrufe)
            result.update(UNTERBEFEHL.findall(hilfe))
            if aufrufe:
                result.update((aufrufe[0][0], befehl) for befehl in re.findall(
                    r'\|\s*"\s*\+\s*"([a-z][a-z-]+)\s', hilfe
                ))
    if not gruppen or not result:
        raise ValueError("Admin-Kommandos konnten nicht aus ArchivMain gelesen werden.")
    return {aufruf for aufruf in result if aufruf[0] in gruppen}


def pruefen(root=REPO):
    root = Path(root).resolve()
    dateien = dokumente(root)
    fehler = [
        (datei, zeile, f"Fehler: {ziel} – {grund}")
        for datei, zeile, ziel, grund in pruefe_verweise(root, dateien)
    ]
    bekannte_kommandos = kommandos(root)
    gruppen_mit_unterbefehlen = {aufruf[:2] for aufruf in bekannte_kommandos if len(aufruf) == 3}
    vergleich = "\n".join((root / datei).read_text(encoding="utf-8") for datei in VERGLEICH)
    namen = set(re.findall(r"\b(?:ARCHIV|KEYCLOAK|INFOMANIAK)_[A-Z0-9_]+\b", vergleich))
    hinweise = []
    for datei in dateien:
        for nummer, zeile in enumerate((root / datei).read_text(encoding="utf-8").splitlines(), 1):
            definition = LINK_DEFINITION.match(zeile)
            if definition:
                befund = _fehler(root, root / datei, nummer, definition.group(1) or definition.group(2))
                if befund:
                    fehler.append((datei, nummer, f"Fehler: {befund['ziel']} – {befund['grund']}"))
            for code in INLINE_CODE.findall(zeile):
                for ziel in code.split():
                    if ziel.startswith(("./", "../")):
                        befund = _fehler(root, root / datei, nummer, ziel, repo_root_fallback=True)
                        if befund:
                            fehler.append((datei, nummer, f"Fehler: {befund['ziel']} – {befund['grund']}"))
            for gruppe, befehl in KOMMANDO.findall(zeile):
                if (gruppe, befehl) not in bekannte_kommandos:
                    fehler.append((datei, nummer, f"Fehler: Unbekanntes Kommando archiv {gruppe} {befehl}."))
            for aufruf in UNTERBEFEHL.findall(zeile):
                if aufruf[:2] in gruppen_mit_unterbefehlen and aufruf not in bekannte_kommandos:
                    fehler.append((datei, nummer, f"Fehler: Unbekanntes Kommando archiv {' '.join(aufruf)}."))
            for name in VARIABLE.findall(zeile):
                if name not in namen:
                    hinweise.append((datei, nummer, f"Hinweis: {name} nicht in Deploy-Workflow oder Compose gefunden."))
    return sorted(set(fehler)), sorted(set(hinweise))


def main():
    try:
        fehler, hinweise = pruefen()
    except (OSError, UnicodeError, ValueError, IndexError) as ausnahme:
        print(f"Prüfung fehlgeschlagen: {ausnahme}", file=sys.stderr)
        return 2
    for datei, zeile, befund in sorted(fehler + hinweise):
        print(f"{datei}:{zeile} | {befund}")
    return 1 if fehler else 0


if __name__ == "__main__":
    raise SystemExit(main())
