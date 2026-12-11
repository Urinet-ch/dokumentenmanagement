import json
import os
import re
import socket
import subprocess
from pathlib import Path


class WechselFehler(RuntimeError):
    pass


def pruefe_rechner(rechner):
    if rechner != socket.gethostname():
        raise WechselFehler("Die Rechnerbestätigung stimmt nicht mit diesem Rechner überein.")


PROJEKTNAME = re.compile(r"^[a-z0-9][a-z0-9_-]*$")


class Docker:
    def __init__(self, executable="docker"):
        if os.environ.get("DOCKER_HOST") or os.environ.get("DOCKER_CONTEXT"):
            raise WechselFehler("DOCKER_HOST und DOCKER_CONTEXT müssen unset sein.")
        self.executable = executable
        self.env = {
            key: os.environ[key]
            for key in ("HOME", "PATH", "TMPDIR", "DOCKER_CONFIG")
            if key in os.environ
        }
        self.context = self._run(["context", "show"]).strip()
        if not self.context:
            raise WechselFehler("Docker-Kontext konnte nicht bestimmt werden.")
        endpoint = self._run([
            "context", "inspect", self.context, "--format",
            "{{json .Endpoints.docker.Host}}",
        ]).strip()
        try:
            host = json.loads(endpoint)
        except json.JSONDecodeError as exc:
            raise WechselFehler("Docker-Endpunkt konnte nicht geprüft werden.") from exc
        if not isinstance(host, str) or not host.startswith(("unix://", "npipe://")):
            raise WechselFehler("Nur ein lokaler Docker-Endpunkt ist zulässig.")

    def _run(self, args):
        try:
            result = subprocess.run(
                [self.executable, *args],
                check=False,
                capture_output=True,
                text=True,
                timeout=120,
                env=self.env,
            )
        except (OSError, subprocess.TimeoutExpired) as exc:
            raise WechselFehler(f"Docker konnte nicht ausgeführt werden: {exc}") from exc
        if result.returncode:
            raise WechselFehler(
                f"Docker-Befehl fehlgeschlagen (Exit {result.returncode}): "
                f"{result.stderr.strip()}"
            )
        return result.stdout

    def run(self, args):
        return self._run(["--context", self.context, *args])


def compose_basis(docker, compose_datei, projekt):
    datei = Path(compose_datei).expanduser().resolve()
    if not datei.is_file():
        raise WechselFehler("Die Compose-Datei fehlt oder ist keine Datei.")
    if not PROJEKTNAME.fullmatch(projekt):
        raise WechselFehler("Compose-Projektname ist ungültig.")
    befehl = [
        "compose", "--project-name", projekt, "--file", str(datei),
        "--project-directory", str(datei.parent),
    ]
    env_datei = datei.parent / ".env"
    if env_datei.is_file():
        befehl.extend(["--env-file", str(env_datei)])
    return befehl
