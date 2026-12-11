import argparse
import configparser
import json
import os
import re
import stat
import subprocess
import tempfile
from pathlib import Path
from urllib.parse import urlparse

from tools.wechsel.gemeinsam import WechselFehler


TEST_BUCKET_PREFIX = "urinet-archiv-a-"
MAX_KEYS = 1000
BUCKET_NAME = re.compile(r"^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$")


def lese_datei(pfad, privat=False):
    datei = Path(pfad).expanduser()
    try:
        info = datei.lstat()
    except OSError as exc:
        raise WechselFehler(f"Datei nicht lesbar: {datei.name}") from exc
    if not stat.S_ISREG(info.st_mode):
        raise WechselFehler(f"Keine reguläre Datei: {datei.name}")
    if privat and stat.S_IMODE(info.st_mode) & 0o077:
        raise WechselFehler("Die Zugangsdaten-Datei muss Modus 600 haben.")
    try:
        return datei.resolve(), datei.read_text(encoding="utf-8")
    except (OSError, UnicodeError) as exc:
        raise WechselFehler(f"Datei nicht lesbar: {datei.name}") from exc


def lese_zugangsdaten(pfad):
    datei, inhalt = lese_datei(pfad, privat=True)
    parser = configparser.RawConfigParser(interpolation=None)
    try:
        parser.read_string(inhalt)
    except configparser.Error as exc:
        raise WechselFehler("Zugangsdaten-Datei ist ungültig.") from exc
    if not parser.has_section("default"):
        raise WechselFehler("Zugangsdaten-Datei braucht den Abschnitt [default].")
    werte = dict(parser.items("default"))
    if not werte.get("aws_access_key_id") or not werte.get("aws_secret_access_key"):
        raise WechselFehler("Zugangsdaten-Datei enthält keine statischen Schlüssel.")
    if set(werte) - {"aws_access_key_id", "aws_secret_access_key", "aws_session_token"}:
        raise WechselFehler("Nur Schlüssel aus der Zugangsdaten-Datei sind zulässig.")
    return datei


def lese_endpoint(pfad):
    datei, inhalt = lese_datei(pfad)
    endpoint = inhalt.strip()
    try:
        parsed = urlparse(endpoint)
        hostname = parsed.hostname
    except ValueError as exc:
        raise WechselFehler("Endpoint-Datei enthält keine gültige URL.") from exc
    lokaler_host = hostname in ("localhost", "127.0.0.1", "::1")
    if (
        not endpoint
        or any(zeichen.isspace() for zeichen in endpoint)
        or parsed.scheme not in ("https", "http")
        or not hostname
        or parsed.username
        or parsed.password
        or parsed.query
        or parsed.fragment
        or (parsed.scheme == "http" and not lokaler_host)
    ):
        raise WechselFehler("Endpoint-Datei muss eine HTTPS-URL oder einen lokalen HTTP-Endpoint enthalten.")
    return datei, endpoint


def lese_liste(pfad, feld):
    _, inhalt = lese_datei(pfad)
    werte = [zeile.strip() for zeile in inhalt.splitlines() if zeile.strip() and not zeile.lstrip().startswith("#")]
    if not werte:
        raise WechselFehler(f"{feld} ist leer.")
    if len(werte) != len(set(werte)):
        raise WechselFehler(f"{feld} enthält doppelte Einträge.")
    return werte


def pruefe_bucket_name(bucket):
    if not BUCKET_NAME.fullmatch(bucket):
        raise WechselFehler("Bucket-Name ist ungültig.")


def pruefe_test_bucket(bucket, produktive_praefixe):
    pruefe_bucket_name(bucket)
    if not bucket.startswith(TEST_BUCKET_PREFIX):
        raise WechselFehler("Nur inventarisierte Stufe-A-Test-Buckets dürfen bereinigt werden.")
    if any(bucket.startswith(p) or p.startswith(bucket) for p in produktive_praefixe):
        raise WechselFehler("Bucket überschneidet sich mit einem geschützten produktiven Präfix.")


