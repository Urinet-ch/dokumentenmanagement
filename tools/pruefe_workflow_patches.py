#!/usr/bin/env python3
"""Prueft Workflow-Patches isoliert und kumulativ, ohne den Worktree zu aendern."""

from __future__ import annotations

import re
import shutil
import subprocess
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path


PATCH_GLOBS = (
    "docs/*.patch",
    "docs/betrieb/*.diff",
    "docs/betrieb/*.patch",
    "docs/ci-optimierung/*.diff",
    "docs/ci-optimierung/*.patch",
)
PATH_HEADER = re.compile(r"^(?:---|\+\+\+) ([^\t ]+)")


@dataclass
class PatchResult:
    name: str
    status: str
    conflicts_with: str = "–"


def patch_paths(patch: Path) -> set[Path]:
    paths: set[Path] = set()
    for line in patch.read_text(encoding="utf-8").splitlines():
        match = PATH_HEADER.match(line)
        if not match:
            continue
        raw_path = match.group(1)
        if raw_path == "/dev/null":
            continue
        if raw_path.startswith(("a/", "b/")):
            raw_path = raw_path[2:]
        relative_path = Path(raw_path)
        if relative_path.is_absolute() or ".." in relative_path.parts:
            raise ValueError(f"Ungueltiger Patch-Pfad in {patch.name}")
        paths.add(relative_path)
    return paths


def missing_sources(root: Path, patch: Path) -> list[Path]:
    sources: list[Path] = []
    for line in patch.read_text(encoding="utf-8").splitlines():
        if not line.startswith("--- "):
            continue
        raw_path = line[4:].split("\t", 1)[0].split(" ", 1)[0]
        if raw_path == "/dev/null":
            continue
        if raw_path.startswith("a/"):
            raw_path = raw_path[2:]
        path = Path(raw_path)
        if not (root / path).is_file():
            sources.append(path)
    return sources


def make_tree(root: Path, paths: set[Path]) -> tempfile.TemporaryDirectory[str]:
    temporary = tempfile.TemporaryDirectory(prefix="workflow-patches-")
    destination = Path(temporary.name)
    for relative_path in paths:
        source = root / relative_path
        if not source.is_file():
            continue
        if not source.resolve().is_relative_to(root.resolve()):
            raise ValueError(f"Patch-Zieldatei liegt ausserhalb des Repositories: {relative_path}")
        target = destination / relative_path
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
    return temporary


def git_apply(directory: Path, patch: Path, *options: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(
        ["git", "apply", *options, str(patch)],
        cwd=directory,
        capture_output=True,
        check=False,
        text=True,
    )


def check_conflicts(
    root: Path,
    patch: Path,
    prior_patches: list[Path],
    all_paths: set[Path],
) -> str:
    patch_file_paths = patch_paths(patch)
    overlapping = [
        prior for prior in prior_patches if patch_file_paths & patch_paths(prior)
    ]
    isolated_conflicts: list[str] = []
    for prior in overlapping:
        with make_tree(root, all_paths) as temporary:
            directory = Path(temporary)
            if git_apply(directory, prior).returncode != 0:
                continue
            if git_apply(directory, patch, "--check").returncode != 0:
                isolated_conflicts.append(prior.name)
    if isolated_conflicts:
        return ", ".join(isolated_conflicts)
    if overlapping:
        return ", ".join(prior.name for prior in overlapping)
    return "Bestandsstand"


def inspect_patches(root: Path) -> list[PatchResult]:
    patches = sorted(
        {patch for pattern in PATCH_GLOBS for patch in root.glob(pattern)}
    )
    if not patches:
        raise RuntimeError("Keine Patch-Dateien im Workflow-Patchinventar gefunden")

    all_paths = set().union(*(patch_paths(patch) for patch in patches))
    results: dict[Path, PatchResult] = {}
    initial_states: dict[Path, str] = {}

    for patch in patches:
        with make_tree(root, all_paths) as temporary:
            directory = Path(temporary)
            if git_apply(directory, patch, "--check").returncode == 0:
                initial_states[patch] = "apply"
            elif git_apply(directory, patch, "--reverse", "--check").returncode == 0:
                initial_states[patch] = "applied"
            else:
                initial_states[patch] = "conflict"

    with make_tree(root, all_paths) as temporary:
        cumulative = Path(temporary)
        applied: list[Path] = []
        for patch in patches:
            initial_state = initial_states[patch]
            missing = missing_sources(cumulative, patch)
            if missing:
                results[patch] = PatchResult(
                    patch.name, "Zieldatei fehlt", ", ".join(str(path) for path in missing)
                )
                continue
            if initial_state == "applied":
                results[patch] = PatchResult(patch.name, "bereits angewendet")
                continue
            if git_apply(cumulative, patch, "--check").returncode != 0:
                results[patch] = PatchResult(
                    patch.name,
                    "Konflikt",
                    ("Bestandsstand" if initial_state == "conflict"
                     else check_conflicts(root, patch, applied, all_paths)),
                )
                continue
            applied_result = git_apply(cumulative, patch)
            if applied_result.returncode != 0:
                results[patch] = PatchResult(
                    patch.name,
                    "Konflikt",
                    check_conflicts(root, patch, applied, all_paths),
                )
                continue
            applied.append(patch)
            results[patch] = PatchResult(patch.name, "anwendbar")

    return [results[patch] for patch in patches]


def main() -> int:
    root_result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"],
        capture_output=True,
        check=False,
        text=True,
    )
    if root_result.returncode != 0:
        print("Fehler: Das Skript muss innerhalb eines Git-Repositories laufen.", file=sys.stderr)
        return 2
    root = Path(root_result.stdout.strip())

    try:
        results = inspect_patches(root)
    except (OSError, RuntimeError, ValueError) as error:
        print(f"Fehler: {error}", file=sys.stderr)
        return 2

    print("| Patch | Status | Konflikt mit |")
    print("| --- | --- | --- |")
    for result in results:
        print(f"| `{result.name}` | {result.status} | {result.conflicts_with} |")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
