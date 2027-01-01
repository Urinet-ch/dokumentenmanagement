from pathlib import Path
import sys
import unittest
from unittest.mock import patch

from tools.migration_probe import (
    CHAT_CONVERSATIONS_PER_TENANT,
    CHAT_MESSAGES_PER_TENANT,
    TENANTS,
    changelog_lock_mode,
    counts,
    parse_metrics,
    parse_noop_metrics,
    run,
    seed_chat_data,
    sql_lock_mode,
)


class MigrationProbeBerichtTest(unittest.TestCase):
    @patch("tools.migration_probe.psql")
    def test_chatbestand_nutzt_basisspalten_und_prueft_mengen(self, psql_mock):
        psql_mock.side_effect = [
            None,
            None,
            f"{CHAT_CONVERSATIONS_PER_TENANT}|{CHAT_MESSAGES_PER_TENANT}\n",
            None,
            None,
            f"{CHAT_CONVERSATIONS_PER_TENANT}|{CHAT_MESSAGES_PER_TENANT}\n",
        ]

        chat_daten = seed_chat_data("probe")

        self.assertEqual(
            chat_daten,
            {
                schema: {
                    "gespraeche": CHAT_CONVERSATIONS_PER_TENANT,
                    "nachrichten": CHAT_MESSAGES_PER_TENANT,
                }
                for _code, schema in TENANTS
            },
        )
        statements = [entry.args[1] for entry in psql_mock.call_args_list]
        self.assertIn(
            f"from generate_series(1, {CHAT_CONVERSATIONS_PER_TENANT})",
            statements[0],
        )
        self.assertIn(
            f"from generate_series(1, {CHAT_MESSAGES_PER_TENANT})",
            statements[1],
        )
        self.assertIn(
            f"from generate_series(1, {CHAT_CONVERSATIONS_PER_TENANT})",
            statements[3],
        )
        self.assertIn(
            f"from generate_series(1, {CHAT_MESSAGES_PER_TENANT})",
            statements[4],
        )
        self.assertIn(
            "(id, benutzer, titel, erstellt, geaendert)",
            statements[0],
        )
        self.assertIn(
            "(gespraech_id, rolle, inhalt, status, zeit)",
            statements[1],
        )
        self.assertNotIn("wiederholung_id", "\n".join(statements))
        self.assertEqual(len(psql_mock.call_args_list), 6)
        self.assertIn("chat_gespraech", statements[2])
        self.assertIn("chat_nachricht", statements[2])
        self.assertIn("chat_gespraech", statements[5])
        self.assertIn("chat_nachricht", statements[5])

    @patch("tools.migration_probe.psql")
    def test_unvollstaendiger_chatbestand_beendet_seed(self, psql_mock):
        psql_mock.side_effect = [None, None, "999|100000\n"]

        with self.assertRaisesRegex(RuntimeError, "Chatbestand.*unvollständig"):
            seed_chat_data("probe")

    @patch("tools.migration_probe.psql")
    def test_chat_tabellen_sind_im_zeilenvergleich(self, psql_mock):
        psql_mock.side_effect = lambda _container, sql, database="archiv": (
            "t" if "to_regclass" in sql else "0"
        )

        zeilen = counts("probe")

        for _code, schema in TENANTS:
            self.assertIn(f"{schema}.chat_gespraech", zeilen)
            self.assertIn(f"{schema}.chat_nachricht", zeilen)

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
