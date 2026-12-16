#!/usr/bin/env python3
"""Führt sichere Zusatzprüfungen zur Prüfliste Betrieb aus."""

import subprocess
import sys
from pathlib import Path

MANUELLE_PUNKTE = (
    "A01", "A02", "A03", "A04", "A05", "A06", "A07", "A08", "A09",
    "A10", "A11", "A12", "A13", "A14", "A15",
    *(f"P-B11-{nummer:02}" for nummer in range(1, 10)),
    *(f"B13-P{nummer}" for nummer in range(1, 10)),
    "S01", "E01", "E02", "E03", "E04",
)

ROOT = Path(__file__).resolve().parents[1]
PRUEFUNGEN = (
    ("A05-SERVER", "Server", ROOT / "tools/ueberwachung_pruefen.py"),
    ("P-B11-07-GITHUB", "GitHub", ROOT / "tools/wechsel/vorflug.sh"),
)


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
        return "ABWEICHUNG", "Hilfsprüfung konnte nicht abgeschlossen werden."

    if ergebnis.returncode == 0:
        return "OK", "Hilfsprüfung ohne Abweichung."
    if ergebnis.returncode == 1:
        return "ABWEICHUNG", "Hilfsprüfung meldet eine Abweichung."
    return "ABWEICHUNG", "Hilfsprüfung konnte nicht vollständig ausgeführt werden."


def main() -> int:
    if len(sys.argv) != 1:
        print("Aufruf ohne Argumente erwartet.", file=sys.stderr)
        return 2

    abweichung = False
    for kennung, bereich, skript in PRUEFUNGEN:
        status, begruendung = status_hilfspruefung(skript)
        print(f"{kennung} {status} – {bereich}: {begruendung}")
        abweichung |= status == "ABWEICHUNG"

    for kennung in MANUELLE_PUNKTE:
        print(f"{kennung} VON HAND – Geschützte Ansicht oder Nachweis erforderlich.")

    return 1 if abweichung else 0


if __name__ == "__main__":
    sys.exit(main())
