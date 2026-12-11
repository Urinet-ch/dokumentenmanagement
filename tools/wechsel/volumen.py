import argparse
import json
import re

from tools.wechsel.gemeinsam import Docker, WechselFehler, compose_basis


ALIASE = ("daten", "arbeit", "ocr_arbeit", "eingang")
PROJEKT_LABEL = "com.docker.compose.project"
VOLUMEN_LABEL = "com.docker.compose.volume"
VOLUMENNAME = re.compile(r"^[A-Za-z0-9][A-Za-z0-9_.-]*$")


def compose_volumen(docker, compose, projekt):
    ausgabe = docker.run([*compose_basis(docker, compose, projekt), "config", "--format", "json"])
    try:
        modell = json.loads(ausgabe)
        volumen = modell["volumes"]
    except (json.JSONDecodeError, KeyError, TypeError) as exc:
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


def vorhandene_volumen(docker):
    return set(docker.run(["volume", "ls", "--format", "{{.Name}}"]).splitlines())


def pruefe_neue_volumen(docker, compose_a, compose_b, projekt):
    alte = compose_volumen(docker, compose_a, projekt)
    neue = compose_volumen(docker, compose_b, projekt)
    gleich = [alias for alias in ALIASE if alte[alias] == neue[alias]]
    if gleich:
        raise WechselFehler(f"Stufe B verwendet noch A-Volumes: {', '.join(gleich)}.")
    belegt = set(neue.values()) & vorhandene_volumen(docker)
    if belegt:
        raise WechselFehler("Mindestens ein vorgesehenes B-Volume existiert bereits; manuell inventarisieren.")
    print("Prüfung ok: alle vier B-Volumes sind neu und noch nicht angelegt.")


def entferne_alte_volumen(docker, compose_a, compose_b, projekt, loeschen=False):
    alte = compose_volumen(docker, compose_a, projekt)
    neue = compose_volumen(docker, compose_b, projekt)
    if set(alte.values()) & set(neue.values()):
        raise WechselFehler("A- und B-Compose teilen Volumes; keine Bereinigung möglich.")
    ist = vorhandene_volumen(docker)
    if not set(neue.values()).issubset(ist):
        raise WechselFehler("B-Volumes fehlen; erst den freigegebenen Deploy abschliessen.")
    if not set(alte.values()).issubset(ist):
        raise WechselFehler("A-Volume-Inventar ist unvollständig; Abbruch.")

    for alias, name in alte.items():
        try:
            daten = json.loads(docker.run(["volume", "inspect", name]))
            labels = daten[0]["Labels"] or {}
        except (json.JSONDecodeError, IndexError, KeyError, TypeError) as exc:
            raise WechselFehler(f"Compose-Eigentümerschaft von Volume {alias} ist unklar.") from exc
        if labels.get(PROJEKT_LABEL) != projekt or labels.get(VOLUMEN_LABEL) != alias:
            raise WechselFehler(f"Volume {alias} gehört nicht eindeutig zum erwarteten Compose-Projekt.")
        container = docker.run(["ps", "-aq", "--filter", f"volume={name}"]).splitlines()
        if container:
            raise WechselFehler(f"Volume {alias} ist noch an Container gebunden; nicht löschen.")

    if not loeschen:
        print("Trockenlauf: vier unbenutzte A-Volumes würden entfernt; B-Volumes bleiben unangetastet.")
        return
    for name in alte.values():
        docker.run(["volume", "rm", name])
    if set(alte.values()) & vorhandene_volumen(docker):
        raise WechselFehler("Mindestens ein altes Volume ist nach dem Löschen noch vorhanden.")
    print("Vier unbenutzte A-Volumes entfernt.")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Prüft frische Compose-Volumes oder entfernt alte A-Volumes.")
    unter = parser.add_subparsers(dest="aktion", required=True)
    for aktion in ("pruefen", "alte-entfernen"):
        teil = unter.add_parser(aktion)
        teil.add_argument("--stufe-a-compose", required=True)
        teil.add_argument("--stufe-b-compose", required=True)
        teil.add_argument("--projekt", required=True)
        teil.add_argument("--docker", default="docker")
        if aktion == "alte-entfernen":
            teil.add_argument("--loeschen", action="store_true", help="Alte A-Volumes tatsächlich entfernen")
    args = parser.parse_args(argv)
    try:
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
