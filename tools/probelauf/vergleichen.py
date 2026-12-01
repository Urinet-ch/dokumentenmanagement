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
    leere_seiten = daten.get("leereSeiten")
    knapp_leere = daten.get("knappLeereSeiten")
    if not isinstance(dokumente, list) or not dokumente:
        raise ValueError("Erwartung.dokumente muss eine nicht leere Liste sein.")
    if not isinstance(leere_seiten, list) or any(
        isinstance(seite, bool) or not isinstance(seite, int) for seite in leere_seiten
    ):
        raise ValueError("Erwartung.leereSeiten muss eine Liste von Ganzzahlen sein.")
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
    if len(leere_seiten) != len(set(leere_seiten)) or any(
        not 1 <= seite <= seiten_gesamt for seite in leere_seiten
    ):
        raise ValueError("Erwartung.leereSeiten enthält doppelte oder ungültige Seiten.")
    if not set(knapp_leere).issubset(leere_seiten):
        raise ValueError("Erwartung.knappLeereSeiten muss in Erwartung.leereSeiten enthalten sein.")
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
    sonderseiten = [
        seite
        for eintrag in stapel.get("trennblaetter", [])
        for seite in eintrag.get("seiten", [])
    ] + [
        seite
        for eintrag in stapel.get("ordnerDeckblaetter", [])
        for seite in eintrag.get("seiten", [])
    ]
    kategorisierte_seiten = set(zugeordnete_seiten) | set(leere_seiten) | set(sonderseiten)
    if len(sonderseiten) != len(set(sonderseiten)) or kategorisierte_seiten != set(
        range(1, seiten_gesamt + 1)
    ):
        raise ValueError("Erwartung: Inhalts-, Trennblatt-, Deckblatt- und Leerseiten müssen eindeutig sein.")
    if len(leere_seiten) != bilanz["leer"]:
        raise ValueError("Erwartung.leereSeiten stimmt nicht mit der Zahl der Leerseiten überein.")
    return daten


