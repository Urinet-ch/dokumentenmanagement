import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

from tools.pruefe_betriebsverweise import (
    AUSNAHMEN,
    DOKUMENTENORDNER,
    DOKUMENTE,
    REPO,
    ZUSATZDOKUMENTE,
    _dokumente,
    main,
    pruefe_konfigurationsschluessel,
    pruefe_restore_rollen,
    pruefe_verweise,
    pruefe_wegwerf_container,
    pruefe_geo_ch_deploy_voraussetzung,
)


def load_tests(loader, tests, pattern):
    tests.addTests(loader.loadTestsFromName("tools.test_pruefe_betriebsdoku"))
    return tests


class BetriebsverweiseTest(unittest.TestCase):
    def test_dokumente_werden_aus_den_vorgegebenen_ordnern_ermittelt(self):
        for ordner in DOKUMENTENORDNER:
            self.schreiben(f"{ordner}/verschachtelt/anleitung.md", "# Anleitung\n")
        self.schreiben("docs/betrieb/nicht-markdown.txt", "kein Dokument\n")

        self.assertEqual(
            tuple(sorted(
                f"{ordner}/verschachtelt/anleitung.md"
                for ordner in DOKUMENTENORDNER
            )),
            _dokumente(self.root),
        )

    def test_dokumente_enthalten_alle_markdown_dateien_des_repositorys(self):
        self.assertEqual(_dokumente(REPO), DOKUMENTE)
        self.assertTrue(set(ZUSATZDOKUMENTE).issubset(DOKUMENTE))
        self.assertIn("docs/sicherheit/abnahme-44-7-entscheidungsblatt.md", DOKUMENTE)

    def test_konfigurationsschluessel(self):
        self.schreiben("backend/src/main/resources/application.properties",
                       "archiv.test.einstellung=wert\n")
        self.schreiben("backend/src/main/java/test/TestConfig.java", """
            @ConfigProperty(name = "archiv.test.injektion")
            private static final String METRIK = "archiv.test.kennzahl";
            private static final String KONFIGURATION = "archiv.test.symbol";
            config.getOptionalValue("archiv.test.abfrage", String.class);
            config.getOptionalValue(KONFIGURATION, String.class);
        """)
        self.schreiben(
            "docs/betrieb/konfiguration.md",
            "`archiv.test.einstellung` `archiv.test.injektion` "
            "`archiv.test.abfrage` `archiv.test.symbol` `archiv.test.kennzahl` "
            "`archiv.test.unbekannt` `archiv.test.*`\n",
        )

        self.assertEqual(
            [
                ("docs/betrieb/konfiguration.md", 1, "archiv.test.kennzahl",
                 "Einstellung nicht in application.properties oder als ConfigProperty gefunden."),
                ("docs/betrieb/konfiguration.md", 1, "archiv.test.unbekannt",
                 "Einstellung nicht in application.properties oder als ConfigProperty gefunden."),
            ],
            pruefe_konfigurationsschluessel(self.root),
        )

    def test_betriebsdokumente_sind_erfasst(self):
        neu = (
            "docs/sicherheit/pruefliste-betrieb.md", "docs/betrieb/zap-baseline-staging.md",
            "docs/sicherheit/abnahme-44-7-entscheidungsblatt.md",
            "docs/betrieb/go-no-go-18-12.md", "docs/betrieb/hypercare-erste-woche.md",
            "docs/betrieb/notfall.md", "docs/betrieb/loeschfolgen-nach-restore.md",
        )
        for dokument in DOKUMENTE:
            self.schreiben(dokument, "`tools/fehlt.py`\n" if dokument in neu else "# Anleitung\n")
        befunde = pruefe_verweise(self.root)
        self.assertEqual(set(neu), {datei for datei, _, _, _ in befunde})

    def test_quellzeilen_und_ausnahmen_werden_ohne_fehlalarm_geprueft(self):
        dokument = "docs/betrieb/anleitung.md"
        self.schreiben(
            dokument,
            "[Quelle](../abnahme/bericht.md:12–15#abschnitt)\n"
            "python3 -c 'print(\"synthetisch\")'\n"
            "bash tests/probe-gate-test.sh\n"
            "sed -n '1,18p' .github/workflows/archiv-restore-probe.yml\n"
            "`scripts/archiv-restore-probe.sh`\n",
        )
        self.schreiben("docs/abnahme/bericht.md", "# Abschnitt\n")

        self.assertTrue(all(AUSNAHMEN["pfade"].values()))
        self.assertTrue(all(AUSNAHMEN["module"].values()))
        self.assertTrue(all(AUSNAHMEN["generierte_ordner"].values()))
        self.assertEqual([], pruefe_verweise(self.root, (dokument,)))

    def test_hypercare_verweise_und_skriptoptionen_werden_geprueft(self):
        dokument = "docs/betrieb/hypercare-erste-woche.md"
        self.assertIn(dokument, DOKUMENTE)
        self.schreiben("tools/rauchtest_go.py", 'parser.add_argument("--echt")\n')
        self.schreiben(dokument, "[Fehlt](fehlend.md)\npython3 tools/rauchtest_go.py --erfunden\n")
        befunde = pruefe_verweise(self.root, (dokument,))
        self.assertEqual(
            [(1, "fehlend.md"), (2, "tools/rauchtest_go.py --erfunden")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.dokumente = ("docs/betrieb/anleitung.md",)

    def tearDown(self):
        self.temp.cleanup()

    def schreiben(self, pfad, text):
        datei = self.root / pfad
        datei.parent.mkdir(parents=True, exist_ok=True)
        datei.write_text(text, encoding="utf-8")

    def pruefen(self, text):
        self.schreiben(self.dokumente[0], text)
        return pruefe_verweise(self.root, self.dokumente)

    def test_pfade_module_optionen_und_anker(self):
        self.schreiben("tools/wechsel/start.py", 'parser.add_argument("--ziel")\n')
        self.schreiben(".github/workflows/ci.yml", "name: CI\n")
        self.schreiben("docs/ziel.md", "# Prüfung: Äpfel & Birnen\n# Prüfung: Äpfel & Birnen\n")
        befunde = self.pruefen(
            "`tools/wechsel/start.py` `.github/workflows/ci.yml`\n"
            "[Ziel](../ziel.md#prüfung-äpfel--birnen-1)\n"
            "python3 -m tools.wechsel.start \\\n  --ziel <pfad>\n"
            "`backend/target/leistungsbasis.csv`\n"
            "`deploy/<umgebung>/compose.yml`\n"
        )
        self.assertEqual([], befunde)

    def test_fehlende_pfade_optionen_und_anker_mit_zeile(self):
        self.schreiben("tools/start.py", 'parser.add_argument("--ziel-lang", "--kein--ziel")\n')
        self.schreiben("docs/ziel.md", "# Vorhanden\n```\n# Versteckt\n```\n")
        befunde = self.pruefen(
            "`deploy/fehlt.yml` `.github/workflows/fehlt.yml`\n"
            "[Ziel](../ziel.md#versteckt)\n"
            "python3 tools/start.py \\\n  --ziel\n"
            "bash tools/fehlt.sh\n"
        )
        self.assertEqual(
            [(1, ".github/workflows/fehlt.yml"), (1, "deploy/fehlt.yml"),
             (2, "../ziel.md#versteckt"), (3, "tools/start.py --ziel"),
             (5, "tools/fehlt.sh")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )

    def test_externe_skriptpfade_nur_mit_begruendeter_ausnahme(self):
        befunde = self.pruefen(
            "bash /usr/local/sbin/probe-secrets\n"
            "bash /anderes/fehlt.sh\n"
        )
        self.assertEqual(1, len(befunde))
        self.assertIn("ausserhalb", befunde[0][3])

    def test_links_und_direkte_aufrufe_werden_geprueft(self):
        self.schreiben("tools/start.sh", 'echo "--echt"\n')
        self.schreiben("docs/ziel.md", "# Titel\n")
        self.schreiben("docs/betrieb/docs/lokal.md", "# Lokal\n")
        befunde = self.pruefen(
            "[Vorhanden](/docs/ziel.md#titel) [Lokal](docs/lokal.md#lokal) [Fehlt](../fehlt.md)\n"
            "tools/start.sh --echt --erfunden\n"
            "python3 tools\n"
        )
        self.assertEqual(
            [(1, "../fehlt.md"), (2, "tools/start.sh --erfunden"), (3, "tools")],
            [(zeile, ziel) for _, zeile, ziel, _ in befunde],
        )
        self.assertIn("keine Datei", befunde[-1][3])

    def test_anker_ohne_dateipfad_und_ueberschriftenkollisionen(self):
        self.schreiben("docs/ziel.md", "# Ziel\n")
        self.assertEqual([], self.pruefen(
            "# Titel\n# Titel-1\n# Titel\n"
            "[Lokal](#titel-2)\n\n"
            "Ein [Link](../ziel.md) &amp; Text\n"
            "=================================\n"
            "[Setext](#ein-link--text)\n"
        ))

    def test_fehlendes_dokument_ist_fehler(self):
        with self.assertRaises(FileNotFoundError):
            pruefe_verweise(self.root, self.dokumente)

    def test_restore_rollen_und_optionen_entsprechen_probe_und_initialisierung(self):
        dateien = (
            "docs/wiederherstellung.md", "deploy/probe/compose.yml",
            "deploy/infomaniak/db/10-archiv-rollen.sh", "deploy/backup/test/restore-db-init.sh",
        )
        for datei in dateien:
            self.schreiben(datei, (REPO / datei).read_text(encoding="utf-8"))
        self.assertEqual([], pruefe_restore_rollen(self.root))

        anleitung = (self.root / dateien[0]).read_text(encoding="utf-8")
        for original, falsch in (
            ("--role=archiv_owner", "--role=archiv_app"),
            ("--role=keycloak", "--role=keycloak_app"),
            ("--no-acl", "--no-privileges"),
            ("`keycloak`", "`keycloak_app`"),
        ):
            with self.subTest(falsch=falsch):
                self.schreiben(dateien[0], anleitung.replace(original, falsch, 1))
                self.assertTrue(pruefe_restore_rollen(self.root))

        self.schreiben(dateien[0], anleitung)
        init = (self.root / dateien[2]).read_text(encoding="utf-8")
        self.schreiben(dateien[2], init.replace("create role archiv_owner", "create role andere_rolle"))
        self.assertTrue(pruefe_restore_rollen(self.root))

    def test_wegwerf_container_brauchen_die_ergaenzung_ohne_feste_adresse(self):
        mit = ("sudo docker compose --project-directory /srv/apps/archiv -f /srv/apps/archiv/compose.yml "
               "-f /srv/etc/archiv-compose-run.yml \\\n  run --rm --no-deps -T api \\\n  hilfe\n")
        ohne = ("sudo docker compose --project-directory <compose-verzeichnis> -f <compose-datei> \\\n"
                "  run --rm --no-deps -T -l traefik.enable=false kc \\\n  bash\n")
        migration = ("sudo docker compose -f /srv/apps/archiv/compose.yml \\\n"
                     "  run --rm --no-deps -T migration\n")
        lokal = "docker compose run --rm restore\n"
        self.schreiben("docs/betrieb/a.md", "```sh\n" + mit + ohne + migration + lokal + "```\n")
        self.schreiben("deploy/backup/taeglich.sh",
                       'compose --file "$ohne_feste_adresse" run --rm api\ncompose run --no-deps -T kc \\\n  -c x\n')
        self.assertEqual(
            [("docs/betrieb/a.md", 5, "compose run", "Ohne -f /srv/etc/archiv-compose-run.yml (feste Adresse, SR-B16-03)."),
             ("deploy/backup/taeglich.sh", 2, "compose run", 'Ohne --file "$ohne_feste_adresse" (SR-B16-03).')],
            pruefe_wegwerf_container(self.root))

    def test_repository_hat_keine_wegwerf_container_ohne_ergaenzung(self):
        self.assertEqual([], pruefe_wegwerf_container())

    def test_geo_ch_deploy_voraussetzung_ist_dokumentiert(self):
        self.schreiben(
            "docs/betrieb/deploy-environment.md",
            "nicht vor Urinet-ch/infomaniak-vps#73 und #77 + einrichten.sh deployen.\n",
        )
        self.assertEqual([], pruefe_geo_ch_deploy_voraussetzung(self.root))

        self.schreiben(
            "docs/betrieb/deploy-environment.md",
            "nicht vor Urinet-ch/infomaniak-vps#73 und #76 + einrichten.sh deployen.\n",
        )
        self.assertEqual(
            [("docs/betrieb/deploy-environment.md", 1, "geo-ch deploy",
              "Die Voraussetzung aus Urinet-ch/infomaniak-vps#73 und #77 sowie einrichten.sh fehlt.")],
            pruefe_geo_ch_deploy_voraussetzung(self.root),
        )

    def test_cli_meldet_befunde_und_lesefehler(self):
        ausgabe = StringIO()
        with patch("tools.pruefe_betriebsverweise.pruefe_verweise",
                   return_value=[("docs/a.md", 3, "tools/fehlt.py", "fehlt")]), redirect_stdout(ausgabe):
            self.assertEqual(1, main())
        self.assertIn("docs/a.md:3: tools/fehlt.py", ausgabe.getvalue())

        fehler = StringIO()
        with patch("tools.pruefe_betriebsverweise.pruefe_verweise",
                   side_effect=OSError("nicht lesbar")), redirect_stderr(fehler):
            self.assertEqual(2, main())
        self.assertIn("nicht lesbar", fehler.getvalue())


if __name__ == "__main__":
    unittest.main()
