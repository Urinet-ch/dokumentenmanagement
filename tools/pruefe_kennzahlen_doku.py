#!/usr/bin/env python3
"""Gleicht die dokumentierten Archiv-Metriken statisch mit Micrometer-Registrierungen ab."""

import re
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
QUELLEN = "backend/src/main/java"
DOKUMENTE = (
    "docs/alarme.md",
    "docs/betrieb/ueberwachung-stufe-b.md",
    "docs/betrieb/hypercare-erste-woche.md",
)
NAME = re.compile(r"(?:archiv_[a-z0-9_]+|mail_versand_[a-z0-9_]+)(?:\*)?")
LITERAL = re.compile(r'"([^"\\]*)"')
# Gauges haben im Quellcode keine baseUnit; ihre fachliche Einheit wird hier bewusst geprüft nachgeführt.
GAUGE_EINHEITEN = {
    "archiv.auftraege": "Anzahl",
    "archiv.dokumente": "Anzahl",
    "archiv.eingangskorb": "Anzahl",
    "archiv.jvm.speicher.prozent": "Prozent",
    "archiv.ki.beispiele": "Anzahl",
    "archiv.ki.feld.korrekturquote": "Verhältnis",
    "archiv.ki.lokal.feld.korrekturquote": "Verhältnis",
    "archiv.ki.online.feld.korrekturquote": "Verhältnis",
    "archiv.oeffentliche.fragen.ohne.beleg": "Anzahl",
    "archiv.klassifizierung.lokal.vorschlaege": "Anzahl",
    "archiv.klassifizierung.online.vorschlaege": "Anzahl",
    "archiv.klassifizierung.online.nach.lokal": "Anzahl",
    "archiv.klassifizierung.online.nach.lokal.anteil": "Verhältnis",
    "archiv.klassifizierung.gescheitert": "Anzahl",
    "archiv.klassifizierung.wartend": "Anzahl",
    "archiv.klassifizierung.aelteste.wartezeit.sekunden": "Sekunden",
    "archiv.klassifizierung.dauer.millisekunden": "Millisekunden",
    "archiv.klassifizierung.tokens.eingespart": "Anzahl",
    "archiv.klassifizierung.grenze.erreicht": "Anzahl",
    "archiv.oeffentlicher_chat.plaetze_lage": "Stufe",
    "archiv.zugang.zustand": "Binärwert",
    "mail_versand_konfiguriert": "Binärwert",
    "mail_versand_anmeldung_ok": "Binärwert",
    "mail_versand_letzter_erfolg_sekunden": "Sekunden",
}


@dataclass(frozen=True)
class Kennzahl:
    art: str
    labels: frozenset
    einheit: str


def argumente(text, klammer):
    """Liest Argumente mit geschachtelten Aufrufen und Zeichenketten."""
    teile, start, tiefe, zeichenkette, escape = [], klammer + 1, 0, False, False
    for pos in range(start, len(text)):
        c = text[pos]
        if zeichenkette:
            if escape:
                escape = False
            elif c == "\\":
                escape = True
            elif c == '"':
                zeichenkette = False
        elif c == '"':
            zeichenkette = True
        elif c in "([{":
            tiefe += 1
        elif c in ")]}":
            if c == ")" and tiefe == 0:
                teile.append(text[start:pos].strip())
                return teile, pos + 1
            tiefe -= 1
        elif c == "," and tiefe == 0:
            teile.append(text[start:pos].strip())
            start = pos + 1
    raise ValueError("Nicht geschlossener Java-Aufruf")


def ohne_kommentare(text):
    muster = re.compile(r'"(?:\\.|[^"\\])*"|//[^\n]*|/\*[\s\S]*?\*/')
    return muster.sub(lambda m: m.group() if m.group().startswith('"') else " ", text)


def _literal(ausdruck, konstanten):
    ausdruck = ausdruck.strip()
    treffer = LITERAL.fullmatch(ausdruck)
    if treffer:
        return treffer.group(1)
    return konstanten.get(ausdruck)


