"""Vergleicht ein Stapelprotokoll mit dem versionierten Erwartungsdatensatz."""

from __future__ import annotations

import argparse
import json
from pathlib import Path
from typing import Any


def _lesen(pfad: Path) -> Any:
    try:
        return json.loads(pfad.read_text(encoding="utf-8"))
    except json.JSONDecodeError as fehler:
        raise ValueError(f"{pfad}: JSON-Zeile {fehler.lineno}, Spalte {fehler.colno}: {fehler.msg}") from fehler


def _objekt(wert: Any, pfad: str) -> dict:
    if not isinstance(wert, dict):
        raise ValueError(f"{pfad} muss ein JSON-Objekt sein.")
    return wert


def _ganzzahl(wert: Any, pfad: str) -> int:
    if isinstance(wert, bool) or not isinstance(wert, int):
        raise ValueError(f"{pfad} muss eine Ganzzahl sein.")
    return wert


def _erwartung_pruefen(erwartung: Any) -> dict:
    daten = _objekt(erwartung, "Erwartung")
    if type(daten.get("version")) is not int or daten["version"] != 1:
        raise ValueError("Erwartung hat eine nicht unterstützte Version.")
    stapel = _objekt(daten.get("stapel"), "Erwartung.stapel")
    if stapel.get("profil") != "STAPEL":
        raise ValueError("Erwartung.stapel.profil muss STAPEL sein.")
    dokumente = daten.get("dokumente")
    bilanz = _objekt(daten.get("seitenbilanz"), "Erwartung.seitenbilanz")
    knapp_leere = daten.get("knappLeereSeiten")
    if not isinstance(dokumente, list) or not dokumente:
        raise ValueError("Erwartung.dokumente muss eine nicht leere Liste sein.")
    if not isinstance(knapp_leere, list) or any(
        isinstance(seite, bool) or not isinstance(seite, int) for seite in knapp_leere
    ):
        raise ValueError("Erwartung.knappLeereSeiten muss eine Liste von Ganzzahlen sein.")
    for feld in ("gescannt", "uebernommen", "verworfen", "knappLeer", "inhalt", "trenn", "ordner", "leer"):
        _ganzzahl(bilanz.get(feld), f"Erwartung.seitenbilanz.{feld}")
    if bilanz["gescannt"] != bilanz["uebernommen"] + bilanz["verworfen"]:
        raise ValueError("Erwartungs-Seitenbilanz: gescannt muss übernommen + verworfen entsprechen.")
    if bilanz["knappLeer"] != len(knapp_leere):
        raise ValueError("Erwartungs-Seitenbilanz: knappLeer stimmt nicht mit knappLeereSeiten überein.")
    if bilanz["gescannt"] != sum(bilanz[feld] for feld in ("inhalt", "trenn", "ordner", "leer")):
        raise ValueError("Erwartungs-Seitenbilanz: Kategorien summieren sich nicht auf gescannt.")
    if bilanz["uebernommen"] != bilanz["inhalt"]:
        raise ValueError("Erwartungs-Seitenbilanz: übernommen muss inhalt entsprechen.")
    if bilanz["verworfen"] != bilanz["trenn"] + bilanz["ordner"] + bilanz["leer"]:
        raise ValueError("Erwartungs-Seitenbilanz: verworfen muss trenn + ordner + leer entsprechen.")
    seiten_gesamt = _ganzzahl(stapel.get("seitenGesamt"), "Erwartung.stapel.seitenGesamt")
    if seiten_gesamt != bilanz["gescannt"]:
        raise ValueError("Erwartung.stapel.seitenGesamt stimmt nicht mit der Bilanz überein.")
    if len(knapp_leere) != len(set(knapp_leere)) or any(not 1 <= seite <= seiten_gesamt for seite in knapp_leere):
        raise ValueError("Erwartung.knappLeereSeiten enthält doppelte oder ungültige Seiten.")
    zugeordnete_seiten: list[int] = []
    for index, dokument in enumerate(dokumente, start=1):
        datensatz = _objekt(dokument, f"Erwartung.dokumente[{index}]")
        seiten = datensatz.get("seiten")
        bereich = _objekt(datensatz.get("seitenbereich"), f"Erwartung.dokumente[{index}].seitenbereich")
        if not isinstance(seiten, list) or not seiten or any(
            isinstance(seite, bool) or not isinstance(seite, int) for seite in seiten
        ):
            raise ValueError(f"Erwartung.dokumente[{index}].seiten muss eine Liste von Ganzzahlen sein.")
        von = _ganzzahl(bereich.get("von"), f"Erwartung.dokumente[{index}].seitenbereich.von")
        bis = _ganzzahl(bereich.get("bis"), f"Erwartung.dokumente[{index}].seitenbereich.bis")
        if von != min(seiten) or bis != max(seiten):
            raise ValueError(f"Erwartung.dokumente[{index}].seitenbereich stimmt nicht mit den Seiten überein.")
        if any(not 1 <= seite <= seiten_gesamt for seite in seiten):
            raise ValueError(f"Erwartung.dokumente[{index}].seiten enthält eine ungültige Seite.")
        if not isinstance(datensatz.get("kennung"), str):
            raise ValueError(f"Erwartung.dokumente[{index}].kennung fehlt.")
        if "artVorbelegt" not in datensatz or "ordnerHinweis" not in datensatz:
            raise ValueError(f"Erwartung.dokumente[{index}] benötigt Art- und Ordnerhinweis.")
        if not isinstance(datensatz.get("ohneTrennblatt"), bool):
            raise ValueError(f"Erwartung.dokumente[{index}].ohneTrennblatt muss ein Wahrheitswert sein.")
        zugeordnete_seiten.extend(seiten)
    if len(zugeordnete_seiten) != len(set(zugeordnete_seiten)):
        raise ValueError("Erwartung: Eine Inhaltsseite ist mehreren Dokumenten zugeordnet.")
    if len(zugeordnete_seiten) != bilanz["inhalt"]:
        raise ValueError("Erwartung: Dokumentseiten stimmen nicht mit der Inhaltsseitenzahl überein.")
    return daten


