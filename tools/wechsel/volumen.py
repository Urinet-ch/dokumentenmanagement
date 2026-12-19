import argparse
import json
import re

from tools.wechsel.gemeinsam import Docker, WechselFehler, compose_basis, pruefe_rechner


ALIASE = ("daten", "arbeit", "ocr_arbeit", "eingang")
NEU_ALIASE = ("daten", "arbeit", "ocr_arbeit")
PROJEKT = "archiv"
A_VOLUMEN = {
    "daten": "archiv_daten",
    "arbeit": "archiv_arbeit",
    "ocr_arbeit": "archiv_ocr_arbeit",
    "eingang": "archiv_eingang",
}
B_VOLUMEN = {
    "daten": "archiv_daten_b",
    "arbeit": "archiv_arbeit_b",
    "ocr_arbeit": "archiv_ocr_arbeit_b",
    "eingang": "archiv_eingang",
}
PROJEKT_LABEL = "com.docker.compose.project"
VOLUMEN_LABEL = "com.docker.compose.volume"
VOLUMENNAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]*$")


def compose_modell(docker, compose, projekt):
    ausgabe = docker.run([*compose_basis(docker, compose, projekt), "config", "--format", "json"])
    try:
        return json.loads(ausgabe)
    except (json.JSONDecodeError, KeyError, TypeError) as exc:
        raise WechselFehler("Compose-Konfiguration konnte nicht ausgewertet werden.") from exc


def compose_volumen(docker, compose, projekt):
    modell = compose_modell(docker, compose, projekt)
    try:
        volumen = modell["volumes"]
    except (KeyError, TypeError) as exc:
        raise WechselFehler("Compose-Volumes konnten nicht ausgewertet werden.") from exc
    ergebnis = {}
    for alias in ALIASE:
        definition = volumen.get(alias)
        if not isinstance(definition, dict) or definition.get("external"):
            raise WechselFehler(f"Compose-Volume {alias} fehlt oder ist extern.")
        name = definition.get("name")
        if not isinstance(name, str) or not VOLUMENNAME.fullmatch(name):
            raise WechselFehler(f"Compose-Volume {alias} hat keinen eindeutigen Namen.")
        ergebnis[alias] = name
    return ergebnis


def pruefe_stufe(docker, compose, projekt, erwartet):
    modell = compose_modell(docker, compose, projekt)
    try:
        api = modell["services"]["api"]
        umgebung = api["environment"]
        stufe = umgebung["ARCHIV_STUFE"]
    except (KeyError, TypeError) as exc:
        raise WechselFehler(f"Compose-Datei ist keine eindeutig konfigurierte Stufe {erwartet}.") from exc
    if not isinstance(stufe, str) or stufe != erwartet:
        raise WechselFehler(f"Erwartet wurde Stufe {erwartet}, gefunden wurde {stufe!r}.")


def pruefe_wechsel_volumen(alte, neue):
    if alte != A_VOLUMEN:
        raise WechselFehler("Stufe-A-Compose muss exakt die freigegebenen A-Volume-Namen verwenden.")
    if neue != B_VOLUMEN:
        raise WechselFehler("Stufe-B-Compose muss exakt die freigegebenen B-Volume-Namen verwenden.")


def vorhandene_volumen(docker):
    return set(docker.run(["volume", "ls", "--format", "{{.Name}}"]).splitlines())


def pruefe_volume_eigentuemer(docker, alias, name, projekt):
    try:
        daten = json.loads(docker.run(["volume", "inspect", name]))
        labels = daten[0]["Labels"] or {}
    except (json.JSONDecodeError, IndexError, KeyError, TypeError) as exc:
        raise WechselFehler(f"Compose-Eigentümerschaft von Volume {alias} ist unklar.") from exc
    if labels.get(PROJEKT_LABEL) != projekt or labels.get(VOLUMEN_LABEL) != alias:
        raise WechselFehler(f"Volume {alias} gehört nicht eindeutig zum erwarteten Compose-Projekt.")


def pruefe_neue_volumen(docker, compose_a, compose_b, projekt):
    if projekt != PROJEKT:
        raise WechselFehler(f"Nur das freigegebene Compose-Projekt {PROJEKT} ist zulässig.")
    pruefe_stufe(docker, compose_a, projekt, "A")
    pruefe_stufe(docker, compose_b, projekt, "B")
    alte = compose_volumen(docker, compose_a, projekt)
    neue = compose_volumen(docker, compose_b, projekt)
    pruefe_wechsel_volumen(alte, neue)
    if alte["eingang"] != neue["eingang"]:
        raise WechselFehler("Das Scan-Eingangs-Volume muss gemäss Stufe-B-Compose gemeinsam bleiben.")
    gleich = [alias for alias in NEU_ALIASE if alte[alias] == neue[alias]]
    if gleich:
        raise WechselFehler(f"Stufe B verwendet noch A-Volumes: {', '.join(gleich)}.")
    if len(set(neue.values())) != len(ALIASE):
        raise WechselFehler("Stufe B verwendet doppelte Volume-Namen.")
    belegt = {neue[alias] for alias in NEU_ALIASE} & vorhandene_volumen(docker)
    if belegt:
        raise WechselFehler("Mindestens ein vorgesehenes B-Volume existiert bereits; manuell inventarisieren.")
    print("Prüfung ok: Daten-, Arbeits- und OCR-B-Volumes sind neu; Scan-Eingang bleibt gemeinsam.")