class S3:
    def __init__(self, executable, endpoint, credentials_file, region):
        self.executable = executable
        self.endpoint = endpoint
        self.region = region
        self.env = {
            key: os.environ[key]
            for key in ("HOME", "PATH", "TMPDIR", "SSL_CERT_FILE")
            if key in os.environ
        }
        self.env.update({
            "AWS_SHARED_CREDENTIALS_FILE": str(credentials_file),
            "AWS_CONFIG_FILE": os.devnull,
            "AWS_PROFILE": "default",
            "AWS_DEFAULT_REGION": region,
            "AWS_EC2_METADATA_DISABLED": "true",
            "AWS_PAGER": "",
        })

    def call(self, operation, *arguments):
        command = [
            self.executable, "--no-cli-pager", "--region", self.region,
            "--endpoint-url", self.endpoint, "s3api", operation, *arguments,
            "--output", "json",
        ]
        try:
            result = subprocess.run(
                command,
                check=False,
                capture_output=True,
                text=True,
                timeout=120,
                env=self.env,
            )
        except (OSError, subprocess.TimeoutExpired) as exc:
            raise WechselFehler(f"AWS CLI konnte nicht ausgeführt werden: {exc}") from exc
        if result.returncode:
            raise WechselFehler(
                f"S3-Aufruf {operation} fehlgeschlagen (Exit {result.returncode}): "
                f"{result.stderr.strip()}"
            )
        if not result.stdout.strip():
            return {}
        try:
            antwort = json.loads(result.stdout)
        except json.JSONDecodeError as exc:
            raise WechselFehler(f"S3-Aufruf {operation} lieferte ungültiges JSON.") from exc
        if not isinstance(antwort, dict):
            raise WechselFehler(f"S3-Aufruf {operation} lieferte kein JSON-Objekt.")
        return antwort


def neue_s3(args):
    if not re.fullmatch(r"[a-z0-9-]+", args.region):
        raise WechselFehler("Region ist ungültig.")
    credentials = lese_zugangsdaten(args.zugangsdaten_datei)
    _, endpoint = lese_endpoint(args.endpoint_datei)
    return S3(args.aws_cli, endpoint, credentials, args.region)


def objektversionen(s3, bucket):
    objekte = []
    key_marker = None
    version_marker = None
    gesehen = set()
    while True:
        argumente = ["--bucket", bucket, "--max-keys", str(MAX_KEYS), "--no-paginate"]
        if key_marker is not None:
            argumente.extend(["--key-marker", key_marker])
        if version_marker is not None:
            argumente.extend(["--version-id-marker", version_marker])
        seite = s3.call("list-object-versions", *argumente)
        for feld in ("Versions", "DeleteMarkers"):
            eintraege = seite.get(feld, [])
            if not isinstance(eintraege, list):
                raise WechselFehler("S3-Auflistung enthält eine ungültige Versionsliste.")
            for objekt in eintraege:
                if not isinstance(objekt, dict):
                    raise WechselFehler("S3-Auflistung enthält eine ungültige Version.")
                if (
                    not isinstance(objekt.get("Key"), str)
                    or not isinstance(objekt.get("VersionId"), str)
                    or not objekt["VersionId"]
                ):
                    raise WechselFehler("S3-Auflistung enthält eine unvollständige Version.")
                objekte.append({"Key": objekt["Key"], "VersionId": objekt["VersionId"]})
        abgeschnitten = seite.get("IsTruncated", False)
        if not isinstance(abgeschnitten, bool):
            raise WechselFehler("S3-Auflistung enthält einen ungültigen Seitenstatus.")
        if not abgeschnitten:
            return objekte
        neu_key = seite.get("NextKeyMarker")
        neu_version = seite.get("NextVersionIdMarker")
        if not isinstance(neu_key, str) or (neu_version is not None and not isinstance(neu_version, str)):
            raise WechselFehler("S3-Auflistung enthält ungültige Folgemarker.")
        marker = (neu_key, neu_version)
        if not neu_key or marker in gesehen or marker == (key_marker, version_marker):
            raise WechselFehler("S3-Auflistung ist unvollständig oder wiederholt einen Marker.")
        gesehen.add(marker)
        key_marker, version_marker = marker