def _protokoll_lesen(protokoll: Any) -> tuple[dict | None, list[dict] | None, list[str]]:
    probleme: list[str] = []
    try:
        daten = _objekt(protokoll, "Stapelprotokoll")
        stapel = _objekt(daten.get("stapel"), "Stapelprotokoll.stapel")
        dokumente = daten.get("dokumente")
        if not isinstance(dokumente, list):
            raise ValueError("Stapelprotokoll.dokumente muss eine Liste sein.")
        return stapel, dokumente, probleme
    except ValueError as fehler:
        probleme.append(str(fehler))
        return None, None, probleme


def _hinweis(dokument: dict, index: int) -> dict | None:
    hinweis = dokument.get("hinweis")
    if isinstance(hinweis, str):
        try:
            hinweis = json.loads(hinweis)
        except json.JSONDecodeError as fehler:
            raise ValueError(f"dokumente[{index}].hinweis: ungültiges JSON.") from fehler
    if not isinstance(hinweis, dict):
        raise ValueError(f"dokumente[{index}].hinweis muss ein JSON-Objekt oder JSON-Text sein.")
    return hinweis


def vergleichen(erwartung: Any, protokoll: Any) -> list[str]:
    """Gibt alle Abweichungen zur Erwartung zurueck; eine leere Liste bedeutet Gate-Erfuellung."""
    erwartet = _erwartung_pruefen(erwartung)
    stapel, dokumente, probleme = _protokoll_lesen(protokoll)
    if stapel is None or dokumente is None:
        return probleme

    bilanz = erwartet["seitenbilanz"]
    for feld, erwartet_wert in (
        ("profil", erwartet["stapel"]["profil"]),
        ("status", "GETRENNT"),
        ("seiten", bilanz["gescannt"]),
        ("inhalt", bilanz["inhalt"]),
        ("trenn", bilanz["trenn"]),
        ("ordner", bilanz["ordner"]),
        ("leer", bilanz["leer"]),
        ("dokumente", len(erwartet["dokumente"])),
        ("bilanzOk", True),
    ):
        erhalten = stapel.get(feld)
        if erhalten != erwartet_wert or isinstance(erhalten, bool) != isinstance(erwartet_wert, bool):
            probleme.append(f"Stapel.{feld}: erwartet {erwartet_wert!r}, erhalten {erhalten!r}.")

    try:
        meldungen = stapel.get("meldungen")
        if not isinstance(meldungen, list):
            raise ValueError("Stapel.meldungen muss eine Liste sein.")
        knapp_gemeldet = []
        for index, meldung in enumerate(meldungen, start=1):
            eintrag = _objekt(meldung, f"Stapel.meldungen[{index}]")
            if eintrag.get("code") == "SEITE_KNAPP_LEER":
                knapp_gemeldet.append(_ganzzahl(eintrag.get("seite"), f"Stapel.meldungen[{index}].seite"))
        if sorted(knapp_gemeldet) != sorted(erwartet["knappLeereSeiten"]):
            probleme.append(
                f"Knapp-leere Seiten: erwartet {sorted(erwartet['knappLeereSeiten'])}, "
                f"erhalten {sorted(knapp_gemeldet)}."
            )
        if len(knapp_gemeldet) != bilanz["knappLeer"]:
            probleme.append(
                f"Stapel.knappLeer: erwartet {bilanz['knappLeer']}, erhalten {len(knapp_gemeldet)}."
            )
    except ValueError as fehler:
        probleme.append(str(fehler))

    if len(dokumente) != len(erwartet["dokumente"]):
        probleme.append(f"Dokumente: erwartet {len(erwartet['dokumente'])}, erhalten {len(dokumente)}.")
    for index, (soll, ist) in enumerate(zip(erwartet["dokumente"], dokumente), start=1):
        try:
            aktuell = _objekt(ist, f"Stapelprotokoll.dokumente[{index}]")
            seiten = aktuell.get("seiten")
            if not isinstance(seiten, list) or any(
                isinstance(seite, bool) or not isinstance(seite, int) for seite in seiten
            ):
                raise ValueError(f"dokumente[{index}].seiten muss eine Liste von Ganzzahlen sein.")
            hinweis = _hinweis(aktuell, index)
            bereich = _objekt(hinweis.get("seiten"), f"dokumente[{index}].hinweis.seiten")
            erwartet_felder = {
                "seiten": soll["seiten"],
                "artVorbelegt": soll["artVorbelegt"],
                "ordner": soll["ordnerHinweis"],
                "ohneTrennblatt": soll["ohneTrennblatt"],
                "seiten.von": soll["seitenbereich"]["von"],
                "seiten.bis": soll["seitenbereich"]["bis"],
            }
            erhalten_felder = {
                "seiten": seiten,
                "artVorbelegt": hinweis.get("artVorbelegt"),
                "ordner": hinweis.get("ordner"),
                "ohneTrennblatt": hinweis.get("ohneTrennblatt"),
                "seiten.von": bereich.get("von"),
                "seiten.bis": bereich.get("bis"),
            }
            for feld, erwartet_wert in erwartet_felder.items():
                erhalten = erhalten_felder[feld]
                if erhalten != erwartet_wert or isinstance(erhalten, bool) != isinstance(erwartet_wert, bool):
                    probleme.append(
                        f"Dokument {soll['kennung']} {feld}: erwartet {erwartet_wert!r}, erhalten {erhalten!r}."
                    )
        except ValueError as fehler:
            probleme.append(str(fehler))
    return probleme


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Vergleicht Stapelprotokoll und Probelauf-Erwartung.")
    parser.add_argument("erwartung", type=Path, help="erwartung.json aus dem Generator")
    parser.add_argument("stapelprotokoll", type=Path, help="Exportiertes Stapelprotokoll im JSON-Format")
    args = parser.parse_args(argv)
    try:
        erwartung = _erwartung_pruefen(_lesen(args.erwartung))
        protokoll = _lesen(args.stapelprotokoll)
    except (OSError, ValueError) as fehler:
        print("Gate Probelauf nicht erfüllt")
        print(f"- Vergleich abgebrochen: {fehler}")
        return 2
    probleme = vergleichen(erwartung, protokoll)
    if probleme:
        print("Gate Probelauf nicht erfüllt")
        for problem in probleme:
            print(f"- {problem}")
        return 1
    print("Gate Probelauf erfüllt")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