def entferne_alte_volumen(docker, compose_a, compose_b, projekt, loeschen=False):
    if projekt != PROJEKT:
        raise WechselFehler(f"Nur das freigegebene Compose-Projekt {PROJEKT} ist zulässig.")
    pruefe_stufe(docker, compose_a, projekt, "A")
    pruefe_stufe(docker, compose_b, projekt, "B")
    alte = compose_volumen(docker, compose_a, projekt)
    neue = compose_volumen(docker, compose_b, projekt)
    pruefe_wechsel_volumen(alte, neue)
    if alte["eingang"] != neue["eingang"]:
        raise WechselFehler("Das Scan-Eingangs-Volume muss gemäss Stufe-B-Compose gemeinsam bleiben.")
    if len(set(alte.values())) != len(ALIASE) or len(set(neue.values())) != len(ALIASE):
        raise WechselFehler("Compose-Dateien verwenden doppelte Volume-Namen.")
    if set(alte[alias] for alias in NEU_ALIASE) & set(neue.values()):
        raise WechselFehler("Ein B-Volume überschneidet sich mit einem zu bereinigenden A-Volume.")
    ist = vorhandene_volumen(docker)
    if not set(neue.values()).issubset(ist):
        raise WechselFehler("B-Volumes fehlen; erst den freigegebenen Deploy abschliessen.")
    fehlend = set(alte[alias] for alias in NEU_ALIASE) - ist

    for alias, name in neue.items():
        pruefe_volume_eigentuemer(docker, alias, name, projekt)

    for alias in NEU_ALIASE:
        name = alte[alias]
        if name not in ist:
            continue
        pruefe_volume_eigentuemer(docker, alias, name, projekt)
        container = docker.run(["ps", "-aq", "--filter", f"volume={name}"]).splitlines()
        if container:
            raise WechselFehler(f"Volume {alias} ist noch an Container gebunden; nicht löschen.")

    if not loeschen:
        print(
            f"Trockenlauf: {len(ist.intersection(alte[a] for a in NEU_ALIASE))} unbenutzte "
            f"A-Volumes würden entfernt; {len(fehlend)} sind bereits entfernt. "
            "Scan-Eingangs-Volume bleibt bestehen."
        )
        return
    for name in (alte[alias] for alias in NEU_ALIASE if alte[alias] in ist):
        docker.run(["volume", "rm", name])
    if set(alte[alias] for alias in NEU_ALIASE) & vorhandene_volumen(docker):
        raise WechselFehler("Mindestens ein altes Volume ist nach dem Löschen noch vorhanden.")
    print(f"Drei A-Volumes entfernt oder bereits entfernt; Scan-Eingangs-Volume bleibt bestehen.")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Prüft frische Compose-Volumes oder entfernt alte A-Volumes.")
    unter = parser.add_subparsers(dest="aktion", required=True)
    for aktion in ("pruefen", "alte-entfernen"):
        teil = unter.add_parser(aktion)
        teil.add_argument("--stufe-a-compose", required=True)
        teil.add_argument("--stufe-b-compose", required=True)
        teil.add_argument("--projekt", required=True)
        teil.add_argument("--rechner-bestaetigen", required=True,
                          help="Muss exakt dem lokal bestätigten Zielrechner entsprechen.")
        teil.add_argument("--docker", default="docker")
        if aktion == "alte-entfernen":
            teil.add_argument("--loeschen", action="store_true", help="Alte A-Volumes tatsächlich entfernen")
    args = parser.parse_args(argv)
    try:
        pruefe_rechner(args.rechner_bestaetigen)
        if args.projekt != PROJEKT:
            raise WechselFehler(f"Nur das freigegebene Compose-Projekt {PROJEKT} ist zulässig.")
        docker = Docker(args.docker)
        if args.aktion == "pruefen":
            pruefe_neue_volumen(docker, args.stufe_a_compose, args.stufe_b_compose, args.projekt)
        else:
            entferne_alte_volumen(
                docker, args.stufe_a_compose, args.stufe_b_compose, args.projekt, args.loeschen,
            )
    except WechselFehler as exc:
        parser.exit(2, f"Fehler: {exc}\n")


if __name__ == "__main__":
    main()