def _protokoll_lesen(
    protokoll: Any,
) -> tuple[dict | None, list[dict] | None, list[dict] | None, list[dict] | None, list[str]]:
    probleme: list[str] = []
    try:
        daten = _objekt(protokoll, "Stapelprotokoll")
        try:
            stapel = _objekt(daten.get("stapel"), "Stapelprotokoll.stapel")
        except ValueError as fehler:
            probleme.append(str(fehler))
            stapel = {}
        dokumente = daten.get("dokumente")
        if not isinstance(dokumente, list):
            probleme.append("Stapelprotokoll.dokumente muss eine Liste sein.")
            dokumente = []
        if "seiten" not in daten and "meldungen" not in daten:
            meldungen = stapel.get("meldungen")
            if not isinstance(meldungen, list):
                probleme.append("Stapel.meldungen muss eine Liste sein.")
                meldungen = []
            return stapel, dokumente, meldungen, None, probleme

        meldungen = daten.get("meldungen")
        seiten = daten.get("seiten")
        if not isinstance(meldungen, list):
            probleme.append("Stapelprotokoll.meldungen muss eine Liste sein.")
            meldungen = []
        if not isinstance(seiten, list):
            probleme.append("Stapelprotokoll.seiten muss eine Liste sein.")
            seiten = []
        ids: set[str] = set()
        dokument_seiten: dict[str, list[tuple[int, int]]] = {}
        bereiche: dict[str, tuple[int, int]] = {}
        for index, roh in enumerate(dokumente, start=1):
            dokument = _objekt(roh, f"Stapelprotokoll.dokumente[{index}]")
            identitaet = dokument.get("id")
            if not isinstance(identitaet, str) or not identitaet or identitaet in ids:
                raise ValueError(f"Stapelprotokoll.dokumente[{index}].id muss eindeutig sein.")
            ids.add(identitaet)
            von = _ganzzahl(dokument.get("von"), f"dokumente[{index}].von")
            bis = _ganzzahl(dokument.get("bis"), f"dokumente[{index}].bis")
            if von < 1 or bis < von:
                raise ValueError(f"dokumente[{index}] hat einen ungültigen Seitenbereich.")
            dokument_seiten[identitaet] = []
            bereiche[identitaet] = (von, bis)

        nummern: set[int] = set()
        seiten_nach_nummer: dict[int, dict] = {}
        for index, roh in enumerate(seiten, start=1):
            seite = _objekt(roh, f"Stapelprotokoll.seiten[{index}]")
            nummer = _ganzzahl(seite.get("nummer"), f"seiten[{index}].nummer")
            if nummer < 1 or nummer in nummern:
                raise ValueError(f"seiten[{index}].nummer muss eindeutig und positiv sein.")
            nummern.add(nummer)
            dokument_id = seite.get("dokumentId")
            im_dokument = seite.get("seiteImDokument")
            if dokument_id is None:
                if im_dokument is not None:
                    raise ValueError(f"seiten[{index}].seiteImDokument benötigt eine dokumentId.")
            elif not isinstance(dokument_id, str) or dokument_id not in ids:
                raise ValueError(f"seiten[{index}].dokumentId verweist auf kein Stapeldokument.")
            else:
                dokument_seiten[dokument_id].append(
                    (nummer, _ganzzahl(im_dokument, f"seiten[{index}].seiteImDokument"))
                )
            if not isinstance(seite.get("knappLeer"), bool):
                raise ValueError(f"seiten[{index}].knappLeer muss ein Wahrheitswert sein.")
            seiten_nach_nummer[nummer] = seite

        for identitaet, zuordnung in dokument_seiten.items():
            sortiert = sorted(zuordnung)
            dokument_seiten[identitaet] = [nummer for nummer, _ in sortiert]
            if [position for _, position in sortiert] != list(range(1, len(sortiert) + 1)):
                raise ValueError(f"Dokument {identitaet} hat ungültige seiteImDokument-Werte.")
        normalisierte = []
        for dokument in dokumente:
            identitaet = dokument["id"]
            normalisierte.append({
                "seiten": dokument_seiten[identitaet],
                "von": bereiche[identitaet][0],
                "bis": bereiche[identitaet][1],
            })
        return stapel, normalisierte, meldungen, seiten_nach_nummer, probleme
    except ValueError as fehler:
        probleme.append(str(fehler))
        return None, None, None, None, probleme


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


def _knapp_leere_meldungen(meldungen: list[dict]) -> list[int]:
    knapp_gemeldet = []
    for index, meldung in enumerate(meldungen, start=1):
        eintrag = _objekt(meldung, f"Stapelprotokoll.meldungen[{index}]")
        if eintrag.get("code") == "SEITE_KNAPP_LEER":
            knapp_gemeldet.append(_ganzzahl(eintrag.get("seite"), f"Stapelprotokoll.meldungen[{index}].seite"))
    if len(knapp_gemeldet) != len(set(knapp_gemeldet)):
        raise ValueError("Stapelprotokoll.meldungen enthält doppelte knapp-leere Seiten.")
    return knapp_gemeldet


