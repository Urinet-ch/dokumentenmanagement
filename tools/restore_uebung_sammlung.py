#!/usr/bin/env python3
"""Erstellt aus einem ausgewählten Lauf und dessen Klartexten die Restore-Sammlung."""

import hashlib
import re
import shutil
import stat
import subprocess
import sys
from pathlib import Path


HASH = re.compile(r"[0-9a-f]{64}")
MANDANT = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*")


def fail(message):
    raise SystemExit(message)


def regular_file(path, description):
    try:
        mode = path.lstat().st_mode
    except OSError:
        fail(f"{description} fehlt.")
    if not stat.S_ISREG(mode):
        fail(f"{description} fehlt oder ist kein reguläres Dokument.")
    return path


def map_artifact(fields):
    art, tenant, position, digest = fields
    if not HASH.fullmatch(digest):
        fail("Das Lauf-Manifest enthält eine ungültige SHA-256.")
    if art in {"db", "keycloak", "realm", "schluessel"}:
        if tenant != "-" or position != "-":
            fail("Das Lauf-Manifest enthält eine ungültige allgemeine Artefaktzeile.")
        name = {
            "db": "archiv.dump",
            "keycloak": "keycloak.dump",
            "realm": "keycloak-realm.tar",
            "schluessel": "manifest.key",
        }[art]
    elif art == "inventar":
        if tenant == "-" or not MANDANT.fullmatch(tenant) or position != "-":
            fail("Das Lauf-Manifest enthält einen ungültigen Mandanten.")
        name = f"inventar-{tenant}.jsonl"
    elif art == "bucket":
        if tenant == "-" or not MANDANT.fullmatch(tenant) or not re.fullmatch(r"0|[1-9][0-9]*", position):
            fail("Das Lauf-Manifest enthält eine ungültige Bucket-Kette.")
        name = f"kette/{tenant}-{position}.bin"
    else:
        fail("Das Lauf-Manifest enthält eine unbekannte Artefaktart.")
    return art, tenant, position, digest, name


