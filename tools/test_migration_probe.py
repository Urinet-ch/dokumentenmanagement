import unittest

from tools.migration_probe import parse_metrics


class MigrationProbeBerichtTest(unittest.TestCase):
    def test_parse_liquibase_und_sperrenmessungen(self):
        zeile = (
            "MIGRATION_PROBE_CHANGESET|m_probe_a|253-lokale-klassifizierung-sperre|"
            "db/mandant/changesets/253-lokale-klassifizierung-sperre.xml|41|2|5|0|3"
        )
        self.assertEqual(
            parse_metrics("irrelevante Ausgabe\n" + zeile),
            [
                {
                    "schema": "m_probe_a",
                    "changeset": "253-lokale-klassifizierung-sperre",
                    "datei": "db/mandant/changesets/253-lokale-klassifizierung-sperre.xml",
                    "dauer_ms": 41,
                    "sperren_stichproben": 2,
                    "max_sperren_erteilt": 5,
                    "max_sperren_wartend": 0,
                    "max_relationen_gesperrt": 3,
                }
            ],
        )

    def test_unvollstaendige_messzeile_ist_ein_fehler(self):
        with self.assertRaisesRegex(RuntimeError, "unvollständig"):
            parse_metrics("MIGRATION_PROBE_CHANGESET|m_probe_a|253")


if __name__ == "__main__":
    unittest.main()
