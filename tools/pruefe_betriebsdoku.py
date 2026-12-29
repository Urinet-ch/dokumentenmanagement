#!/usr/bin/env python3
"""Prüft Betriebsdokumente auf Verweise, Admin-Kommandos, Variablennamen und Alarmbetreffe.

Die Alarmprüfung ist eine statische Näherung: Sie liest String-Rückgaben aus String-Methoden namens ``betreff`` oder
mit diesem Suffix, aus ``*Alarm.java`` sowie aus dem bekannten ``mailStoerung``-Aufruf. Andere Methodennamen,
indirekte oder dynamisch zusammengesetzte Betreffe kann sie nicht sicher ableiten.
"""

import json
import re
import sys
from pathlib import Path

if __package__:
    from .pruefe_betriebsverweise import pruefe_verweise
    from .pruefe_dokumentverweise import INLINE_CODE, LINK_DEFINITION, _fehler
else:
    from pruefe_betriebsverweise import pruefe_verweise
    from pruefe_dokumentverweise import INLINE_CODE, LINK_DEFINITION, _fehler

REPO = Path(__file__).resolve().parents[1]
JAVA = Path("backend/src/main/java")
MAIN = JAVA / "ch/urinet/archiv/ArchivMain.java"
VERGLEICH = (".github/workflows/infomaniak-deploy.yml", "deploy/infomaniak/compose.yml")
MAIL = Path("backend/src/main/java/ch/urinet/archiv/verarbeitung/adapter/out/mail")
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
    ]
    dateien.extend(pfad for pfad in (
        "docs/anleitung-verwaltung.md",
        "docs/alarme.md",
        "docs/wiederherstellung.md",
        "docs/notfall/notfallunterlagen.md",
        "docs/manifest-schluessel.md",
        "docs/geheimnisse-rotieren.md",
    ) if (root / pfad).is_file())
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


JAVA_STRING = re.compile(r'"(?:\\.|[^"\\])*"')
STRING_METHOD = re.compile(r"\bString\s+(?P<name>[A-Za-z_]\w*)\s*\((?P<parameter>[^)]*)\)\s*\{")


def _java_block_end(text, start):
    tiefe = 0
    status = "code"
    index = start
    while index < len(text):
        zeichen = text[index]
        naechstes = text[index + 1] if index + 1 < len(text) else ""
        if status == "string":
            if zeichen == "\\":
                index += 2
                continue
            if zeichen == '"':
                status = "code"
        elif status == "char":
            if zeichen == "\\":
                index += 2
                continue
            if zeichen == "'":
                status = "code"
        elif status == "line":
            if zeichen == "\n":
                status = "code"
        elif status == "comment":
            if zeichen == "*" and naechstes == "/":
                status = "code"
                index += 2
                continue
        elif zeichen == "/" and naechstes == "/":
            status = "line"
            index += 2
            continue
        elif zeichen == "/" and naechstes == "*":
            status = "comment"
            index += 2
            continue
        elif zeichen == '"':
            status = "string"
        elif zeichen == "'":
            status = "char"
        elif zeichen == "{":
            tiefe += 1
        elif zeichen == "}":
            tiefe -= 1
            if tiefe == 0:
                return index
        index += 1
    raise ValueError("Java-Block ist nicht geschlossen.")


def _ternary(expr):
    fragen = []
    erste_frage = None
    klammern = []
    index = 0
    while index < len(expr):
        treffer = JAVA_STRING.match(expr, index)
        if treffer:
            index = treffer.end()
            continue
        zeichen = expr[index]
        if zeichen == "(":
            klammern.append(index)
        elif zeichen == ")" and klammern:
            klammern.pop()
        elif zeichen == "?":
            frage = (index, len(klammern), klammern[-1] if klammern else None)
            fragen.append(frage)
            if erste_frage is None:
                erste_frage = frage
        elif zeichen == ":":
            tiefe = len(klammern)
            frage = next((eintrag for eintrag in reversed(fragen) if eintrag[1] == tiefe), None)
            if frage:
                fragen.remove(frage)
                if frage == erste_frage:
                    q, _, oeffnung = frage
                    if oeffnung is None:
                        return expr[q + 1:index], expr[index + 1:]
                    tiefe_paren = 0
                    ende = None
                    pos = oeffnung
                    while pos < len(expr):
                        string = JAVA_STRING.match(expr, pos)
                        if string:
                            pos = string.end()
                            continue
                        if expr[pos] == "(":
                            tiefe_paren += 1
                        elif expr[pos] == ")":
                            tiefe_paren -= 1
                            if tiefe_paren == 0:
                                ende = pos
                                break
                        pos += 1
                    if ende is None:
                        raise ValueError("Java-Ausdruck hat runde Klammer ohne Schluss.")
                    return expr[:oeffnung], expr[q + 1:index], expr[index + 1:ende], expr[ende + 1:]
        index += 1
    return None