def _namen(text, pos, ausdruck, konstanten):
    name = _literal(ausdruck, konstanten)
    if name is not None:
        return [(name, None)]
    signatur = re.compile(
        r"\b(?:private|public|protected)\s+(?:static\s+)?[\w<>]+\s+(\w+)\s*\(([^()]*)\)\s*\{"
    )
    kandidaten = list(signatur.finditer(text, 0, pos))
    if not kandidaten:
        raise ValueError(f"Registrierungsname nicht auflösbar: {ausdruck}")
    methode = kandidaten[-1]
    parameter = [p.strip().split()[-1] for p in methode.group(2).split(",")]
    if ausdruck not in parameter:
        raise ValueError(f"Registrierungsname nicht auflösbar: {ausdruck}")
    index = parameter.index(ausdruck)
    ergebnis = []
    for aufruf in re.finditer(r"(?<![\w.])" + re.escape(methode.group(1)) + r"\s*\(", text):
        if aufruf.start() == methode.start(1):
            continue
        args, _ = argumente(text, text.index("(", aufruf.start()))
        if len(args) != len(parameter):
            raise ValueError(f"Aufruf von {methode.group(1)} nicht auflösbar")
        wert = _literal(args[index], konstanten)
        if wert is None:
            raise ValueError(f"Registrierungsname nicht auflösbar: {args[index]}")
        ergebnis.append((wert, dict(zip(parameter, args))))
    if not ergebnis:
        raise ValueError(f"Keine Aufrufe für {methode.group(1)} gefunden")
    return ergebnis


def _registrieren(ergebnis, name, art, labels, einheit=None):
    if not name.startswith(("archiv.", "mail_versand_")):
        return
    basis = name.replace(".", "_")
    if einheit is not None:
        raise ValueError(f"Explizite baseUnit für {name} muss geprüft werden")
    if art == "Timer":
        reihen = [(basis + "_seconds_count", "Anzahl"), (basis + "_seconds_sum", "Sekunden"),
                  (basis + "_seconds_max", "Sekunden")]
    elif art == "Zähler":
        reihen = [(basis + "_total", "Anzahl")]
    else:
        if name not in GAUGE_EINHEITEN:
            raise ValueError(f"Fachliche Einheit der neuen Gauge prüfen: {name}")
        einheit = GAUGE_EINHEITEN[name]
        reihen = [(basis, einheit)]
    for reihe, einheit in reihen:
        wert = Kennzahl(art, frozenset(labels), einheit)
        if reihe in ergebnis and ergebnis[reihe] != wert:
            raise ValueError(f"Widersprüchliche Registrierungen: {reihe}")
        ergebnis[reihe] = wert


def kennzahlen_aus_java(root=ROOT):
    ergebnis = {}
    java = Path(root) / QUELLEN
    dateien = sorted(java.rglob("*.java"))
    if not dateien:
        raise ValueError("Keine Java-Quelldateien gefunden")
    for datei in dateien:
        text = ohne_kommentare(datei.read_text(encoding="utf-8"))
        if not re.search(r"\b(?:MeterRegistry|Metrics|Gauge|Counter|Timer|DistributionSummary)\b|@(?:Timed|Counted)", text):
            continue
        konstanten = dict(re.findall(r'\bString\s+(\w+)\s*=\s*"([^"\\]*)"\s*;', text))
        if re.search(r"@(?:Timed|Counted)\b|\bMetrics\s*\.", text):
            raise ValueError(f"{datei}: nicht unterstützte Metrikregistrierung")
        builder = re.compile(r"\b(Gauge|Counter|Timer|DistributionSummary)\s*\.\s*builder\s*\(")
        for treffer in builder.finditer(text):
            art = {"Gauge": "Gauge", "Counter": "Zähler", "Timer": "Timer"}.get(treffer.group(1))
            if art is None:
                raise ValueError(f"{datei}: DistributionSummary muss ergänzt werden")
            args, ende = argumente(text, text.index("(", treffer.start()))
            registrierung = re.search(r"\.register\s*\(", text[ende:])
            if not registrierung:
                raise ValueError(f"{datei}: Builder ohne erkennbare Registrierung")
            kette = text[ende:ende + registrierung.start()]
            if re.search(r"\.tags\s*\(", kette):
                raise ValueError(f"{datei}: tags()-Aufruf muss ergänzt werden")
            tag_aufrufe = list(re.finditer(r'\.tag\s*\(\s*"([^"]+)"\s*,', kette))
            if len(tag_aufrufe) != len(re.findall(r"\.tag\s*\(", kette)):
                raise ValueError(f"{datei}: dynamischer Labelname")
            labels = {m.group(1) for m in tag_aufrufe}
            for name, parameter in _namen(text, treffer.start(), args[0], konstanten):
                aktuelle_labels = set(labels)
                if parameter:
                    for label in labels:
                        bedingt = re.search(
                            r'if\s*\(\s*(\w+)\s*!=\s*null\s*\)\s*\{[^{}]*'
                            r'\.tag\s*\(\s*"' + re.escape(label) + r'"', kette
                        )
                        if bedingt and parameter.get(bedingt.group(1)) == "null":
                            aktuelle_labels.remove(label)
                _registrieren(ergebnis, name, art, aktuelle_labels,
                              "gesetzt" if re.search(r"\.baseUnit\s*\(", kette) else None)
        register = set(re.findall(r"\bMeterRegistry\s+(\w+)", text))
        direkt = re.compile(r"\b(" + "|".join(map(re.escape, sorted(register))) +
                            r")\s*\.\s*(counter|timer|gauge|summary)\s*\(") if register else None
        if direkt is None:
            continue
        for treffer in direkt.finditer(text):
            art = {"counter": "Zähler", "timer": "Timer"}.get(treffer.group(2))
            if art is None:
                raise ValueError(f"{datei}: direkter {treffer.group(2)}-Aufruf muss ergänzt werden")
            args, _ = argumente(text, text.index("(", treffer.start()))
            if len(args) % 2 != 1:
                raise ValueError(f"{datei}: Labelargumente nicht auflösbar")
            labels = [_literal(args[i], konstanten) for i in range(1, len(args), 2)]
            if None in labels:
                raise ValueError(f"{datei}: dynamischer Labelname")
            for name, _ in _namen(text, treffer.start(), args[0], konstanten):
                _registrieren(ergebnis, name, art, labels)
    if not ergebnis:
        raise ValueError("Keine Archiv-Kennzahlen registriert")
    return ergebnis


