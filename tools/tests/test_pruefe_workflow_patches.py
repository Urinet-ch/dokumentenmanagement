import tempfile
import unittest
from pathlib import Path

from tools.pruefe_workflow_patches import inspect_patches


WORKFLOW = Path(".github/workflows/ci.yml")
BASE = "name: CI\njobs:\n  build:\n    steps:\n      - run: echo base\n"


def write_patch(
    root: Path, name: str, replacement: str, directory: str = "docs/betrieb"
) -> None:
    patch_dir = root / directory
    patch_dir.mkdir(parents=True, exist_ok=True)
    patch_dir.joinpath(name).write_text(
        "--- a/.github/workflows/ci.yml\n"
        "+++ b/.github/workflows/ci.yml\n"
        "@@ -5 +5 @@\n"
        f"-      - run: echo base\n"
        f"+      - run: echo {replacement}\n",
        encoding="utf-8",
    )


class WorkflowPatchInventoryTest(unittest.TestCase):
    def test_patch_extensions_and_ci_optimization_directory_are_inventoried(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE, encoding="utf-8")
            write_patch(root, "first.patch", "first")
            write_patch(root, "second.diff", "second", "docs/ci-optimierung")
            write_patch(root, "third.patch", "third", "docs")

            results = inspect_patches(root)

            self.assertEqual(
                [result.name for result in results],
                ["first.patch", "second.diff", "third.patch"],
            )

    def test_patch_is_reported_as_applicable(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE, encoding="utf-8")
            write_patch(root, "first.diff", "first")

            results = inspect_patches(root)

            self.assertEqual([(result.status, result.conflicts_with) for result in results],
                             [("anwendbar", "–")])

    def test_patch_is_reported_as_already_applied(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE.replace("echo base", "echo first"), encoding="utf-8")
            write_patch(root, "first.diff", "first")

            results = inspect_patches(root)

            self.assertEqual(results[0].status, "bereits angewendet")

    def test_conflict_names_the_patch_that_precedes_it(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE, encoding="utf-8")
            write_patch(root, "a-first.diff", "first")
            write_patch(root, "b-second.diff", "second")

            results = inspect_patches(root)

            self.assertEqual(results[0].status, "anwendbar")
            self.assertEqual(results[1].status, "Konflikt")
            self.assertEqual(results[1].conflicts_with, "a-first.diff")

    def test_patch_can_depend_on_preceding_patch(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE, encoding="utf-8")
            write_patch(root, "a-first.diff", "first")
            write_patch(root, "b-second.diff", "second")
            second = root / "docs/betrieb/b-second.diff"
            second.write_text(second.read_text(encoding="utf-8").replace(
                "-      - run: echo base", "-      - run: echo first"
            ), encoding="utf-8")

            results = inspect_patches(root)

            self.assertEqual([result.status for result in results], ["anwendbar", "anwendbar"])

    def test_existing_conflict_is_not_blamed_on_prior_patch(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            workflow = root / WORKFLOW
            workflow.parent.mkdir(parents=True)
            workflow.write_text(BASE, encoding="utf-8")
            write_patch(root, "a-first.diff", "first")
            write_patch(root, "b-second.diff", "second")
            second = root / "docs/betrieb/b-second.diff"
            second.write_text(second.read_text(encoding="utf-8").replace(
                "-      - run: echo base", "-      - run: echo absent"
            ), encoding="utf-8")

            results = inspect_patches(root)

            self.assertEqual(results[1].status, "Konflikt")
            self.assertEqual(results[1].conflicts_with, "Bestandsstand")

    def test_missing_target_is_not_a_content_conflict(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            write_patch(root, "first.diff", "first")

            results = inspect_patches(root)

            self.assertEqual(results[0].status, "Zieldatei fehlt")
            self.assertEqual(results[0].conflicts_with, str(WORKFLOW))

    def test_patch_can_modify_file_created_by_preceding_patch(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            write_patch(root, "b-second.diff", "second")
            first = root / "docs/betrieb/a-first.diff"
            first.write_text(
                "--- /dev/null\n"
                "+++ b/.github/workflows/ci.yml\n"
                "@@ -0,0 +1,5 @@\n"
                + "".join(f"+{line}\n" for line in BASE.splitlines()),
                encoding="utf-8",
            )

            results = inspect_patches(root)

            self.assertEqual([result.status for result in results], ["anwendbar", "anwendbar"])


if __name__ == "__main__":
    unittest.main()
