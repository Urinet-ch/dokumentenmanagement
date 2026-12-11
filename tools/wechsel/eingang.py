import argparse

from tools.wechsel.gemeinsam import Docker, WechselFehler, compose_basis


DIENSTE = ("api", "sftp")


def eingang_steuern(docker, compose, projekt, aktion, ausfuehren=False):
    basis = compose_basis(docker, compose, projekt)
    if aktion not in ("stoppen", "starten"):
        raise WechselFehler("Aktion muss stoppen oder starten sein.")
    befehl = [*basis, "stop" if aktion == "stoppen" else "start", *DIENSTE]
    if not ausfuehren:
        print(f"Trockenlauf: {aktion} würde API und Scan-Eingang betreffen.")
        return
    docker.run(befehl)
    laufend = docker.run([
        *basis, "ps", "--status", "running", "--services", *DIENSTE,
    ]).splitlines()
    if aktion == "stoppen" and set(laufend) & set(DIENSTE):
        raise WechselFehler("API oder Scan-Eingang läuft nach dem Stopp weiter.")
    if aktion == "starten" and not set(DIENSTE).issubset(set(laufend)):
        raise WechselFehler("API und Scan-Eingang sind nicht beide gestartet.")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Stoppt oder startet die Eingänge lokal.")
    parser.add_argument("aktion", choices=("stoppen", "starten"))
    parser.add_argument("--compose-datei", required=True)
    parser.add_argument("--projekt", required=True)
    parser.add_argument("--docker", default="docker")
    parser.add_argument("--ausfuehren", action="store_true", help="Änderung tatsächlich ausführen")
    args = parser.parse_args(argv)
    try:
        eingang_steuern(
            Docker(args.docker), args.compose_datei, args.projekt, args.aktion, args.ausfuehren,
        )
    except WechselFehler as exc:
        parser.exit(2, f"Fehler: {exc}\n")


if __name__ == "__main__":
    main()
