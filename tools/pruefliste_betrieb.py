#!/usr/bin/env python3
"""Führt sichere Zusatzprüfungen zur Prüfliste Betrieb aus."""

import argparse
import subprocess
import sys
from pathlib import Path

try:
    from tools import pruefliste_container as pc
    from tools import pruefliste_routen as pr
except ModuleNotFoundError:
    import pruefliste_container as pc
    import pruefliste_routen as pr

MANUELLE_PUNKTE = (
    "A01", "A02", "A03", "A04", "A05", "A06", "A07", "A08", "A09",
    "A10", "A11", "A12", "A13", "A14", "A15",
    *(f"P-B11-{nummer:02}" for nummer in range(1, 11)),
    *(f"B13-P{nummer}" for nummer in range(1, 10)),
    "S01", "B10-Z5", "E01", "E02", "E03", "E04",
)

ROOT = Path(__file__).resolve().parents[1]
PRUEFUNGEN = (
    ("A05-SERVER", "Server", ROOT / "tools/ueberwachung_pruefen.py"),
    ("P-B11-07-GITHUB", "GitHub", ROOT / "tools/wechsel/vorflug.sh"),
)


class ArgumentParser(argparse.ArgumentParser):
    def error(self, message):
        self.exit(2, "Ungültiger Aufruf.\n")


def status_hilfspruefung(skript: Path) -> tuple[str, str]:
    if skript.name == "ueberwachung_pruefen.py":
        befehl = [sys.executable, str(skript)]
    else:
        befehl = ["bash", str(skript)]

    try:
        ergebnis = subprocess.run(
            befehl, capture_output=True, text=True, timeout=120, check=False
        )
    except (OSError, subprocess.TimeoutExpired):
        return "NICHT PRÜFBAR", "Hilfsprüfung konnte nicht abgeschlossen werden."

    if ergebnis.returncode == 0:
        return "OK", "Hilfsprüfung ohne Abweichung."
    if ergebnis.returncode == 1:
        return "ABWEICHUNG", "Hilfsprüfung meldet eine Abweichung."
    return "NICHT PRÜFBAR", "Hilfsprüfung konnte nicht vollständig ausgeführt werden."


def container_pruefen() -> list[str]:
    meldungen = []
    try:
        dienste = pc.compose_lesen(ROOT / "deploy/infomaniak/compose.yml")
    except pc.NichtPruefbar:
        return ["A02 A04 A07 P-B11-03 P-B11-04 P-B11-05 NICHT PRÜFBAR – Compose-Soll nicht lesbar."]
    for dienst, soll in dienste.items():
        try:
            ist = pc.container(dienst)
            felder = pc.pruefe_felder(soll, ist)
        except pc.NichtPruefbar:
            meldungen.append(f"A02 A04 A07 P-B11-03 P-B11-04 P-B11-05 {dienst} NICHT PRÜFBAR – Laufzeitangaben fehlen.")
            continue
        for kennung, bestanden in felder.items():
            meldungen.append(f"{kennung} {dienst} {'OK' if bestanden else 'ABWEICHUNG'}")
        for name in sorted(soll.get("secrets", [])):
            ziel = f"/run/secrets/{name}"
            treffer = [m for m in ist["mounts"] if m.get("Destination") == ziel]
            if len(treffer) == 1 and not all(k in treffer[0] for k in ("Type", "RW", "Source")):
                status = "NICHT PRÜFBAR"
            else:
                zugewiesen = (len(treffer) == 1 and treffer[0]["Type"] == "bind"
                              and treffer[0]["RW"] is False
                              and Path(treffer[0]["Source"]).name == name)
                status = "OK" if zugewiesen else "ABWEICHUNG"
            meldungen.append(f"A07-DATEI {dienst} {name} {status}")
        try:
            daten = pc.secret_metadaten(soll, ist)
        except pc.NichtPruefbar:
            meldungen.append(f"P-B11-05 {dienst} NICHT PRÜFBAR – Dateieigenschaften fehlen.")
        else:
            for name, uid, gid, modus in daten:
                meldungen.append(f"P-B11-05 {dienst} {name} VON HAND – Eigentümer {uid}, Gruppe {gid}, Rechte {modus:04o}.")
            if not daten:
                meldungen.append(f"P-B11-05 {dienst} OK – Keine zugewiesenen Secret-Dateien.")
    return meldungen


def main() -> int:
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--sicherungsverzeichnis", type=Path, help="Freigegebenes Sicherungsverzeichnis")
    args = parser.parse_args()

    abweichung = False
    unvollstaendig = False
    for kennung, bereich, skript in PRUEFUNGEN:
        status, begruendung = status_hilfspruefung(skript)
        print(f"{kennung} {status} – {bereich}: {begruendung}")
        abweichung |= status == "ABWEICHUNG"
        unvollstaendig |= status == "NICHT PRÜFBAR"

    for meldung in container_pruefen():
        print(meldung)
        abweichung |= " ABWEICHUNG" in meldung
        unvollstaendig |= " NICHT PRÜFBAR" in meldung

    for meldung in pr.pruefen(ROOT / "deploy/infomaniak/oeffentliche-routen.json"):
        print(meldung)
        abweichung |= " ABWEICHUNG" in meldung
        unvollstaendig |= " NICHT PRÜFBAR" in meldung

    if args.sicherungsverzeichnis is None:
        print("B13-P9 NICHT PRÜFBAR – Sicherungsverzeichnis nicht angegeben.")
        unvollstaendig = True
    else:
        try:
            ordner, anzahl, alter = pc.sicherungsartefakte(args.sicherungsverzeichnis)
            print(f"B13-P9 VON HAND – Arbeitsverzeichnisse: {ordner}, Dateien: {anzahl}, ältestes in Stunden: {alter}; Laufstatus und Frist vergleichen.")
        except pc.NichtPruefbar:
            print("B13-P9 NICHT PRÜFBAR – Dateieigenschaften nicht vollständig lesbar.")
            unvollstaendig = True

    for kennung in MANUELLE_PUNKTE:
        rest = {
            "A02": "Netzmitglieder, Firewall, Erreichbarkeit und Einmaldienste.",
            "A04": "Mounts, Image-Identität und Einmaldienste.",
            "A05": "Budget, Messung und Alarmnachweis.",
            "A07": "Vollständiger Quellpfad, Dateirechte, andere Apps, Umgebungszuordnung und Testzugänge.",
            "P-B11-03": "Host, weitere Socket-Zuordnungen, Zugriffsrechte, Überwachung und Wartungsstand.",
            "P-B11-04": "Netzmitglieder, Firewall und weitere Umgebungen.",
            "P-B11-05": "Sollwerte für Eigentümer und Rechte, Verschlüsselung und Bereinigung.",
            "P-B11-07": "Deploy-Zugang und Protokollumfang.",
            "B13-P9": "Laufstatus, Aufbewahrungsfrist und weitere Artefakte.",
            "S01": "Geschützte Traefik-Ansicht und passive Baseline.",
            "B10-Z5": "Bestätigte Schweizer Ausgangsadresse und Abgleich mit der Geo-Sperre.",
        }.get(kennung, "Geschützte Ansicht oder Nachweis erforderlich.")
        print(f"{kennung} VON HAND – {rest}")

    return 1 if abweichung else 2 if unvollstaendig else 0


if __name__ == "__main__":
    sys.exit(main())