def _vergleichen(erwartung: Any, protokoll: Any) -> tuple[list[str], list[str]]:
    erwartet = _erwartung_pruefen(erwartung)
    stapel, dokumente, meldungen, seiten, probleme = _protokoll_lesen(protokoll)
    if stapel is None or dokumente is None:
        return probleme, []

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

    bemerkungen = []
    try:
        knapp_gemeldet = _knapp_leere_meldungen(meldungen)
        if not set(erwartet["knappLeereSeiten"]).issubset(knapp_gemeldet):
            probleme.append(
                f"Knapp-leere Pflichtseiten fehlen: erwartet mindestens "
                f"{sorted(erwartet['knappLeereSeiten'])}, erhalten {sorted(knapp_gemeldet)}."
            )
        nicht_leer = set(knapp_gemeldet) - set(erwartet["leereSeiten"])
        if nicht_leer:
            probleme.append(
                f"Knapp-leere Seiten ausserhalb der erwarteten Leerseiten: {sorted(nicht_leer)}."
            )
        zusaetzlich = sorted(set(knapp_gemeldet) - set(erwartet["knappLeereSeiten"]))
        if zusaetzlich:
            bemerkungen.append(
                f"Zusätzliche knapp-leere Seiten {zusaetzlich} liegen auf erwarteten Leerseiten."
            )
        if seiten is not None:
            knapp_aus_seiten = {
                nummer for nummer, seite in seiten.items() if seite["knappLeer"]
            }
            if knapp_aus_seiten != set(knapp_gemeldet):
                probleme.append(
                    f"Knapp-leer-Markierungen und Meldungen weichen ab: "
                    f"{sorted(knapp_aus_seiten)} gegenüber {sorted(knapp_gemeldet)}."
                )
            if set(seiten) != set(range(1, bilanz["gescannt"] + 1)):
                probleme.append("Stapelprotokoll.seiten muss jede gescannte Seite genau einmal enthalten.")
            erwartete_typen = {
                nummer: "INHALT"
                for dokument in erwartet["dokumente"]
                for nummer in dokument["seiten"]
            }
            erwartete_typen.update({
                nummer: "TRENN"
                for eintrag in erwartet["stapel"]["trennblaetter"]
                for nummer in eintrag["seiten"]
            })
            erwartete_typen.update({
                nummer: "ORDNER"
                for eintrag in erwartet["stapel"]["ordnerDeckblaetter"]
                for nummer in eintrag["seiten"]
            })
            erwartete_typen.update({nummer: "LEER" for nummer in erwartet["leereSeiten"]})
            for nummer, typ in erwartete_typen.items():
                if nummer in seiten and seiten[nummer].get("typ") != typ:
                    probleme.append(
                        f"Seite {nummer} Typ: erwartet {typ!r}, erhalten {seiten[nummer].get('typ')!r}."
                    )
        knapp_anzahl = stapel.get("knappLeer")
        if knapp_anzahl is not None and _ganzzahl(knapp_anzahl, "Stapel.knappLeer") != len(knapp_gemeldet):
            probleme.append(
                f"Stapel.knappLeer: erwartet {len(knapp_gemeldet)}, erhalten {knapp_anzahl}."
            )
    except ValueError as fehler:
        probleme.append(str(fehler))

    if len(dokumente) != len(erwartet["dokumente"]):
        probleme.append(f"Dokumente: erwartet {len(erwartet['dokumente'])}, erhalten {len(dokumente)}.")
    for index, (soll, ist) in enumerate(zip(erwartet["dokumente"], dokumente), start=1):
        try:
            aktuell = _objekt(ist, f"Stapelprotokoll.dokumente[{index}]")
            seiten = aktuell.get("seiten")
            if not isinstance(seiten, list):
                raise ValueError(f"dokumente[{index}].seiten muss eine Liste sein.")
            if "hinweis" not in aktuell:
                erhalten_felder = {
                    "seiten": seiten,
                    "seiten.von": aktuell.get("von"),
                    "seiten.bis": aktuell.get("bis"),
                }
                erwartet_felder = {
                    "seiten": soll["seiten"],
                    "seiten.von": soll["seitenbereich"]["von"],
                    "seiten.bis": soll["seitenbereich"]["bis"],
                }
            else:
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
    return probleme, bemerkungen


def vergleichen(erwartung: Any, protokoll: Any) -> list[str]:
    """Gibt Gate-Abweichungen zurueck; eine leere Liste bedeutet Gate-Erfuellung."""
    return _vergleichen(erwartung, protokoll)[0]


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
    probleme, bemerkungen = _vergleichen(erwartung, protokoll)
    if probleme:
        print("Gate Probelauf nicht erfüllt")
        for problem in probleme:
            print(f"- {problem}")
        return 1
    for bemerkung in bemerkungen:
        print(f"Bemerkung: {bemerkung}")
    print("Gate Probelauf erfüllt")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