def loesche_test_bucket(s3, bucket, loeschen=False, inventar=None):
    inventar = objektversionen(s3, bucket) if inventar is None else inventar
    if not loeschen:
        print(f"Trockenlauf: {len(inventar)} Versionen/Löschmarken und der Bucket würden entfernt.")
        return len(inventar)
    for start in range(0, len(inventar), MAX_KEYS):
        stapel = {"Objects": inventar[start:start + MAX_KEYS], "Quiet": True}
        with tempfile.TemporaryDirectory() as temp:
            datei = Path(temp) / "loeschliste.json"
            fd = os.open(datei, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
            with os.fdopen(fd, "w", encoding="utf-8") as stream:
                json.dump(stapel, stream, ensure_ascii=False)
            antwort = s3.call(
                "delete-objects", "--bucket", bucket, "--delete", f"file://{datei}",
            )
        fehler = antwort.get("Errors", [])
        if fehler:
            raise WechselFehler(
                f"{len(fehler)} Objektversion(en) konnten nicht gelöscht werden; "
                "keinen Governance-Bypass verwenden."
            )
    if objektversionen(s3, bucket):
        raise WechselFehler("Bucket ist nach dem Löschen nicht leer; keine weiteren Schritte ausführen.")
    s3.call("delete-bucket", "--bucket", bucket)
    print(f"Bucket bereinigt und gelöscht; {len(inventar)} Versionen/Löschmarken entfernt.")
    return len(inventar)


def policy_fuer(bucket):
    return {
        "Version": "2012-10-17",
        "Statement": [{
            "Sid": "DenyGovernanceBypass",
            "Effect": "Deny",
            "Principal": "*",
            "Action": "s3:BypassGovernanceRetention",
            "Resource": f"arn:aws:s3:::{bucket}/*",
        }],
    }


def policy_schuetzt_bypass(policy, bucket):
    if not isinstance(policy, dict) or not isinstance(policy.get("Statement"), list):
        return False
    erwartet = f"arn:aws:s3:::{bucket}/*"
    for statement in policy.get("Statement", []):
        if not isinstance(statement, dict) or statement.get("Effect") != "Deny":
            continue
        actions = statement.get("Action", [])
        resources = statement.get("Resource", [])
        principal = statement.get("Principal")
        if isinstance(actions, str):
            actions = [actions]
        if isinstance(resources, str):
            resources = [resources]
        if not isinstance(actions, list) or not isinstance(resources, list):
            continue
        alle_principals = principal == "*" or (
            isinstance(principal, dict) and principal.get("AWS") == "*"
        )
        if (
            alle_principals
            and any(str(a).casefold() == "s3:bypassgovernanceretention" for a in actions)
            and erwartet in resources
        ):
            return True
    return False


def produktiv_pruefen(s3, bucket):
    pruefe_bucket_name(bucket)
    versionierung = s3.call("get-bucket-versioning", "--bucket", bucket)
    sperre = s3.call("get-object-lock-configuration", "--bucket", bucket)
    policy_antwort = s3.call("get-bucket-policy", "--bucket", bucket)
    try:
        policy = json.loads(policy_antwort["Policy"])
    except (KeyError, json.JSONDecodeError, TypeError) as exc:
        raise WechselFehler("Bucket-Policy fehlt oder ist ungültig.") from exc
    if versionierung.get("Status") != "Enabled":
        raise WechselFehler("Versionierung ist nicht aktiviert.")
    lock_config = sperre.get("ObjectLockConfiguration", {})
    if not isinstance(lock_config, dict):
        raise WechselFehler("Object-Lock-Konfiguration ist ungültig.")
    if lock_config.get("ObjectLockEnabled") != "Enabled":
        raise WechselFehler("Object Lock ist nicht aktiviert.")
    if lock_config.get("Rule"):
        raise WechselFehler("Unerwartete Default-Retention gefunden; nicht weiter konfigurieren.")
    if not policy_schuetzt_bypass(policy, bucket):
        raise WechselFehler("Bucket-Policy enthält keinen wirksamen Deny auf Governance-Bypass.")
    print("Prüfung ok: Versionierung, Object Lock und Deny-Policy sind aktiv.")


def produktiv_anlegen(s3, bucket, anwenden, ziel_bestaetigen=None):
    pruefe_bucket_name(bucket)
    if bucket.startswith(TEST_BUCKET_PREFIX):
        raise WechselFehler("Ein Produktiv-Bucket darf nicht den Stufe-A-Testpräfix verwenden.")
    if not anwenden:
        print("Trockenlauf: Bucket mit Versionierung, Object Lock und Deny-Policy würde angelegt.")
        return
    if ziel_bestaetigen != bucket:
        raise WechselFehler("--ziel-bestaetigen muss exakt dem Bucket-Namen entsprechen.")
    erstellen = ["--bucket", bucket, "--object-lock-enabled-for-bucket"]
    if s3.region != "us-east-1":
        erstellen.extend([
            "--create-bucket-configuration",
            json.dumps({"LocationConstraint": s3.region}),
        ])
    s3.call("create-bucket", *erstellen)
    s3.call(
        "put-bucket-versioning", "--bucket", bucket,
        "--versioning-configuration", '{"Status":"Enabled"}',
    )
    with tempfile.TemporaryDirectory() as temp:
        datei = Path(temp) / "bucket-policy.json"
        datei.write_text(json.dumps(policy_fuer(bucket)), encoding="utf-8")
        s3.call("put-bucket-policy", "--bucket", bucket, "--policy", f"file://{datei}")
    produktiv_pruefen(s3, bucket)


def basis_optionen(parser):
    parser.add_argument("--zugangsdaten-datei", required=True, help="AWS credentials file, Modus 600")
    parser.add_argument("--endpoint-datei", required=True, help="Datei mit genau einer S3-Endpoint-URL")
    parser.add_argument("--region", required=True)
    parser.add_argument("--aws-cli", default="aws")


def main(argv=None):
    parser = argparse.ArgumentParser(description="Sichere S3-Wechselwerkzeuge (Standard: Trockenlauf).")
    unter = parser.add_subparsers(dest="aktion", required=True)
    leeren = unter.add_parser("test-buckets-leeren")
    basis_optionen(leeren)
    leeren.add_argument("--bucket-liste", required=True, help="Inventarisierte Test-Buckets, je Zeile einer")
    leeren.add_argument("--produktive-praefixe-datei", required=True, help="Geschützte Präfixe, je Zeile eines")
    leeren.add_argument("--loeschen", action="store_true", help="Versionen, Löschmarken und Buckets tatsächlich löschen")

    anlegen = unter.add_parser("produktiv-anlegen")
    basis_optionen(anlegen)
    anlegen.add_argument("--bucket", required=True)
    anlegen.add_argument("--anwenden", action="store_true", help="Bucket tatsächlich anlegen und konfigurieren")
    anlegen.add_argument("--ziel-bestaetigen", help="Muss bei --anwenden exakt dem Bucket-Namen entsprechen")

    pruefen = unter.add_parser("produktiv-pruefen")
    basis_optionen(pruefen)
    pruefen.add_argument("--bucket", required=True)
    args = parser.parse_args(argv)
    try:
        s3 = neue_s3(args)
        if args.aktion == "test-buckets-leeren":
            buckets = lese_liste(args.bucket_liste, "Bucket-Liste")
            praefixe = lese_liste(args.produktive_praefixe_datei, "Liste produktiver Präfixe")
            if any(not re.fullmatch(r"[a-z0-9][a-z0-9.-]*", praefix) for praefix in praefixe):
                raise WechselFehler("Liste produktiver Präfixe enthält einen ungültigen Eintrag.")
            for bucket in buckets:
                pruefe_test_bucket(bucket, praefixe)
            if args.loeschen:
                inventare = {bucket: objektversionen(s3, bucket) for bucket in buckets}
                if any(objektversionen(s3, bucket) != inventare[bucket] for bucket in buckets):
                    raise WechselFehler("Bucket-Inventar hat sich verändert; Bereinigung nicht begonnen.")
                for bucket in buckets:
                    loesche_test_bucket(s3, bucket, loeschen=True, inventar=inventare[bucket])
            else:
                for bucket in buckets:
                    loesche_test_bucket(s3, bucket)
        elif args.aktion == "produktiv-anlegen":
            produktiv_anlegen(s3, args.bucket, args.anwenden, args.ziel_bestaetigen)
        else:
            produktiv_pruefen(s3, args.bucket)
    except WechselFehler as exc:
        parser.exit(2, f"Fehler: {exc}\n")


if __name__ == "__main__":
    main()
