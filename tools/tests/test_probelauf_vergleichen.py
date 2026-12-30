"""Bindet die Tests des Probelauf-Vergleichs in den CI-Lauf von tools/tests ein (nur Standardbibliothek)."""

import unittest

from tools.probelauf.tests.test_vergleichen_unittest import ProbelaufVergleichenTest  # noqa: F401


if __name__ == "__main__":
    unittest.main()