def _expand_betreffe(expr):
    ausdruck = expr.strip().rstrip(";").strip()
    bedingung = _ternary(ausdruck)
    if bedingung is None:
        return [ausdruck]
    if len(bedingung) == 2:
        wahr, falsch = bedingung
        return _expand_betreffe(wahr) + _expand_betreffe(falsch)
    vorher, wahr, falsch, nachher = bedingung
    return (_expand_betreffe(vorher + wahr + nachher)
            + _expand_betreffe(vorher + falsch + nachher))


def _java_betreff(expr):
    treffer = list(JAVA_STRING.finditer(expr))
    if not treffer:
        return None
    try:
        werte = [json.loads(eintrag.group()) for eintrag in treffer]
    except json.JSONDecodeError:
        return None
    if not werte[0].startswith("UriNet Archiv:"):
        return None
    resultat = werte[0]
    for nummer, (vorher, naechster) in enumerate(zip(treffer, treffer[1:])):
        luecke = expr[vorher.end():naechster.start()]
        if re.sub(r"[\s+]", "", luecke):
            resultat += "<...>"
        resultat += werte[nummer + 1]
    ende = expr[treffer[-1].end():]
    if re.sub(r"[\s+();]", "", ende):
        resultat += "<...>"
    return resultat


def _betreff_methoden(text, dateiname):
    methoden = []
    for treffer in STRING_METHOD.finditer(text):
        name = treffer.group("name").lower()
        if name != "betreff" and not name.endswith("betreff") and not dateiname.endswith("Alarm.java"):
            continue
        start = text.find("{", treffer.start(), treffer.end())
        ende = _java_block_end(text, start)
        methoden.append((treffer.group("parameter"), text[start + 1:ende], start, ende + 1))
    return methoden


def _betreff_aus_methode(body):
    switch = re.search(r"\breturn\s+switch\b", body)
    ausdruecke = []
    if switch:
        start = body.find("{", switch.end())
        ende = _java_block_end(body, start)
        inhalt = body[start + 1:ende]
        faelle = list(re.finditer(r"(?m)^[ \t]*case\b[^\n]*?->", inhalt))
        for nummer, fall in enumerate(faelle):
            ende_fall = faelle[nummer + 1].start() if nummer + 1 < len(faelle) else len(inhalt)
            ausdruecke.append(inhalt[fall.end():ende_fall])
    else:
        ausdruecke.extend(re.findall(r"\breturn\b(.*?);", body, re.DOTALL))
    return [
        betreff for ausdruck in ausdruecke
        for variante in _expand_betreffe(ausdruck)
        if (betreff := _java_betreff(variante)) is not None
    ]


def _klammer_tiefe(text, ende):
    tiefe = 0
    index = 0
    while index < ende:
        treffer = JAVA_STRING.match(text, index)
        if treffer:
            index = treffer.end()
            continue
        if text.startswith("//", index):
            newline = text.find("\n", index + 2, ende)
            index = ende if newline < 0 else newline + 1
            continue
        if text.startswith("/*", index):
            kommentar = text.find("*/", index + 2, ende)
            index = ende if kommentar < 0 else kommentar + 2
            continue
        if text[index] == "(":
            tiefe += 1
        elif text[index] == ")":
            tiefe -= 1
        index += 1
    return tiefe


def _direkter_betreff(text, start):
    starttiefe = _klammer_tiefe(text, start)
    tiefe = starttiefe
    index = start
    while index < len(text):
        treffer = JAVA_STRING.match(text, index)
        if treffer:
            index = treffer.end()
            continue
        zeichen = text[index]
        if zeichen == "(":
            tiefe += 1
        elif zeichen == ")":
            tiefe -= 1
        elif zeichen == "," and tiefe == starttiefe:
            return text[start:index]
        elif zeichen == ";" and tiefe == starttiefe:
            return text[start:index]
        index += 1
    return text[start:]