def sha256_file(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def main():
    if len(sys.argv) != 5:
        fail("Aufruf: restore_uebung_sammlung.py <Lauf> <klartext> <Sammlung> <A|B>")
    run, cleartext, output = map(Path, sys.argv[1:4])
    stage = sys.argv[4]
    if stage not in {"A", "B"}:
        fail("Die Quellstufe muss A oder B sein.")
    for path, description in ((run, "Der ausgewählte Lauf"), (cleartext, "Der Klartextordner")):
        if path.is_symlink() or not path.is_dir():
            fail(f"{description} fehlt oder ist kein reguläres Verzeichnis.")
    if output.is_symlink() or not output.is_dir() or any(output.iterdir()):
        fail("Das neue Sammlungsverzeichnis ist ungültig.")

    regular_file(run / "FERTIG", "Der ausgewählte Lauf ist nicht abgeschlossen (FERTIG fehlt)")
    manifest = regular_file(run / "LAUF-MANIFEST", "Das Lauf-Manifest")
    checksum_file = regular_file(run / "SHA256SUMS", "Die Prüfsummenliste")
    try:
        lines = manifest.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeError):
        fail("Das Lauf-Manifest kann nicht gelesen werden.")
    if not lines or len(lines[0].split("\t")) != 2:
        fail("Das Lauf-Manifest hat ein ungültiges Format.")
    header = lines[0].split("\t")
    if header[0] != "urinet-probe-lauf-v1" or not re.fullmatch(r"[A-Za-z0-9._-]+", header[1]):
        fail("Das Lauf-Manifest hat ein ungültiges Format.")

    entries = []
    seen_hashes = set()
    seen_artifacts = set()
    tenant_positions = {}
    tenants = set()
    for line in lines[1:]:
        fields = line.split("\t")
        if len(fields) != 4:
            fail("Das Lauf-Manifest enthält eine ungültige Artefaktzeile.")
        art, tenant, position, digest, name = map_artifact(fields)
        key = (art, tenant, position)
        if key in seen_artifacts or digest in seen_hashes:
            fail("Das Lauf-Manifest enthält doppelte Artefakte.")
        seen_artifacts.add(key)
        seen_hashes.add(digest)
        if art in {"db", "keycloak", "realm", "schluessel"}:
            if any(previous[0] == art for previous in entries):
                fail("Das Lauf-Manifest enthält doppelte allgemeine Artefakte.")
        elif art == "inventar":
            tenants.add(tenant)
        else:
            number = int(position)
            tenant_positions.setdefault(tenant, []).append(number)
        entries.append((art, tenant, position, digest, name))
    required = {"db", "keycloak", "realm", "schluessel"}
    if {entry[0] for entry in entries if entry[0] in required} != required:
        fail("Das Lauf-Manifest ist unvollständig.")
    if not tenants or tenants != set(tenant_positions):
        fail("Inventare und Bucket-Ketten im Lauf-Manifest passen nicht zusammen.")
    for tenant, positions in tenant_positions.items():
        if sorted(positions) != list(range(len(positions))):
            fail(f"Die Bucket-Kette für Mandant {tenant} ist unvollständig.")
    if tenant_positions:
        kette = cleartext / "kette"
        if kette.is_symlink() or not kette.is_dir():
            fail("Der Klartextordner kette/ fehlt oder ist kein reguläres Verzeichnis.")

    checksum_hashes = {}
    try:
        for line in checksum_file.read_text(encoding="utf-8").splitlines():
            match = re.fullmatch(r"([0-9a-f]{64})  ([^/\\\t]+)", line)
            if match:
                checksum_hashes[match.group(1)] = match.group(2)
    except (OSError, UnicodeError):
        fail("Die Prüfsummenliste kann nicht gelesen werden.")
    for art, tenant, position, digest, _ in entries:
        if art in {"db", "keycloak", "realm", "schluessel", "inventar"}:
            if digest not in checksum_hashes:
                fail(f"Das verschlüsselte Artefakt {art} ist nicht in SHA256SUMS belegt.")
            encrypted = regular_file(run / checksum_hashes[digest], "Ein verschlüsseltes Artefakt")
            actual = sha256_file(encrypted)
            if actual != digest:
                fail(f"Die Prüfsumme des verschlüsselten Artefakts {art} stimmt nicht.")

    sources = []
    for art, tenant, position, digest, name in entries:
        source = regular_file(cleartext / name, f"Der Klartext {name}")
        if source.stat().st_size == 0:
            fail(f"Der Klartext {name} ist leer.")
        sources.append((art, tenant, position, digest, source))

    key_path = next(source for art, _, _, _, source in sources if art == "schluessel")
    try:
        public = subprocess.run(
            ["openssl", "pkey", "-in", str(key_path), "-pubout", "-outform", "DER"],
            check=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
        ).stdout
    except (OSError, subprocess.CalledProcessError):
        fail("Der Manifest-Schlüssel ist nicht lesbar.")
    if stage == "B":
        repository_key = Path(__file__).resolve().parents[1] / "docs/manifest-schluessel.pub.pem"
        try:
            expected = subprocess.run(
                ["openssl", "pkey", "-pubin", "-in", str(repository_key), "-outform", "DER"],
                check=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
            ).stdout
        except (OSError, subprocess.CalledProcessError):
            fail("Der öffentliche Manifest-Schlüssel im Repository kann nicht geprüft werden.")
        if public != expected:
            fail("Der Manifest-Schlüssel stimmt nicht mit dem öffentlichen Schlüssel im Repository überein.")

    required_bytes = sum(source.stat().st_size for *_, source in sources)
    available = shutil.disk_usage(output.parent).free
    if available < required_bytes + 1024**3:
        fail("Auf dem Arbeitslaufwerk fehlt freier Speicher für eine sichere Sammlung und Reserve.")

    index = []
    try:
        for art, tenant, position, digest, source in sources:
            shutil.copyfile(source, output / digest, follow_symlinks=False)
            (output / digest).chmod(0o444)
            index.append(f"{art}\t{tenant}\t{position}\t{digest}\n")
        (output / "index").write_text("".join(index), encoding="utf-8")
        (output / "index").chmod(0o444)
    except OSError:
        fail("Die Restore-Sammlung konnte nicht sicher erstellt werden.")
    print(required_bytes)


if __name__ == "__main__":
    main()
