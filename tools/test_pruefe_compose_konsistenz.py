import copy
import contextlib
import io
import json
import re
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from tools import pruefe_compose_konsistenz as pruefung


def modell():
    labels = {
        "traefik.http.routers.archiv.rule": "Host(`example.invalid`) && PathPrefix(`/`)",
        "traefik.http.routers.archiv.entrypoints": "websecure",
        "traefik.http.routers.archiv.middlewares": "geo-ch@file,archiv-public-drossel",
        "traefik.http.routers.archiv-api.rule": "Host(`example.invalid`) && PathPrefix(`/api/`)",
        "traefik.http.routers.archiv-api.entrypoints": "websecure",
        "traefik.http.routers.archiv-api.middlewares": "geo-ch@file,archiv-public-drossel",
        "traefik.http.routers.archiv-public.rule": "PathPrefix(`/public/`)",
        "traefik.http.routers.archiv-public.entrypoints": "websecure",
        "traefik.http.routers.archiv-public.middlewares": "geo-ch@file,archiv-public-drossel",
        "traefik.http.routers.archiv-public-suche.rule": "Path(`/public/v1/suche`) || Path(`/public/v1/suche/`)",
        "traefik.http.routers.archiv-public-suche.entrypoints": "websecure",
        "traefik.http.routers.archiv-public-suche.middlewares":
            "geo-ch@file,archiv-public-drossel,archiv-public-suche-drossel",
        "traefik.http.routers.archiv-health.rule":
            "Host(`example.invalid`) && Path(`/q/health/live`)",
        "traefik.http.routers.archiv-health.entrypoints": "websecure",
        "traefik.http.routers.archiv-health.middlewares": "archiv-public-drossel",
        "traefik.http.routers.archiv-api-tailnet.rule": "PathPrefix(`/api/`)",
        "traefik.http.routers.archiv-api-tailnet.entrypoints": "tailnet",
        "traefik.http.routers.archiv-api-tailnet.middlewares":
            "archiv-api-tailnet-quelle,archiv-api-tailnet",
        "traefik.http.middlewares.archiv-api-tailnet-quelle.ipallowlist.sourcerange":
            "198.51.100.0/32",
        "traefik.http.middlewares.archiv-api-tailnet.headers.customrequestheaders.X-Archiv-Zugangsweg":
            "tailnet",
    }
    for name in ("archiv-public-drossel", "archiv-public-suche-drossel"):
        for feld in ("average", "burst"):
            labels[f"traefik.http.middlewares.{name}.ratelimit.{feld}"] = "1"
        labels[f"traefik.http.middlewares.{name}.ratelimit.period"] = "1s"
    def dienst(web):
        return {
            "image": "example.invalid/test@sha256:" + "a" * 64,
            "healthcheck": {"test": ["CMD", "true"], "interval": "1s", "timeout": "1s", "retries": 1},
            "mem_limit": "64m", "cpus": "0.5",
            "pids_limit": 64,
            "networks": {"intern": {}, **({"web-archiv": {}} if web else {})},
            "labels": {"traefik.docker.network": "web-archiv"} if web else {},
            "environment": {},
        }
    api, db, kc, sftp, werkzeuge = (
        dienst(True), dienst(False), dienst(True), dienst(False), dienst(False),
    )
    werkzeuge["image"] = "archiv:werkzeuge-current"
    werkzeuge["networks"] = {"werkzeuge": {}}
    api["environment"]["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = "198.51.100.0/28"
    api["environment"]["ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES"] = "172.31.254.2/32"
    api["networks"]["web-archiv"] = {"ipv4_address": "172.31.254.11"}
    kc["networks"]["web-archiv"] = {"ipv4_address": "172.31.254.12"}
    sftp["image"] = "archiv:sftp-current"
    sftp["networks"] = {"web-archiv": {"ipv4_address": "172.31.254.13"}}
    sftp["labels"] = {
        "traefik.enable": "true",
        "traefik.docker.network": "web-archiv",
        "traefik.tcp.routers.archiv-sftp.entrypoints": "sftp",
        "traefik.tcp.routers.archiv-sftp.rule": "HostSNI(`*`)",
        "traefik.tcp.routers.archiv-sftp.service": "archiv-sftp",
        "traefik.tcp.routers.archiv-sftp.middlewares": "archiv-sftp-allow",
        "traefik.tcp.middlewares.archiv-sftp-allow.ipallowlist.sourcerange":
            "${ARCHIV_SFTP_ALLOWED_CIDRS:?fehlt}",
        "traefik.tcp.services.archiv-sftp.loadbalancer.server.port": "2222",
    }
    api["volumes"] = [{"type": "volume", "source": "eingang", "target": "/srv/eingang"}]
    sftp["volumes"] = [{"type": "volume", "source": "eingang", "target": "/srv/eingang"}]
    sftp["secrets"] = [
        {"source": "archiv_sftp_hostkey"},
        {"source": "archiv_sftp_schluessel"},
    ]
    api["labels"].update(labels)
    kc["labels"].update({
        "traefik.http.routers.archiv-auth.rule":
            "Host(`example.invalid`) && PathPrefix(`/realms/`)",
        "traefik.http.routers.archiv-auth.entrypoints": "websecure",
        "traefik.http.routers.archiv-auth.middlewares": "geo-ch@file,archiv-auth-sts",
        "traefik.http.middlewares.archiv-auth-sts.headers.stsseconds": "86400",
    })
    return {
        "services": {"api": api, "db": db, "kc": kc, "sftp": sftp, "werkzeuge": werkzeuge},
        "networks": {
            "intern": {"internal": True},
            "werkzeuge": {"internal": True},
            "web-archiv": {"external": True, "name": "web-archiv"},
        },
        "volumes": {"eingang": {"name": "archiv_eingang"}},
        "secrets": {"archiv_sftp_hostkey": {}, "archiv_sftp_schluessel": {}},
    }


def probemodell():
    return {
        "services": {
            "api": {
                "networks": {"intern": {}},
                "environment": {
                    "ARCHIV_ROLLE": "api",
                    "ARCHIV_DB_MIGRATION_SEPARAT": "false",
                    "ARCHIV_SECRETS_PFLICHT_MIGRATION": "archiv_db_owner",
                },
                "secrets": [{"source": "archiv_db_owner"}, {"source": "archiv_api_token_pepper"}],
            },
            "db": {"networks": {"intern": {}}},
            "kc": {"networks": {"intern": {}}},
            "restore": {
                "networks": {"intern": {}, "ausgang": {}},
                "environment": {"ARCHIV_RESTORE_QUELLSTUFE": "B"},
                "secrets": [
                    {"source": "archiv_db_app"},
                    {"source": "s3_probe_zugang_id", "target": "/run/secrets/s3_app_zugang_id"},
                    {"source": "s3_probe_zugang_geheimnis", "target": "/run/secrets/s3_app_zugang_geheimnis"},
                ],
            },
        },
        "networks": {"intern": {"internal": True}, "ausgang": {}},
    }


class ComposePruefungTest(unittest.TestCase):
    def test_synthetische_vorlage_ohne_befund(self):
        self.assertEqual([], pruefung.pruefe_compose(modell()))

    def test_prozessgrenze_und_policy_schluessel_werden_erzwungen(self):
        regressions = (
            ("PROZESSGRENZE", lambda d: d["services"]["api"].update(pids_limit=65)),
            ("PROZESSGRENZE", lambda d: d["services"]["api"].update(pids_limit=True)),
            ("PROZESSGRENZE", lambda d: d["services"]["db"].pop("pids_limit")),
            ("PROZESSGRENZE", lambda d: d["services"]["sftp"].pop("pids_limit")),
            ("PROZESSGRENZE", lambda d: d["services"]["werkzeuge"].pop("pids_limit")),
            ("POLICY_SCHLUESSEL", lambda d: d["services"]["api"].update(ulimits={"nofile": {"soft": 1, "hard": 2}})),
            ("POLICY_SCHLUESSEL", lambda d: d["services"]["api"].update(logging={"driver": "json-file"})),
        )
        for code, aendern in regressions:
            with self.subTest(code=code):
                daten = modell()
                aendern(daten)
                self.assertIn(code, {befund["code"] for befund in pruefung.pruefe_compose(daten)})

    def test_infra_policy_service_schluessel_allowlist_fuer_beide_compose_dateien(self):
        for pruefen, daten in (
            (pruefung.pruefe_compose, modell()),
            (pruefung.pruefe_probe, probemodell()),
        ):
            daten["services"]["api"]["init"] = True
            self.assertNotIn("POLICY_SCHLUESSEL", {b["code"] for b in pruefen(daten)})
            for schluessel, wert in (
                ("privileged", True),
                ("cap_add", ["CAP_SYNTHETIC"]),
                ("ports", ["synthetic"]),
                ("ulimits", {"example": {"soft": 1, "hard": 1}}),
            ):
                with self.subTest(pruefen=pruefen.__name__, schluessel=schluessel):
                    fall = copy.deepcopy(daten)
                    fall["services"]["api"][schluessel] = wert
                    self.assertIn("POLICY_SCHLUESSEL", {b["code"] for b in pruefen(fall)})

    def test_jvm_dienste_ohne_prozessgrenze_sind_zulaessig(self):
        daten = modell()
        for name in ("api", "kc"):
            daten["services"][name].pop("pids_limit")
        self.assertEqual([], pruefung.pruefe_compose(daten))

    def test_migrationsdienst_verwendet_app_image_ohne_healthcheck(self):
        daten = modell()
        migration = copy.deepcopy(daten["services"]["db"])
        migration["image"] = "archiv:current"
        migration.pop("healthcheck")
        daten["networks"]["migration-ausgang"] = {}
        migration["networks"]["migration-ausgang"] = {}
        migration["command"] = ["java", "-Darchiv.secrets.pflicht=archiv_db_app"]
        migration["secrets"] = ["archiv_db_app", "archiv_db_owner", "namenssperre_salz",
                                "archiv_data_key", "archiv_data_key_vorher"]
        daten["services"]["migration"] = migration

        self.assertEqual([], pruefung.pruefe_compose(daten))
        for secret in migration["secrets"]:
            fall = copy.deepcopy(daten)
            fall["services"]["migration"]["secrets"].remove(secret)
            self.assertIn("MIGRATION_SECRETS", {b["code"] for b in pruefung.pruefe_compose(fall)})
        for secret in ("infomaniak_ai_token", "s3_app_zugang_id", "s3_app_zugang_geheimnis",
                       "archiv_manifest_key", "archiv_api_token_pepper"):
            fall = copy.deepcopy(daten)
            fall["services"]["migration"]["secrets"].append(secret)
            self.assertIn("MIGRATION_SECRETS", {b["code"] for b in pruefung.pruefe_compose(fall)})
        fall = copy.deepcopy(daten)
        fall["services"]["migration"]["command"].remove("-Darchiv.secrets.pflicht=archiv_db_app")
        self.assertIn("MIGRATION_SECRETS", {b["code"] for b in pruefung.pruefe_compose(fall)})
        del migration["networks"]["migration-ausgang"]
        self.assertIn("DIENST_NETZ", {b["code"] for b in pruefung.pruefe_compose(daten)})
        migration["networks"]["migration-ausgang"] = {}
        migration["networks"]["web-archiv"] = {}
        self.assertIn("WEB_ZUGRIFF", {b["code"] for b in pruefung.pruefe_compose(daten)})
        del migration["networks"]["web-archiv"]
        fall = copy.deepcopy(daten)
        fall["services"]["db"]["networks"]["migration-ausgang"] = {}
        self.assertIn("DIENST_NETZ", {b["code"] for b in pruefung.pruefe_compose(fall)})
        fall = copy.deepcopy(daten)
        fall["networks"]["migration-ausgang"]["internal"] = True
        self.assertIn("DIENST_NETZ", {b["code"] for b in pruefung.pruefe_compose(fall)})
        migration["labels"]["traefik.enable"] = "true"
        self.assertIn("MIGRATION_TRAEFIK", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_traefik_regeln_verwerfen_einfache_anfuehrungszeichen(self):
        for pruefe, daten in ((pruefung.pruefe_compose, modell()), (pruefung.pruefe_probe, probemodell())):
            for protokoll in ("http", "tcp"):
                with self.subTest(pruefe=pruefe.__name__, protokoll=protokoll):
                    fall = copy.deepcopy(daten)
                    fall["services"]["api"]["labels"] = [
                        f"traefik.{protokoll}.routers.test.rule=Host('falsch')",
                    ]
                    self.assertIn("TRAEFIK_REGEL_ANFUEHRUNG", {b["code"] for b in pruefe(fall)})
                    fall["services"]["api"]["labels"][0] = (
                        f'traefik.{protokoll}.routers.test.rule=Host("doppelt") && Path(`apostroph\'s`)'
                    )
                    self.assertNotIn("TRAEFIK_REGEL_ANFUEHRUNG", {b["code"] for b in pruefe(fall)})

    def test_auth_router_darf_nicht_middleware_der_api_nutzen(self):
        daten = modell()
        daten["services"]["api"]["labels"]["traefik.http.middlewares.archiv-sts.headers.stsseconds"] = "86400"
        daten["services"]["kc"]["labels"] = [
            "traefik.docker.network=web-archiv",
            "traefik.http.routers.archiv-auth.middlewares=archiv-sts",
        ]
        befunde = pruefung.pruefe_compose(daten)
        self.assertIn(
            ("MIDDLEWARE_FREMDER_DIENST", "services.kc.routers.archiv-auth"),
            [(b["code"], b["ort"]) for b in befunde],
        )

    def test_auth_router_mit_eigener_middleware_und_docker_provider(self):
        daten = modell()
        daten["services"]["kc"]["labels"] = [
            "traefik.docker.network=web-archiv",
            "traefik.http.routers.archiv-auth.rule=Host(`example.invalid`) && PathPrefix(`/realms/`)",
            "traefik.http.routers.archiv-auth.entrypoints=websecure",
            "traefik.http.routers.archiv-auth.middlewares= geo-ch@file,archiv-auth-sts@docker ",
            "traefik.http.middlewares.archiv-auth-sts.headers.stsseconds=86400",
        ]
        self.assertEqual([], pruefung.pruefe_compose(daten))
        daten["services"]["kc"]["labels"][3] = (
            "traefik.http.routers.archiv-auth.middlewares=geo-ch@file,archiv-auth-sts@file"
        )
        self.assertIn("MIDDLEWARE_FREMDER_DIENST", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_geo_ch_steht_an_erster_stelle_und_tailnet_bleibt_ausgenommen(self):
        daten = modell()
        self.assertNotIn("GEO_CH_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

        daten["services"]["api"]["labels"]["traefik.http.routers.archiv.middlewares"] = (
            "archiv-public-drossel,geo-ch@file"
        )
        self.assertIn("GEO_CH_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_notfallvariante_und_anmeldevariante_sind_begrenzt(self):
        daten = modell()
        notfall_mittel = {
            "archiv": "archiv-sts,archiv-api-oeffentlich,archiv-drossel",
            "archiv-api": "archiv-sts,archiv-api-oeffentlich,archiv-drossel,archiv-api-gleichzeitig",
            "archiv-public": "archiv-sts,archiv-api-oeffentlich,archiv-public-drossel,archiv-public-gleichzeitig",
            "archiv-public-suche": (
                "archiv-sts,archiv-api-oeffentlich,archiv-public-suche-drossel,archiv-public-drossel,"
                "archiv-public-gleichzeitig"
            ),
            "archiv-auth": "archiv-auth-sts,archiv-auth-drossel",
        }
        for name, middlewares in notfall_mittel.items():
            dienst = "kc" if name == "archiv-auth" else "api"
            schluessel = f"traefik.http.routers.{name}.middlewares"
            daten["services"][dienst]["labels"][schluessel] = middlewares
        self.assertEqual([], pruefung.pruefe_geo_ch_router(daten, land_sperre_aus=True))

        daten["services"]["api"]["labels"]["traefik.http.routers.archiv-api.middlewares"] = (
            "geo-ch@file,archiv-sts"
        )
        self.assertIn(
            "GEO_CH_ROUTER",
            {befund["code"] for befund in pruefung.pruefe_geo_ch_router(daten, land_sperre_aus=True)},
        )

        daten = modell()
        daten["services"]["kc"]["labels"]["traefik.http.routers.archiv-auth.middlewares"] = (
            "archiv-auth-tailnet-quelle,archiv-auth-sts"
        )
        daten["services"]["kc"]["labels"][
            "traefik.http.middlewares.archiv-auth-tailnet-quelle.ipallowlist.sourcerange"
        ] = "${ARCHIV_TAILNET_BEREICHE:?ARCHIV_TAILNET_BEREICHE fehlt}"
        self.assertEqual([], pruefung.pruefe_geo_ch_router(daten, anmeldung_nur_tailnet=True))
        notfall = copy.deepcopy(daten)
        for name in ("archiv", "archiv-api", "archiv-public", "archiv-public-suche"):
            schluessel = f"traefik.http.routers.{name}.middlewares"
            notfall["services"]["api"]["labels"][schluessel] = notfall_mittel[name]
        self.assertEqual(
            [],
            pruefung.pruefe_geo_ch_router(
                notfall, land_sperre_aus=True, anmeldung_nur_tailnet=True,
            ),
        )
        daten["services"]["api"]["labels"]["traefik.http.routers.archiv.middlewares"] = (
            "archiv-sts,archiv-drossel"
        )
        self.assertIn(
            "GEO_CH_ROUTER",
            {befund["code"] for befund in pruefung.pruefe_geo_ch_router(daten, anmeldung_nur_tailnet=True)},
        )

        daten = modell()
        daten["services"]["api"]["labels"]["traefik.http.routers.archiv-api-tailnet.middlewares"] += (
            ",geo-ch@file"
        )
        self.assertIn("GEO_CH_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_liveness_router_bleibt_auf_live_pfad_begrenzt_und_ohne_geo_ch(self):
        daten = modell()
        self.assertNotIn("GEO_CH_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

        daten["services"]["api"]["labels"]["traefik.http.routers.archiv-health.rule"] = (
            "Host(`example.invalid`) && PathPrefix(`/q/`)"
        )
        self.assertIn("GEO_CH_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_jede_kategorie_meldet_regression(self):
        aenderungen = (
            ("HEALTHCHECK", lambda d: d["services"]["db"].pop("healthcheck")),
            ("HEALTHCHECK", lambda d: d["services"]["db"]["healthcheck"].update(timeout="0s")),
            ("RESSOURCEN", lambda d: d["services"]["api"].update(cpus="0")),
            ("DIENST_NETZ", lambda d: d["services"]["db"].update(networks={"fremd": {}})),
            ("DIENST_NETZ", lambda d: d["services"]["werkzeuge"].update(networks={"intern": {}})),
            ("WEB_ZUGRIFF", lambda d: d["services"]["db"]["networks"].update({"web-archiv": {}})),
            ("WEB_ARCHIV_ADRESSE", lambda d: d["services"]["kc"]["networks"].update({"web-archiv": {}})),
            ("WEB_ARCHIV_ADRESSE", lambda d: d["services"]["api"]["networks"]["web-archiv"].update(
                ipv4_address="172.31.254.2")),
            ("WEB_ARCHIV_ADRESSE", lambda d: d["services"]["sftp"]["networks"]["web-archiv"].update(
                ipv4_address="172.31.254.11")),
            ("ZUGANGSWEG_PROXY", lambda d: d["services"]["api"]["environment"].update(
                ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES="172.31.254.0/28")),
            ("ZUGANGSWEG_PROXY", lambda d: d["services"]["api"]["environment"].pop(
                "ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES")),
            ("NETZ_WEB", lambda d: d["networks"].update(web={"external": True, "name": "web"})),
            ("NETZ_TRAEFIK", lambda d: d["services"]["kc"]["labels"].update(
                {"traefik.docker.network": "web"})),
            ("PORTS", lambda d: d["services"]["db"].update(ports=["1234:1234"])),
            ("IMAGE_DIGEST", lambda d: d["services"]["kc"].update(image="example.invalid/test:latest")),
            ("PUBLIC_ROUTER", lambda d: d["services"]["api"]["labels"].pop(
                "traefik.http.routers.archiv-public.middlewares")),
            ("PUBLIC_ROUTER", lambda d: d["services"]["api"]["labels"].update(
                {"traefik.http.routers.archiv-public.rule": "!PathPrefix(`/public/`)"})),
            ("RATELIMIT", lambda d: d["services"]["api"]["labels"].update(
                {"traefik.http.middlewares.archiv-public-drossel.ratelimit.average": "0"})),
            ("RATELIMIT", lambda d: d["services"]["api"]["labels"].update(
                {"traefik.http.middlewares.archiv-public-drossel.ratelimit.period": "0s"})),
        )
        for code, aendern in aenderungen:
            with self.subTest(code=code):
                daten = modell()
                aendern(daten)
                self.assertIn(code, {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_sftp_getrenntes_netz_volume_und_nur_eigene_secrets(self):
        daten = modell()
        daten["services"]["sftp"]["networks"]["web"] = {}
        daten["services"]["sftp"]["volumes"][0]["source"] = "anderes"
        daten["services"]["sftp"]["secrets"].append({"source": "archiv_data_key"})

        codes = {befund["code"] for befund in pruefung.pruefe_compose(daten)}

        self.assertIn("SFTP_NETZ", codes)
        self.assertIn("WEB_ZUGRIFF", codes)
        self.assertIn("SFTP_VOLUME", codes)
        self.assertIn("SFTP_SECRETS", codes)

        daten = modell()
        daten["services"]["sftp"]["networks"]["intern"] = {}
        self.assertIn("SFTP_NETZ", {befund["code"] for befund in pruefung.pruefe_compose(daten)})

    def test_sftp_router_und_pflichtvariable_sind_notwendig(self):
        labels = modell()["services"]["sftp"]["labels"]
        for key in labels:
            with self.subTest(key=key):
                daten = modell()
                daten["services"]["sftp"]["labels"].pop(key)
                self.assertTrue(pruefung.pruefe_compose(daten))
        daten = modell()
        daten["services"]["sftp"]["labels"]["traefik.tcp.routers.archiv-sftp.rule"] = "HostSNI('*')"
        codes = {b["code"] for b in pruefung.pruefe_compose(daten)}
        self.assertIn("SFTP_ROUTER", codes)
        self.assertIn("TRAEFIK_REGEL_ANFUEHRUNG", codes)
        for wert in ("", "${ARCHIV_SFTP_ALLOWED_CIDRS:-}", "192.0.2.0/24"):
            daten = modell()
            daten["services"]["sftp"]["labels"][
                "traefik.tcp.middlewares.archiv-sftp-allow.ipallowlist.sourcerange"] = wert
            self.assertIn("SFTP_ROUTER", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_sicherungsalarm_workflow_patch_uebergibt_variable_an_bundle(self):
        root = pruefung.REPO
        workflow = Path(".github/workflows/infomaniak-deploy.yml")
        with tempfile.TemporaryDirectory() as temp:
            ordner = Path(temp)
            ziel = ordner / workflow
            ziel.parent.mkdir(parents=True)
            ziel.write_text((root / workflow).read_text())
            text = ziel.read_text()
            start = text.index("      - name: Bundle schnüren")
            ende = text.index("      - name:", start + len("      - name:"))
            bundle = text[start:ende]
            self.assertIn("ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV: "
                          "${{ vars.ARCHIV_UEBERWACHUNG_SICHERUNG_AKTIV }}", bundle)
            self.assertIn("bash .github/scripts/schreibe-env.sh bundle/.env", bundle)

    def test_workflow_patch_uebergibt_cidrs_und_schuetzt_env(self):
        root = pruefung.REPO
        workflow = Path(".github/workflows/infomaniak-deploy.yml")
        with tempfile.TemporaryDirectory() as temp:
            ordner = Path(temp)
            ziel = ordner / workflow
            ziel.parent.mkdir(parents=True)
            ziel.write_text((root / workflow).read_text())
            text = ziel.read_text()
            self.assertEqual(4, text.count("ARCHIV_SFTP_ALLOWED_CIDRS: ${{ secrets.ARCHIV_SFTP_ALLOWED_CIDRS }}"))
            start = text.index("          python3 tools/pruefe_deploy_netze.py")
            ende = text.index("          # Die Datenbank sieht", start)
            befehle = text[start:ende].replace("          bash .github/scripts/schreibe-env.sh bundle/.env",
                                               "          : > bundle/.env")
            (ordner / "tools").mkdir()
            (ordner / "tools/pruefe_deploy_netze.py").write_text(
                (root / "tools/pruefe_deploy_netze.py").read_text())
            for wert, erwartet in (("192.0.2.0/24,2001:db8::/32", 0), ("", 1),
                                   ("192.0.2.1\nFREMD=wert", 1), ("${FREMD}", 1)):
                with self.subTest(wert=wert):
                    (ordner / "bundle").mkdir(exist_ok=True)
                    (ordner / "bundle/.env").unlink(missing_ok=True)
                    ergebnis = subprocess.run(["bash", "-e", "-c", befehle], cwd=ordner,
                                              env={"ARCHIV_SFTP_ALLOWED_CIDRS": wert,
                                                   "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE": "192.0.2.0/28",
                                                   "ARCHIV_WERKZEUGE_IMAGE": "archiv:werkzeuge-current"},
                                              text=True, capture_output=True)
                    self.assertEqual(erwartet, ergebnis.returncode, ergebnis.stdout)
                    if erwartet == 0:
                        erwartet_env = "ARCHIV_SFTP_ALLOWED_CIDRS=" + wert + "\n"
                        if 'printf \'ARCHIV_WERKZEUGE_IMAGE=' in befehle:
                            erwartet_env = ("ARCHIV_MANDANT_GESCHAEFTSJAHR_FOLGT_BELEGDATUM=urinet\n"
                                            "ARCHIV_WERKZEUGE_IMAGE=archiv:werkzeuge-current\n"
                                            "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE=192.0.2.0/28\n"
                                            + erwartet_env)
                        self.assertEqual(erwartet_env, (ordner / "bundle/.env").read_text())
                    else:
                        self.assertFalse((ordner / "bundle/.env").exists())

    def test_jedes_compose_secret_wird_vom_deploy_workflow_geschrieben(self):
        # Am 14.12.2026 scheiterte ein Deploy, weil compose.yml die Secret-Datei archiv_data_key_vorher verlangte,
        # der Workflow sie aber nicht schrieb (Policy der VPS lehnt das Bundle ab).
        import re
        root = pruefung.REPO
        compose = (root / "deploy/infomaniak/compose.yml").read_text()
        workflow = (root / ".github/workflows/infomaniak-deploy.yml").read_text()
        verlangt = set(re.findall(r"^\s+file: \./secrets/([a-z0-9_]+)\s*$", compose, re.MULTILINE))
        geschrieben = set(re.findall(r"^\s+schreibe ([a-z0-9_]+) ", workflow, re.MULTILINE))
        # <rolle>_scram erzeugt der Workflow aus dem Klartext-Secret (scram-verifier.py)
        geschrieben |= {name + "_scram" for name in geschrieben}
        self.assertTrue(verlangt, "keine Secrets in compose.yml gefunden")
        self.assertEqual(set(), verlangt - geschrieben,
                         "Secret-Dateien, die compose.yml verlangt und der Deploy-Workflow nicht schreibt")

    def test_werkzeug_workflow_patch_schreibt_compose_pflichtvariablen(self):
        root = pruefung.REPO
        workflow = Path(".github/workflows/infomaniak-deploy.yml")
        with tempfile.TemporaryDirectory() as temp:
            ordner = Path(temp)
            ziel = ordner / workflow
            ziel.parent.mkdir(parents=True)
            ziel.write_text((root / workflow).read_text())
            text = ziel.read_text()
            start = text.index("          python3 tools/pruefe_deploy_netze.py")
            ende = text.index("          # Die Datenbank sieht", start)
            (ordner / "bundle").mkdir()
            (ordner / ".github/scripts").mkdir(parents=True)
            (ordner / "tools").mkdir()
            (ordner / "tools/pruefe_deploy_netze.py").write_text(
                (root / "tools/pruefe_deploy_netze.py").read_text())
            (ordner / ".github/scripts/schreibe-env.sh").write_text(
                (root / ".github/scripts/schreibe-env.sh").read_text())
            env = {"PATH": "/usr/bin:/bin", "HOST_ARCHIV": "beispiel.invalid",
                   "ARCHIV_SFTP_ALLOWED_CIDRS": "192.0.2.0/24",
                   "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE": "192.0.2.0/28",
                   "ARCHIV_WERKZEUGE_IMAGE": "archiv:werkzeuge-current"}
            self.assertIn("ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE: "
                          "${{ secrets.ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE }}",
                          text[text.index("      - name: Bundle schnüren"):start])
            befehle = text[start:ende]
            subprocess.run(["bash", "-e", "-c", befehle], cwd=ordner, env=env, check=True, capture_output=True)
            env_inhalt = (ordner / "bundle/.env").read_text()
            werte = dict(zeile.split("=", 1) for zeile in env_inhalt.splitlines())
            compose = (root / "deploy/infomaniak/compose.yml").read_text()
            pflicht = set(re.findall(r"\$\{([A-Za-z_][A-Za-z0-9_]*):\?", compose))
            self.assertTrue(pflicht)
            self.assertTrue(all(werte.get(name) for name in pflicht), pflicht - werte.keys())
            for name in ("ARCHIV_SFTP_ALLOWED_CIDRS", "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"):
                for wert in ("", "192.0.2.1\nFREMD=wert", "${FREMD}"):
                    with self.subTest(name=name, wert=wert):
                        ungueltig = {**env, name: wert}
                        (ordner / "bundle/.env").unlink(missing_ok=True)
                        ergebnis = subprocess.run(["bash", "-e", "-c", befehle], cwd=ordner,
                                                  env=ungueltig, capture_output=True)
                        self.assertNotEqual(0, ergebnis.returncode)
                        self.assertFalse((ordner / "bundle/.env").exists())

    def test_eigene_images_muessen_trotzdem_auf_basiert_digest_geprueft_werden(self):
        daten = modell()
        daten["services"]["sftp"]["image"] = "archiv:sftp-latest"

        self.assertIn("IMAGE_DIGEST", {b["code"] for b in pruefung.pruefe_compose(daten)})
        self.assertIn("deploy/infomaniak/sftp/Dockerfile", pruefung.DOCKERFILES)

    def test_werkzeugdienst_nutzt_nur_dediziertes_internes_netz_und_freigegebenes_image(self):
        daten = modell()
        self.assertEqual([], pruefung.pruefe_compose(daten))
        daten["services"]["werkzeuge"]["networks"] = {"werkzeuge": {}, "intern": {}}
        self.assertIn("DIENST_NETZ", {b["code"] for b in pruefung.pruefe_compose(daten)})
        daten = modell()
        daten["services"]["werkzeuge"]["image"] = "archiv-werkzeuge:current"
        self.assertIn("IMAGE_DIGEST", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_werkzeuge_image_referenz_ist_gebunden(self):
        daten = modell()
        daten["services"]["werkzeuge"]["image"] = pruefung.WERKZEUGE_IMAGE_REFERENZ
        self.assertNotIn("IMAGE_DIGEST", {b["code"] for b in pruefung.pruefe_compose(daten)})
        daten["services"]["werkzeuge"]["image"] = "${ARCHIV_WERKZEUGE_IMAGE:-fremd:current}"
        self.assertIn("IMAGE_DIGEST", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_api_netzkonfiguration_wird_geprueft(self):
        daten = modell()
        daten["services"]["api"]["environment"]["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = (
            "${ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE:?Proxy-Netz muss gesetzt sein}"
        )
        self.assertNotIn("PROXY_NETZ", {b["code"] for b in pruefung.pruefe_compose(daten)})

        daten["services"]["api"]["environment"]["ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"] = "10.0.0.0/8"

        self.assertIn("PROXY_NETZ", {b["code"] for b in pruefung.pruefe_compose(daten)})

    def test_klartext_und_defaultwerte_werden_ohne_wert_gemeldet(self):
        daten = modell()
        daten["services"]["kc"]["environment"] = {
            "SYNTHETIC_PASSWORD": "probe-klartext",
            "SYNTHETIC_SECRET": "${SYNTHETIC_SECRET:-probe-default}",
            "SYNTHETIC_TOKEN": "${SYNTHETIC_TOKEN}",
            "SYNTHETIC_PASSWORD_FILE": "/run/secrets/probe",
        }
        befunde = pruefung.pruefe_compose(daten)
        self.assertEqual(2, sum(b["code"] == "KLARTEXT" for b in befunde))
        self.assertNotIn("probe-klartext", json.dumps(befunde))
        self.assertNotIn("probe-default", json.dumps(befunde))

    def test_vorlage_meldet_literal_aber_keine_datei_oder_variable(self):
        text = ("PASSWORD='synthetisch'\n"
                "SECRET=${SECRET:-/run/secrets/probe}\n"
                "SECRETS=${SECRETS:-/run/secrets}\n"
                "TOKEN=$(lesen token)\n"
                "# PASSWORD=kommentar\n")
        befunde = pruefung.pruefe_vorlage(text, "vorlage.sh")
        self.assertEqual(["KLARTEXT_VORLAGE"], [b["code"] for b in befunde])
        self.assertNotIn("synthetisch", json.dumps(befunde))

    def test_basisimage_und_stage(self):
        digest = "example.invalid/basis@sha256:" + "b" * 64
        self.assertEqual([], pruefung.pruefe_dockerfile(f"FROM {digest} AS build\nFROM build\n", "Dockerfile"))
        befunde = pruefung.pruefe_dockerfile("FROM example.invalid/basis:latest\n", "Dockerfile")
        self.assertEqual(["BASIS_DIGEST"], [b["code"] for b in befunde])
        self.assertEqual("FROM_FEHLT", pruefung.pruefe_dockerfile("# leer", "Dockerfile")[0]["code"])

    def test_separate_befunde_und_ausgangsmodell_unveraendert(self):
        daten = modell()
        vorher = copy.deepcopy(daten)
        daten["services"]["api"]["image"] = "api:latest"
        daten["services"]["db"]["image"] = "db:latest"
        befunde = pruefung.pruefe_compose(daten)
        self.assertEqual(["services.api", "services.db"], [b["ort"] for b in befunde])
        self.assertEqual("api:latest", daten["services"]["api"]["image"])
        self.assertEqual(vorher["networks"], daten["networks"])

    def test_fehler_beim_compose_aufruf_ist_nicht_erfolg(self):
        ausgabe = io.StringIO()
        with patch.object(pruefung.subprocess, "run", side_effect=FileNotFoundError("docker fehlt")), \
                patch.object(pruefung.sys, "argv", ["pruefung"]), contextlib.redirect_stderr(ausgabe):
            self.assertEqual(2, pruefung.main())
        self.assertIn("docker fehlt", ausgabe.getvalue())

    def test_json_ausgabe_und_exitcode_bei_befund(self):
        daten = modell()
        daten["services"]["db"]["image"] = "example.invalid/db:latest"
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            dockerfile = root / "Dockerfile"
            dockerfile.write_text("FROM example.invalid/basis@sha256:" + "a" * 64 + "\n")
            vorlage = root / "deploy/infomaniak/keycloak/test-vorlage.sh"
            vorlage.parent.mkdir(parents=True)
            vorlage.write_text("PASSWORD=${PASSWORD}\n")
            ausgabe = io.StringIO()
            antwort = pruefung.subprocess.CompletedProcess([], 0, stdout=json.dumps(daten))
            with patch.object(pruefung, "REPO", root), patch.object(pruefung, "DOCKERFILES", ("Dockerfile",)), \
                    patch.object(pruefung.subprocess, "run", return_value=antwort), \
                    patch.object(pruefung.sys, "argv", ["pruefung", "--json"]), contextlib.redirect_stdout(ausgabe):
                self.assertEqual(1, pruefung.main())
            ergebnis = json.loads(ausgabe.getvalue())
            self.assertEqual(["befunde"], list(ergebnis))
            self.assertEqual({"code", "ort", "meldung"}, set(ergebnis["befunde"][0]))
            self.assertEqual("IMAGE_DIGEST", ergebnis["befunde"][0]["code"])

    def test_probe_nur_restore_am_ausgang(self):
        self.assertEqual([], pruefung.pruefe_probe(probemodell()))
        aenderungen = (
            ("PROBE_RESTORE_FEHLT", lambda d: d["services"].pop("restore")),
            ("PROBE_NETZ_INTERN", lambda d: d["networks"]["intern"].update(internal=False)),
            ("PROBE_NETZ_EXTERN", lambda d: d["networks"]["ausgang"].update(external=True)),
            ("PROBE_NETZ_EXTERN", lambda d: d["networks"].update(fremd={"external": True})),
            ("PROBE_NETZ_AUSGANG", lambda d: d["networks"].update(weiter={})),
            ("PROBE_NETZ_ZUGRIFF", lambda d: d["services"]["api"]["networks"].update(ausgang={})),
            ("PROBE_NETZ_ZUGRIFF", lambda d: d["services"]["restore"]["networks"].pop("ausgang")),
            ("PROBE_DIENST_NETZ", lambda d: d["services"]["db"].update(networks={"fremd": {}})),
            ("PROBE_DIENST_NETZ", lambda d: d["services"]["db"].update(network_mode="host")),
            ("PROBE_DIENST_NETZ", lambda d: (d["networks"].update(zusaetzlich={"internal": True}),
                                            d["services"]["db"]["networks"].update(zusaetzlich={}))),
            ("PROBE_PORTS", lambda d: d["services"]["restore"].update(ports=["synthetisch"])),
            ("PROBE_LABELS", lambda d: d["services"]["kc"].update(labels={"traefik.enable": "true"})),
            ("PROBE_RESTORE_SECRETS", lambda d: d["services"]["restore"]["secrets"].append(
                {"source": "archiv_data_key"})),
            ("PROBE_RESTORE_SECRETS", lambda d: d["services"]["restore"]["secrets"].pop()),
            ("PROBE_S3_SECRETS", lambda d: d["services"]["api"].update(secrets=["s3_probe_zugang_id"])),
            ("PROBE_S3_SECRETS", lambda d: d["services"]["api"].update(
                secrets=[{"source": "anderes", "target": "/run/secrets/s3_app_zugang_geheimnis"}])),
            ("PROBE_MIGRATION_SECRETS", lambda d: d["services"]["api"]["secrets"].remove(
                {"source": "archiv_db_owner"})),
        )
        for code, aendern in aenderungen:
            with self.subTest(code=code):
                daten = probemodell()
                aendern(daten)
                self.assertIn(code, {b["code"] for b in pruefung.pruefe_probe(daten)})

    def test_probe_restore_quellstufe_ist_verpflichtend_und_stufe_b(self):
        for umgebung in ({}, {"ARCHIV_RESTORE_QUELLSTUFE": "A"},
                         {"ARCHIV_RESTORE_QUELLSTUFE": "ungueltig"}):
            with self.subTest(umgebung=umgebung):
                daten = probemodell()
                daten["services"]["restore"]["environment"] = umgebung
                self.assertIn(
                    "PROBE_RESTORE_QUELLSTUFE",
                    {befund["code"] for befund in pruefung.pruefe_probe(daten)},
                )

    def test_probe_migrationspflicht_beschraenkt_sich_auf_eigentuemer(self):
        daten = probemodell()
        self.assertEqual([], pruefung.pruefe_probe(daten))

        ohne_eigentuemer = copy.deepcopy(daten)
        ohne_eigentuemer["services"]["api"]["secrets"] = []
        self.assertIn(
            "PROBE_MIGRATION_SECRETS",
            {befund["code"] for befund in pruefung.pruefe_probe(ohne_eigentuemer)},
        )

        ohne_explizite_praezisierung = copy.deepcopy(daten)
        del ohne_explizite_praezisierung["services"]["api"]["environment"][
            "ARCHIV_SECRETS_PFLICHT_MIGRATION"
        ]
        self.assertIn(
            "PROBE_MIGRATION_SECRETS",
            {befund["code"] for befund in pruefung.pruefe_probe(ohne_explizite_praezisierung)},
        )

    def test_probe_tokenrolle_braucht_token_pepper(self):
        daten = probemodell()
        daten["services"]["api"]["secrets"].remove({"source": "archiv_api_token_pepper"})
        self.assertIn(
            "PROBE_TOKEN_SECRET",
            {befund["code"] for befund in pruefung.pruefe_probe(daten)},
        )

    def test_lokale_restore_skripte_erzeugen_namenssperre_salz(self):
        repo = pruefung.REPO
        restore = (repo / "deploy/backup/restore-uebung-lokal.sh").read_text(encoding="utf-8")
        probe = (repo / "tools/probe-lokal.sh").read_text(encoding="utf-8")
        override = (repo / "tools/probe-lokal.override.yml").read_text(encoding="utf-8")

        self.assertIn('openssl rand -base64 32 > "$temp/secrets/namenssperre_salz"', restore)
        self.assertIn('openssl rand -base64 32 > "$fixture_root/secrets/namenssperre_salz"', probe)
        self.assertIn(
            "file: ${ARCHIV_PROBE_LOCAL_ROOT:?}/secrets/namenssperre_salz",
            override,
        )

    def test_lokale_compose_secrets_werden_von_den_skripten_erzeugt(self):
        repo = pruefung.REPO

        def dateien_im_secretblock(datei):
            inhalt = (repo / datei).read_text(encoding="utf-8")
            block = re.search(r"(?ms)^secrets:\s*\n((?:^[ \t].*\n|^\s*$)*)", inhalt)
            self.assertIsNotNone(block, datei)
            return set(re.findall(r"(?m)^\s+file: .*?/secrets/([A-Za-z0-9_]+)\s*$", block.group(1)))

        def erzeugte_dateien(skript, wurzel):
            dateien = set()
            for schleife in re.findall(r"(?m)^for \w+ in ([^;\n]+); do$", skript):
                dateien.update(schleife.split())
            dateien.update(re.findall(rf"\${wurzel}/secrets/([A-Za-z0-9_]+)", skript))
            for namensliste in re.findall(r"for name in \(([^)]*)\):", skript):
                dateien.update(f"{name}_scram" for name in re.findall(r'"([^"]+)"', namensliste))
            return dateien

        restore = (repo / "deploy/backup/restore-uebung-lokal.sh").read_text(encoding="utf-8")
        probe = (repo / "tools/probe-lokal.sh").read_text(encoding="utf-8")
        restore_dateien = erzeugte_dateien(restore, "temp")
        probe_dateien = restore_dateien | erzeugte_dateien(probe, "fixture_root")

        self.assertEqual(
            set(),
            dateien_im_secretblock("deploy/backup/test/restore-compose.yml") - restore_dateien,
        )
        self.assertEqual(
            set(),
            dateien_im_secretblock("tools/probe-lokal.override.yml") - probe_dateien,
        )

    def test_probe_jvm_readiness_braucht_schonfrist(self):
        for name in ("api", "kc", "restore"):
            for start_period, erwartet in (
                ("5m", set()),
                ("120s", {"PROBE_JVM_START_PERIOD"}),
                ("4m59s", {"PROBE_JVM_START_PERIOD"}),
                (None, {"PROBE_JVM_START_PERIOD"}),
            ):
                with self.subTest(name=name, start_period=start_period):
                    daten = probemodell()
                    daten["services"][name].update(
                        healthcheck={"test": ["CMD", "true"], "start_period": start_period})
                    codes = {b["code"] for b in pruefung.pruefe_probe(daten)}
                    self.assertEqual(erwartet, codes)

    def test_restore_index_healthcheck_ist_keine_jvm_readiness(self):
        daten = probemodell()
        daten["services"]["restore"]["healthcheck"] = {
            "test": ["CMD-SHELL", "test -r /run/restore/s3/index"], "start_period": "5s"}
        self.assertEqual([], pruefung.pruefe_probe(daten))
        daten["services"]["restore"]["healthcheck"]["test"] = ["CMD", "true"]
        self.assertIn("PROBE_JVM_START_PERIOD", {b["code"] for b in pruefung.pruefe_probe(daten)})

    def test_restore_kommando_ohne_tokenpepper_mit_deaktiviertem_token(self):
        daten = probemodell()
        daten["services"]["restore"]["environment"].update(
            ARCHIV_ROLLE="kommando",
            ARCHIV_KOMMANDO_API_TOKEN_AKTIV="false",
        )

        self.assertNotIn("PROBE_TOKEN_SECRET", {b["code"] for b in pruefung.pruefe_probe(daten)})

    def test_probe_compose_jvm_schonfrist_und_gegenprobe(self):
        antwort = subprocess.run(
            ["docker", "compose", "-f", str(pruefung.REPO / "deploy/probe/compose.yml"), "config",
             "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
            check=True, capture_output=True, text=True,
        )
        daten = json.loads(antwort.stdout)
        self.assertEqual([], pruefung.pruefe_probe(daten))
        for name in ("api", "kc"):
            with self.subTest(gegenprobe=name):
                healthcheck = daten["services"][name]["healthcheck"]
                self.assertGreaterEqual(pruefung.dauer_sekunden(healthcheck.get("start_period")), 300)
                fehlerhaft = copy.deepcopy(daten)
                fehlerhaft["services"][name]["healthcheck"]["start_period"] = "120s"
                self.assertIn(
                    ("PROBE_JVM_START_PERIOD", f"services.{name}.healthcheck.start_period"),
                    {(b["code"], b["ort"]) for b in pruefung.pruefe_probe(fehlerhaft)},
                )

    def test_probe_compose_budget_je_gleichzeitiger_phase(self):
        antwort = subprocess.run(
            ["docker", "compose", "-f", str(pruefung.REPO / "deploy/probe/compose.yml"), "config",
             "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
            check=True, capture_output=True, text=True,
        )
        daten = json.loads(antwort.stdout)
        self.assertEqual("archiv-probe", daten["name"])
        self.assertNotIn("PROBE_BUDGET", {b["code"] for b in pruefung.pruefe_probe(daten)})

        for name, feld, wert in (("api", "mem_limit", "448m"), ("restore", "cpus", "0.3")):
            with self.subTest(dienst=name, feld=feld):
                fehlerhaft = copy.deepcopy(daten)
                fehlerhaft["services"][name][feld] = wert
                self.assertIn(
                    "PROBE_BUDGET",
                    {b["code"] for b in pruefung.pruefe_probe(fehlerhaft)},
                )
        erweitert = copy.deepcopy(daten)
        erweitert["services"]["weiterer-dienst"] = copy.deepcopy(daten["services"]["api"])
        self.assertIn(
            "PROBE_BUDGET_DIENSTE",
            {b["code"] for b in pruefung.pruefe_probe(erweitert)},
        )

    def test_probe_archiv_image_braucht_anonym_oder_beide_s3_secret_ziele(self):
        faelle = (
            ("archiv:current", {}, [], True),
            ("archiv:current", {"QUARKUS_S3_AWS_CREDENTIALS_TYPE": "static"}, [], True),
            ("archiv:current", ["QUARKUS_S3_AWS_CREDENTIALS_TYPE=anonymous"], [], False),
            ("archiv:current", {}, ["s3_app_zugang_id"], True),
            ("archiv:current", {}, ["s3_app_zugang_id", "s3_app_zugang_geheimnis"], False),
            ("archiv:current", {}, [
                {"source": "s3_probe_zugang_id", "target": "/run/secrets/s3_app_zugang_id"},
                {"source": "s3_probe_zugang_geheimnis", "target": "s3_app_zugang_geheimnis"},
            ], False),
            ("archiv:current", {}, [
                {"source": "s3_app_zugang_id", "target": "anderes"},
                "s3_app_zugang_geheimnis",
            ], True),
            ("archiv:current", {}, [
                {"source": "s3_app_zugang_id", "target": "/anderswo/s3_app_zugang_id"},
                "s3_app_zugang_geheimnis",
            ], True),
            ("archiv:db-current", {}, [], False),
            ("archiv:kc-current", {"JAVA_OPTS": "-Xmx128m -XX:MaxMetaspaceSize=128m"}, [], False),
            ("postgres:17", {}, [], False),
        )
        for image, umgebung, secrets, erwartet in faelle:
            with self.subTest(image=image, umgebung=umgebung, secrets=secrets):
                daten = probemodell()
                daten["services"]["restore"].update(image=image, environment=umgebung, secrets=secrets)
                befunde = pruefung.pruefe_probe(daten)
                self.assertEqual(erwartet, any(b["code"] == "PROBE_S3_CREDENTIALS" for b in befunde))

    def test_probe_compose_hat_gueltige_s3_credentials(self):
        antwort = subprocess.run(
            ["docker", "compose", "-f", str(pruefung.REPO / "deploy/probe/compose.yml"), "config",
             "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
            check=True, capture_output=True, text=True,
        )
        befunde = pruefung.pruefe_probe(json.loads(antwort.stdout))
        self.assertEqual([], [b for b in befunde if b["code"] == "PROBE_S3_CREDENTIALS"])

    def test_keycloak_braucht_heap_und_metaspace_grenzen(self):
        opts = "-Xmx128m -XX:MaxMetaspaceSize=128m"
        for dienst in (
            {"image": "archiv:kc-current", "environment": {}},
            {"image": "archiv:app", "command": ["/opt/keycloak/bin/kc.sh", "import"],
             "environment": {"JAVA_OPTS": "-Xmx128m"}},
            {"image": "archiv:kc-current",
             "environment": {"JAVA_OPTS": "-Xmx128m -XX:MaxMetaspaceSize=unbegrenzt"}},
            {"image": "archiv:app", "command": ["/opt/keycloak/bin/kc.sh", "import"],
             "environment": {"JAVA_OPTS": "-Xmx128m -XX:MaxMetaspaceSize=112m"}},
        ):
            with self.subTest(dienst=dienst):
                befunde = pruefung.pruefe_keycloak_java_opts({"services": {"keycloak": dienst}})
                self.assertEqual(["KEYCLOAK_JAVA_OPTS"], [b["code"] for b in befunde])
                self.assertIn("128 MiB", befunde[0]["meldung"])
        self.assertEqual([], pruefung.pruefe_keycloak_java_opts({
            "services": {"keycloak": {"image": "archiv:kc-current",
                                      "environment": {"JAVA_OPTS": opts}}}
        }))

    def test_keycloak_speicheroptionen_in_beiden_compose_dateien(self):
        for datei in ("deploy/probe/compose.yml", "deploy/infomaniak/compose.yml"):
            with self.subTest(datei=datei):
                antwort = subprocess.run(
                    ["docker", "compose", "-f", str(pruefung.REPO / datei), "config",
                     "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
                    check=True, capture_output=True, text=True,
                )
                compose = json.loads(antwort.stdout)
                self.assertEqual([], pruefung.pruefe_keycloak_java_opts(compose))

    def test_isolierte_stacks_aktivieren_migration_vor_der_readiness(self):
        erwartete_dienste = {
            "deploy/backup/test/restore-compose.yml": ("api", "api_restore"),
            "deploy/probe/compose.yml": ("api",),
        }
        for datei, namen in erwartete_dienste.items():
            with self.subTest(datei=datei):
                antwort = subprocess.run(
                    ["docker", "compose", "-f", str(pruefung.REPO / datei), "config",
                     "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
                    check=True, capture_output=True, text=True,
                )
                dienste = json.loads(antwort.stdout)["services"]
                for name in namen:
                    umgebung = dienste[name].get("environment", {})
                    self.assertEqual("false", umgebung.get("ARCHIV_DB_MIGRATION_SEPARAT"), name)
                    geheimnisse = {
                        eintrag.get("source") if isinstance(eintrag, dict) else eintrag
                        for eintrag in dienste[name].get("secrets", [])
                    }
                    self.assertIn("archiv_db_owner", geheimnisse, name)
                    if datei == "deploy/probe/compose.yml":
                        self.assertNotIn("namenssperre_salz", geheimnisse, name)
                        self.assertEqual(
                            "archiv_db_owner",
                            umgebung.get("ARCHIV_SECRETS_PFLICHT_MIGRATION"),
                            name,
                        )
                    else:
                        self.assertIn("namenssperre_salz", geheimnisse, name)

        antwort = subprocess.run(
            ["docker", "compose", "-f", str(pruefung.REPO / "deploy/last/compose.yml"), "config",
             "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
            check=True, capture_output=True, text=True,
        )
        dienste = json.loads(antwort.stdout)["services"]
        api = dienste["api"]
        migration = dienste["migration"]
        self.assertEqual("true", api["environment"]["ARCHIV_DB_MIGRATION_SEPARAT"])
        self.assertEqual("service_completed_successfully", api["depends_on"]["migration"]["condition"])
        self.assertEqual("migration", migration["environment"]["ARCHIV_ROLLE"])
        self.assertEqual(api["image"], migration["image"])
        self.assertEqual(["datenbank", "migrieren"], migration["command"][-2:])
        self.assertIn("/q/health/ready", " ".join(api["healthcheck"]["test"]))
        api_secrets = {s["source"] if isinstance(s, dict) else s for s in api["secrets"]}
        migration_secrets = {s["source"] if isinstance(s, dict) else s for s in migration["secrets"]}
        self.assertNotIn("archiv_db_owner", api_secrets)
        self.assertTrue({"archiv_db_app", "archiv_db_owner", "namenssperre_salz"} <= migration_secrets)

    def test_jeder_archiv_prozess_hat_proxy_netze_konfiguriert(self):
        erwartete_dienste = {
            "deploy/infomaniak/compose.yml": ("migration", "api"),
            "deploy/last/compose.yml": ("migration", "api"),
            "deploy/probe/compose.yml": ("api", "restore", "restore-vorbereitung", "restore-auth"),
            "deploy/backup/test/restore-compose.yml": (
                "api", "api_restore", "restore_auth", "restore_vorbereitung", "restore",
            ),
        }
        for datei, namen in erwartete_dienste.items():
            with self.subTest(datei=datei):
                antwort = subprocess.run(
                    ["docker", "compose", "-f", str(pruefung.REPO / datei), "config",
                     "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
                    check=True, capture_output=True, text=True,
                )
                dienste = json.loads(antwort.stdout)["services"]
                for name in namen:
                    with self.subTest(dienst=name):
                        netze = dienste[name].get("environment", {}).get(
                            "ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE"
                        )
                        self.assertTrue(netze, name)

    def test_probe_modus_prueft_probe_statt_produktionsvorlage(self):
        antwort = pruefung.subprocess.CompletedProcess([], 0, stdout=json.dumps(probemodell()))
        with patch.object(pruefung.subprocess, "run", return_value=antwort) as aufruf, \
                patch.object(pruefung.sys, "argv", ["pruefung", "--probe"]), \
                contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(0, pruefung.main())
        self.assertIn("deploy/probe/compose.yml", " ".join(aufruf.call_args.args[0]))


def load_tests(loader, tests, pattern):
    # Der bestehende CI-Compose-Testlauf nimmt so die Wechselwerkzeug-Attrappen ohne Workflow-Änderung auf.
    from tools.wechsel.test_wechsel import WechselWerkzeugeTest

    tests.addTests(loader.loadTestsFromTestCase(WechselWerkzeugeTest))
    return tests


if __name__ == "__main__":
    unittest.main()