def _stoerungs_betreffe(text):
    praefix = re.search(
        r"Mail\.withText\([^,]+,\s*\"((?:\\.|[^\"\\])*)\"\s*\+\s*betreff",
        text,
    )
    if not praefix:
        return []
    try:
        praefix_text = json.loads(f'"{praefix.group(1)}"')
    except json.JSONDecodeError:
        return []

    betreffe = set()
    for treffer in re.finditer(r"\bmailStoerung\s*\(", text):
        if re.search(r"\bboolean\s+$", text[max(0, treffer.start() - 24):treffer.start()]):
            continue
        start = treffer.end()
        erster = _direkter_betreff(text, start)
        komma = start + len(erster)
        if komma >= len(text) or text[komma] != ",":
            continue
        betreff_start = komma + 1
        betreff = _direkter_betreff(text, betreff_start)
        ausdruck = json.dumps(praefix_text) + " + " + betreff
        for variante in _expand_betreffe(ausdruck):
            if (wert := _java_betreff(variante)) is not None:
                betreffe.add(wert)
    return betreffe


def _code_betreffe(root):
    verzeichnis = Path(root) / MAIL
    dateien = sorted(verzeichnis.rglob("*.java")) if verzeichnis.is_dir() else []
    if not dateien:
        return [], [f"Alarm-Quelltext fehlt: {MAIL.as_posix()}."]
    betreffe = set()
    for datei in dateien:
        text = datei.read_text(encoding="utf-8")
        methoden = _betreff_methoden(text, datei.name)
        for _, body, _, _ in methoden:
            betreffe.update(_betreff_aus_methode(body))
        if datei.name == "MailInhaberBenachrichtigung.java":
            betreffe.update(_stoerungs_betreffe(text))
        if not datei.name.endswith("Alarm.java"):
            continue
        ignorieren = [(start, ende) for _, _, start, ende in methoden]
        for treffer in JAVA_STRING.finditer(text):
            if any(start <= treffer.start() < ende for start, ende in ignorieren):
                continue
            try:
                literal = json.loads(treffer.group())
            except json.JSONDecodeError:
                continue
            if not literal.startswith("UriNet Archiv:") or not literal[len("UriNet Archiv:"):].strip():
                continue
            ausdruck = _direkter_betreff(text, treffer.start())
            betreff = next((wert for variante in _expand_betreffe(ausdruck)
                            if (wert := _java_betreff(variante)) is not None), None)
            if betreff:
                betreffe.add(betreff)
    return sorted(betreffe), []


def _alarmname(betreff):
    prefix = "UriNet Archiv:"
    if betreff.startswith(prefix):
        betreff = betreff[len(prefix):].strip()
    return re.sub(r"<[^>]*>", "<>", betreff).strip()


def _tabellenbetreffe(text, abschnitt):
    in_tabelle = False
    betreffe = []
    for zeile in text.splitlines():
        if zeile == abschnitt:
            in_tabelle = True
            continue
        if in_tabelle and (not zeile.startswith("|") or zeile.startswith("| ---")):
            if betreffe:
                break
            continue
        if in_tabelle and zeile.startswith("|"):
            zellen = zeile.split("|")
            if len(zellen) > 2:
                betreffe.extend(re.findall(r"`([^`]+)`", zellen[1]))
    return betreffe


def alarmnamen(root=REPO):
    root = Path(root).resolve()
    datei = root / "docs/alarme.md"
    if not datei.is_file():
        return []
    text = datei.read_text(encoding="utf-8")
    if "## Alarmmeldungen" not in text:
        return []
    code_betreffe, fehlende_quellen = _code_betreffe(root)
    if fehlende_quellen:
        return fehlende_quellen
    if not code_betreffe:
        return ["Alarmbetreffe konnten nicht aus dem Code gelesen werden."]

    alarme = {_alarmname(name) for name in _tabellenbetreffe(text, "## Alarmmeldungen")}
    weitere_mails = {
        _alarmname(name) for name in
        _tabellenbetreffe(text, "### Weitere Mails (keine Alarme der Überwachung)")
    }
    quellen = {_alarmname(betreff) for betreff in code_betreffe}
    erwartet = quellen - weitere_mails
    dokumentiert = alarme
    befunde = [f"Alarm in docs/alarme.md fehlt: {name}." for name in sorted(erwartet - dokumentiert)]
    befunde.extend(f"Alarm ohne Code-Betreff in docs/alarme.md: {name}."
                   for name in sorted(dokumentiert - erwartet))
    return befunde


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
    for befund in alarmnamen(root):
        fehler.append(("docs/alarme.md", 1, f"Fehler: {befund}"))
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
