from pathlib import Path
import sys
import unittest

from tools.migration_probe import (
    changelog_lock_mode,
    parse_metrics,
    parse_noop_metrics,
    run,
    sql_lock_mode,
)


class MigrationProbeBerichtTest(unittest.TestCase):
    def test_parse_liquibase_und_sperrenmessungen(self):
        zeile = (
            "MIGRATION_PROBE_CHANGESET|m_probe_a|253-lokale-klassifizierung-sperre|"
            "db/mandant/changesets/253-lokale-klassifizierung-sperre.xml|41|2|5|0|3|AccessExclusiveLock"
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
                    "staerkste_sperre": "AccessExclusiveLock",
                    "sperre_herleitung": "Stichprobe",
                }
            ],
        )

    def test_unvollstaendige_messzeile_ist_ein_fehler(self):
        with self.assertRaisesRegex(RuntimeError, "unvollständig"):
            parse_metrics("MIGRATION_PROBE_CHANGESET|m_probe_a|253")

    def test_fehlgeschlagener_unterbefehl_zeigt_diagnose_ohne_zugangsdaten(self):
        code = (
            "import sys; "
            "print('postgresql://synthetischer-nutzer:synthetisch-geheim@localhost/db', "
            "file=sys.stderr); "
            "print('Ausgabe vor dem Fehler'); "
            "sys.exit(7)"
        )

        with self.assertRaises(RuntimeError) as fehler:
            run([sys.executable, "-c", code])

        meldung = str(fehler.exception)
        self.assertIn("Unterbefehl fehlgeschlagen (Exit 7)", meldung)
        self.assertIn("Ausgabe vor dem Fehler", meldung)
        self.assertIn("[Zugangsdaten redigiert]", meldung)
        self.assertNotIn("synthetisch-geheim", meldung)
        self.assertNotIn("synthetischer-nutzer", meldung)

    def test_parse_liquibase_leerlaufmessung(self):
        self.assertEqual(
            parse_noop_metrics("MIGRATION_PROBE_NOOP|m_probe_a|37"),
            {"m_probe_a": 37},
        )

    def test_alter_table_sperre_wird_aus_sql_hergeleitet(self):
        self.assertEqual(
            sql_lock_mode("alter table protokoll add column marker_id bigint;"),
            "AccessExclusiveLock",
        )

    def test_vier_mandanten_changesets_enthalten_alter_table(self):
        repository = Path(__file__).resolve().parents[2]
        for changeset in (
            "250-stapel-dateiname",
            "254-klassifizierung-ohne-ergebnis",
            "255-chat-budget-alarm-schluessel",
            "262-manifest-append-only",
        ):
            with self.subTest(changeset=changeset):
                self.assertEqual(
                    changelog_lock_mode(
                        repository,
                        f"db/mandant/changesets/{changeset}.xml",
                        changeset,
                    ),
                    "AccessExclusiveLock",
                )


if __name__ == "__main__":
    unittest.main()