def pruefen(root=ROOT):
    root = Path(root)
    code = kennzahlen_aus_java(root)
    texte = {pfad: (root / pfad).read_text(encoding="utf-8") for pfad in DOKUMENTE}
    dokumentiert = {}
    befunde = []
    tabelle = False
    for nummer, zeile in enumerate(texte[DOKUMENTE[0]].splitlines(), 1):
        if zeile.startswith("| Name | Art | Tags | Einheit |"):
            tabelle = True
            continue
        if not tabelle:
            continue
        if not zeile.startswith("|"):
            break
        spalten = [s.strip() for s in zeile.strip("|").split("|")]
        if len(spalten) != 5:
            befunde.append(f"{DOKUMENTE[0]}:{nummer}: ungültige Tabellenzeile")
            continue
        namen = NAME.findall(spalten[0])
        labels = frozenset(re.findall(r"`([a-z][a-z0-9_]*)`", spalten[2]))
        for name in namen:
            if name in dokumentiert:
                befunde.append(f"{DOKUMENTE[0]}:{nummer}: {name} mehrfach dokumentiert")
            dokumentiert[name] = Kennzahl(spalten[1], labels, spalten[3])
    if not tabelle or not dokumentiert:
        befunde.append(f"{DOKUMENTE[0]}: Kennzahlentabelle fehlt oder ist leer")
    for name in sorted(code.keys() | dokumentiert.keys()):
        if name not in code:
            befunde.append(f"{name}: dokumentiert, aber nicht registriert")
        elif name not in dokumentiert:
            befunde.append(f"{name}: registriert, aber nicht dokumentiert")
        elif code[name] != dokumentiert[name]:
            befunde.append(f"{name}: Code {code[name]}, Dokumentation {dokumentiert[name]}")
    for pfad, text in texte.items():
        zaun = False
        for nummer, zeile in enumerate(text.splitlines(), 1):
            if re.match(r"^\s*(```|~~~)", zeile):
                zaun = not zaun
                continue
            if zaun:
                continue
            for span in re.findall(r"`([^`]+)`", zeile):
                for treffer in NAME.finditer(span):
                    name = treffer.group()
                    passend = [n for n in code if n.startswith(name[:-1])] if name.endswith("*") else [name]
                    if not passend or any(n not in code for n in passend):
                        befunde.append(f"{pfad}:{nummer}: unbekannte Kennzahl {name}")
                        continue
                    rest = span[treffer.end():]
                    tags = re.match(r"\{([^}]*)\}", rest)
                    if tags:
                        genannt = {teil.strip().split("=")[0] for teil in tags.group(1).split(",")}
                        if any(not genannt <= code[n].labels for n in passend):
                            befunde.append(f"{pfad}:{nummer}: unbekanntes Label bei {name}")
    return befunde


def main():
    try:
        befunde = pruefen()
    except (OSError, UnicodeError, ValueError) as fehler:
        print(f"Kennzahlenprüfung fehlgeschlagen: {fehler}", file=sys.stderr)
        return 2
    if befunde:
        print("\n".join(befunde))
        return 1
    print("Archiv-Kennzahlen und Dokumentation stimmen im statisch unterstützten Umfang überein.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
