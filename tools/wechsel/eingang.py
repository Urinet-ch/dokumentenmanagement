import argparse
import json
import socket

from tools.wechsel.gemeinsam import Docker, WechselFehler, compose_basis


DIENSTE = ("api", "sftp")


def pruefe_ziel(docker, basis, projekt, rechner):
    if rechner != socket.gethostname():
        raise WechselFehler("Die Rechnerbestätigung stimmt nicht mit diesem Rechner überein.")
    try:
        modell = json.loads(docker.run([*basis, "config", "--format", "json"]))
        dienste = modell["services"]
    except (json.JSONDecodeError, KeyError, TypeError) as exc:
        raise WechselFehler("Compose-Dienste konnten nicht geprüft werden.") from exc
    if not isinstance(dienste, dict) or not set(DIENSTE).issubset(dienste):
        raise WechselFehler("Compose-Projekt enthält nicht beide Eingangs-Dienste.")
    vorhanden = set(docker.run([
        *basis, "ps", "--all", "--services",
    ]).splitlines())
    if not set(DIENSTE).issubset(vorhanden):
        raise WechselFehler(
            f"Compose-Projekt {projekt} auf diesem Rechner enthält keine vorhandenen Container "
            "für beide Eingangs-Dienste."
        )


def eingang_steuern(docker, compose, projekt, aktion, rechner, ausfuehren=False):
    basis = compose_basis(docker, compose, projekt)
    if aktion not in ("stoppen", "starten", "pruefen-gestoppt"):
        raise WechselFehler("Aktion muss stoppen, starten oder pruefen-gestoppt sein.")
    pruefe_ziel(docker, basis, projekt, rechner)
    laufend = set(docker.run([
        *basis, "ps", "--status", "running", "--services",
    ]).splitlines())
    if aktion == "pruefen-gestoppt":
        if laufend & set(DIENSTE):
            raise WechselFehler("API oder Scan-Eingang läuft; Schreibstopp ist nicht aktiv.")
        print(f"Schreibstopp bestätigt für Projekt {projekt} auf {rechner}.")
        return
    if not ausfuehren:
        print(f"Trockenlauf: {aktion} würde API und Scan-Eingang im Projekt {projekt} auf {rechner} betreffen.")
        return
    docker.run([*basis, "stop" if aktion == "stoppen" else "start", *DIENSTE])
    nachher = set(docker.run([
        *basis, "ps", "--status", "running", "--services",
    ]).splitlines())
    if aktion == "stoppen" and nachher & set(DIENSTE):
        raise WechselFehler("API oder Scan-Eingang läuft nach dem Stopp weiter.")
    if aktion == "starten" and not set(DIENSTE).issubset(nachher):
        raise WechselFehler("API und Scan-Eingang sind nicht beide gestartet.")
    print(f"{'Schreibstopp' if aktion == 'stoppen' else 'Eingänge gestartet'} bestätigt "
          f"für Projekt {projekt} auf {rechner}.")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Stoppt, startet oder prüft die Eingänge am bestätigten Lokalziel.")
    parser.add_argument("aktion", choices=("stoppen", "starten", "pruefen-gestoppt"))
    parser.add_argument("--compose-datei", required=True)
    parser.add_argument("--projekt", required=True)
    parser.add_argument("--rechner-bestaetigen", required=True,
                        help="Muss exakt dem lokalen Hostnamen entsprechen.")
    parser.add_argument("--docker", default="docker")
    parser.add_argument("--ausfuehren", action="store_true", help="Änderung tatsächlich ausführen")
    args = parser.parse_args(argv)
    try:
        eingang_steuern(
            Docker(args.docker), args.compose_datei, args.projekt,
            args.aktion, args.rechner_bestaetigen, args.ausfuehren,
        )
    except WechselFehler as exc:
        parser.exit(2, f"Fehler: {exc}\n")


if __name__ == "__main__":
    main()
