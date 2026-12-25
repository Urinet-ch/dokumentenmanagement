#!/usr/bin/env python3
"""Statische Prüfung der Deploy-Vorlagen; startet keine Dienste."""

import argparse
import ipaddress
import json
import re
import subprocess
import sys
from decimal import Decimal, InvalidOperation
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DIGEST = re.compile(r".+@sha256:[0-9a-f]{64}$")
GEHEIMNIS = re.compile(r"(?i)(password|passwort|secret|token|access.key|private.key)")
ZUWEISUNG = re.compile(r"^\s*(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)=(.*)$")
DOCKERFILES = (
    "backend/src/main/docker/Dockerfile.jvm",
    "deploy/infomaniak/db/Dockerfile",
    "deploy/infomaniak/keycloak/Dockerfile",
    "deploy/infomaniak/sftp/Dockerfile",
)
EIGENE_IMAGES = {
    "api": "archiv:current",
    "migration": "archiv:current",
    "db": "archiv:db-current",
    "kc": "archiv:kc-current",
    "sftp": "archiv:sftp-current",
    "werkzeuge": "archiv:werkzeuge-current",
}
WERKZEUGE_IMAGE_REFERENZ = "${ARCHIV_WERKZEUGE_IMAGE:-archiv:werkzeuge-current}"
PROXY_NETZ_REFERENZ = "${ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE:?Proxy-Netz muss gesetzt sein}"
# SR-B16-03, Stand Infra-Policy 24.12.2026 (Urinet-ch/infomaniak-vps, ARCHIV_TRAEFIK_IP/ARCHIV_ADRESSEN):
# Traefik hat in web-archiv fest .2, die Dienste des Archivs die folgenden Adressen.
TRAEFIK_ARCHIV_IP = "172.31.254.2"
WEB_ARCHIV_ADRESSEN = {"api": "172.31.254.11", "kc": "172.31.254.12", "sftp": "172.31.254.13"}
PROBE_BUDGET_MIB = 2048
PROBE_BUDGET_CPUS = Decimal("0.6")
# Stand Infra-Policy, 13.12.2026: Urinet-ch/infomaniak-vps, bin/compose-policy.py (SERVICE_KEYS).
POLICY_SERVICE_KEYS = frozenset({
    "image", "restart", "env_file", "environment", "networks", "healthcheck", "labels",
    "volumes", "secrets", "read_only", "tmpfs", "cap_drop", "security_opt", "user",
    "mem_limit", "cpus", "command", "entrypoint", "depends_on", "init",
    "stop_grace_period", "working_dir", "pids_limit",
})
PROBE_PHASEN = (
    ("db", "restore-db"),
    ("db", "realm-import"),
    ("db", "kc", "api", "restore-auth"),
    ("db", "kc", "api", "restore-vorbereitung"),
    ("db", "kc", "api", "restore"),
)
PROBE_DIENSTE = set().union(*map(set, PROBE_PHASEN))


def positiv(wert):
    try:
        zahl = Decimal(str(wert))
        return zahl.is_finite() and zahl > 0
    except InvalidOperation:
        return False


def limit(wert):
    treffer = re.fullmatch(r"(\d+(?:\.\d+)?)(?:[kmg](?:b)?)?", str(wert), re.IGNORECASE)
    return bool(treffer and positiv(treffer.group(1)))


def proxy_netze_begrenzt(wert):
    if not isinstance(wert, str) or not wert.strip():
        return False
    try:
        netze = [ipaddress.ip_network(netz.strip(), strict=True) for netz in wert.split(",")]
    except ValueError:
        return False
    return bool(netze) and all(
        (netz.version == 4 and netz.prefixlen >= 24) or (netz.version == 6 and netz.prefixlen >= 64)
        for netz in netze
    )


def speicher_bytes(wert):
    treffer = re.fullmatch(r"(\d+(?:\.\d+)?)([kmg]?)b?", str(wert), re.IGNORECASE)
    if not treffer:
        return None
    potenz = {"": 0, "k": 1, "m": 2, "g": 3}[treffer.group(2).lower()]
    return Decimal(treffer.group(1)) * 1024**potenz


def pruefe_keycloak_java_opts(compose):
    befunde = []
    for name, dienst in sorted((compose.get("services") or {}).items()):
        umgebung = dienst.get("environment") or {}
        if isinstance(umgebung, list):
            umgebung = dict(e.split("=", 1) if "=" in e else (e, "") for e in umgebung)
        aufruf = json.dumps([dienst.get("entrypoint"), dienst.get("command")], ensure_ascii=False)
        image = str(dienst.get("image", ""))
        if not (image.startswith("archiv:kc-") or re.search(r"\bkc\.sh\b", aufruf)):
            continue
        opts = str(umgebung.get("JAVA_OPTS", ""))
        heap = re.search(r"(?:^|\s)-Xmx(\d+)([kKmMgG]?)(?=\s|$)", opts)
        metaspace = re.search(r"(?:^|\s)-XX:MaxMetaspaceSize=(\d+)([kKmMgG]?)(?=\s|$)", opts)
        if heap is None or metaspace is None or java_speicher_bytes(metaspace) < 128 * 1024**2:
            befunde.append({
                "code": "KEYCLOAK_JAVA_OPTS",
                "ort": f"services.{name}.environment.JAVA_OPTS",
                "meldung": "Keycloak benötigt begrenzten Heap und mindestens 128 MiB Metaspace.",
            })
    return befunde


def java_speicher_bytes(treffer):
    einheit = (treffer.group(2) or "").lower()
    potenz = {"": 0, "k": 1, "m": 2, "g": 3}[einheit]
    return int(treffer.group(1)) * 1024**potenz


def dauer(wert):
    text = str(wert)
    if not re.fullmatch(r"(?:\d+(?:\.\d+)?(?:ns|us|µs|ms|s|m|h))+", text):
        return False
    return any(positiv(zahl) for zahl in re.findall(r"(\d+(?:\.\d+)?)(?:ns|us|µs|ms|s|m|h)", text))


def dauer_sekunden(wert):
    text = str(wert)
    if not dauer(text):
        return Decimal(0)
    faktoren = {"ns": "0.000000001", "us": "0.000001", "µs": "0.000001", "ms": "0.001",
                "s": "1", "m": "60", "h": "3600"}
    return sum(Decimal(zahl) * Decimal(faktoren[einheit])
               for zahl, einheit in re.findall(r"(\d+(?:\.\d+)?)(ns|us|µs|ms|s|m|h)", text))


def wert_ist_referenz(wert):
    if wert is None:
        return True
    wert = str(wert).strip().strip("\"'")
    if not wert or wert == "/run/secrets" or wert.startswith("/run/secrets/"):
        return True
    if re.fullmatch(r"\$\{[A-Za-z_][A-Za-z0-9_]*:?\?.*}", wert):
        return True
    variable = re.fullmatch(r"\$\{[A-Za-z_][A-Za-z0-9_]*(?:(:-|-)(.*))?\}", wert)
    if variable:
        standard = variable.group(2)
        return standard is None or not standard or standard == "/run/secrets" or standard.startswith("/run/secrets/")
    return bool(re.fullmatch(r"\$[A-Za-z_][A-Za-z0-9_]*", wert) or wert.startswith("$("))


def pruefe_traefik_regeln(compose):
    befunde = []
    for name, dienst in sorted((compose.get("services") or {}).items()):
        labels = dienst.get("labels") or {}
        if isinstance(labels, list):
            labels = dict(e.split("=", 1) if "=" in e else (e, "") for e in labels)
        for label, wert in labels.items():
            if not re.fullmatch(r"traefik\.(?:http|tcp|udp)\.routers\.[^.]+\.rule", label):
                continue
            teile = re.findall(r'`[^`]*`|"(?:\\.|[^"\\])*"|\'', str(wert))
            if "'" in teile:
                befunde.append({
                    "code": "TRAEFIK_REGEL_ANFUEHRUNG",
                    "ort": f"services.{name}.labels.{label}",
                    "meldung": "Traefik-Regel enthält einfache Anführungszeichen ausserhalb eines Strings.",
                })
    return befunde


# Als Prozessgrenze erlaubt die Infra-Compose-Policy nur pids_limit (höchstens 64);
# ulimits und logging würden das Deploy an der Policy-Prüfung scheitern lassen. JVM-Dienste
# (api, kc, migration) bekommen kein Limit, solange die Thread-Spitze unter Scan-Last nicht gemessen ist.
PFLICHT_PROZESSGRENZE = ("db", "sftp", "werkzeuge")


def pruefe_policy_schluessel(compose):
    befunde = []
    for name, dienst in sorted((compose.get("services") or {}).items()):
        for schluessel in dienst:
            if schluessel not in POLICY_SERVICE_KEYS and not schluessel.startswith("x-"):
                befunde.append({
                    "code": "POLICY_SCHLUESSEL",
                    "ort": f"services.{name}.{schluessel}",
                    "meldung": f"Service-Schlüssel {schluessel} ist in der Infra-Compose-Policy nicht erlaubt.",
                })
    return befunde


def pruefe_laufzeitgrenzen(compose):
    befunde = []
    for name, dienst in sorted((compose.get("services") or {}).items()):
        ort = f"services.{name}"
        pids_limit = dienst.get("pids_limit")
        fehlt = pids_limit is None and name in PFLICHT_PROZESSGRENZE
        if fehlt or (pids_limit is not None
                     and (type(pids_limit) is not int or not 1 <= pids_limit <= 64)):
            befunde.append({
                "code": "PROZESSGRENZE",
                "ort": f"{ort}.pids_limit",
                "meldung": "pids_limit muss eine ganze Zahl zwischen 1 und 64 sein (Pflicht für db, sftp, werkzeuge).",
            })
    return befunde


def pruefe_compose(compose):
    befunde = (pruefe_keycloak_java_opts(compose) + pruefe_traefik_regeln(compose)
               + pruefe_policy_schluessel(compose) + pruefe_laufzeitgrenzen(compose)
               + pruefe_geo_ch_router(compose))

    def melde(code, ort, meldung):
        befunde.append({"code": code, "ort": ort, "meldung": meldung})

    dienste = compose.get("services", {})
    netze = compose.get("networks", {})
    for name in ("api", "db", "kc", "sftp"):
        if name not in dienste:
            melde("DIENST_FEHLT", name, "Erwarteter Dienst fehlt.")
    if not netze.get("intern", {}).get("internal"):
        melde("NETZ_INTERN", "networks.intern", "Internes Netz fehlt oder ist nicht isoliert.")
    if not netze.get("web-archiv", {}).get("external") or netze.get("web-archiv", {}).get("name") != "web-archiv":
        melde("NETZ_TRAEFIK", "networks.web-archiv", "Externes Netz web-archiv fehlt.")
    if any(netz.get("external") and netz.get("name") != "web-archiv" for netz in netze.values()):
        melde("NETZ_WEB", "networks", "Nur web-archiv darf extern sein.")

    for name, dienst in sorted(dienste.items()):
        ort = f"services.{name}"
        if name == "migration":
            secret_namen = {
                str(eintrag.get("source")) if isinstance(eintrag, dict) else str(eintrag)
                for eintrag in dienst.get("secrets", [])
            }
            befehl = dienst.get("command") or []
            if isinstance(befehl, str):
                befehl = [befehl]
            migration_secrets = {"archiv_db_app", "archiv_db_owner", "namenssperre_salz",
                                 "archiv_data_key", "archiv_data_key_vorher"}
            if (secret_namen != migration_secrets
                    or "-Darchiv.secrets.pflicht=archiv_db_app" not in befehl):
                melde("MIGRATION_SECRETS", f"{ort}.secrets",
                      "Migration und Kommando müssen auf ihre benötigten Secrets begrenzt sein.")
        health = dienst.get("healthcheck") or {}
        test = health.get("test") or []
        healthcheck_fehlt = (
            health.get("disable")
            or not test
            or test in (["NONE"], "NONE")
            or not dauer(health.get("interval"))
            or not dauer(health.get("timeout"))
            or not positiv(health.get("retries"))
        )
        if name != "migration" and healthcheck_fehlt:
            melde("HEALTHCHECK", ort, "Aktiver Healthcheck mit positiven Grenzen fehlt.")
        if not limit(dienst.get("mem_limit")) or not positiv(dienst.get("cpus")):
            melde("RESSOURCEN", ort, "Positives Speicher- und CPU-Limit erforderlich.")
        dienstnetze = set(dienst.get("networks") or [])
        if name == "werkzeuge":
            netz_gueltig = (
                dienstnetze == {"werkzeuge"}
                and bool((netze.get("werkzeuge") or {}).get("internal"))
                and not dienst.get("network_mode")
            )
        elif name == "sftp":
            netz_gueltig = dienstnetze == {"web-archiv"} and not dienst.get("network_mode")
        else:
            netz_gueltig = "intern" in dienstnetze and dienstnetze <= set(netze)
        if name == "migration":
            ausgang = netze.get("migration-ausgang") or {}
            netz_gueltig = (dienstnetze == {"intern", "migration-ausgang"}
                            and "migration-ausgang" in netze
                            and not ausgang.get("internal")
                            and not ausgang.get("external")
                            and not dienst.get("network_mode"))
        elif "migration-ausgang" in dienstnetze:
            netz_gueltig = False
        if not netz_gueltig:
            melde("DIENST_NETZ", ort, "Internes oder deklariertes Netz fehlt.")
        if ("web-archiv" in dienstnetze) != (name in {"api", "kc", "sftp"}) or "web" in dienstnetze:
            melde("WEB_ZUGRIFF", ort, "Nur API, Keycloak und SFTP müssen mit web-archiv verbunden sein.")
        if dienst.get("ports"):
            melde("PORTS", ort, "Direkt veröffentlichte Ports sind nicht vorgesehen.")
        image = str(dienst.get("image", ""))
        image_erlaubt = {EIGENE_IMAGES.get(name)}
        if name == "werkzeuge":
            image_erlaubt.add(WERKZEUGE_IMAGE_REFERENZ)
        if not DIGEST.fullmatch(image) and image not in image_erlaubt:
            melde("IMAGE_DIGEST", ort, "Dienstimage ist nicht mit SHA-256-Digest gepinnt.")
        umgebung = dienst.get("environment") or {}
        if isinstance(umgebung, list):
            umgebung = dict(e.split("=", 1) if "=" in e else (e, "") for e in umgebung)
        proxy_netze = umgebung.get("ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE")
        if name == "api" and proxy_netze != PROXY_NETZ_REFERENZ and not proxy_netze_begrenzt(proxy_netze):
            melde("PROXY_NETZ", f"{ort}.environment.ARCHIV_VERTRAUENSWUERDIGE_PROXY_NETZE",
                  "Vertrauensnetz fehlt oder ist zu weit gefasst.")
        if (name == "api"
                and umgebung.get("ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES") != f"{TRAEFIK_ARCHIV_IP}/32"):
            melde("ZUGANGSWEG_PROXY", f"{ort}.environment.ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES",
                  f"Merkmal nur von Traefik ({TRAEFIK_ARCHIV_IP}/32) annehmen.")
        if name in WEB_ARCHIV_ADRESSEN:
            web_archiv = (dienst.get("networks") or {}).get("web-archiv") if isinstance(
                dienst.get("networks"), dict) else None
            if (web_archiv or {}).get("ipv4_address") != WEB_ARCHIV_ADRESSEN[name]:
                melde("WEB_ARCHIV_ADRESSE", f"{ort}.networks.web-archiv",
                      f"Feste Adresse {WEB_ARCHIV_ADRESSEN[name]} fehlt oder weicht ab.")
        for schluessel, wert in umgebung.items():
            # Adresse, kein Geheimnis; der Wert ist oben (ZUGANGSWEG_PROXY) genau festgelegt.
            if schluessel == "ARCHIV_LESE_TOKEN_VERTRAUENSWUERDIGE_PROXIES" and wert == f"{TRAEFIK_ARCHIV_IP}/32":
                continue
            if GEHEIMNIS.search(schluessel) and not wert_ist_referenz(wert):
                melde("KLARTEXT", f"{ort}.environment.{schluessel}", "Möglicher Klartextwert.")

        dienstlabels = dienst.get("labels") or {}
        if isinstance(dienstlabels, list):
            dienstlabels = dict(e.split("=", 1) if "=" in e else (e, "") for e in dienstlabels)
        if name == "migration" and any(label.startswith("traefik.") for label in dienstlabels):
            melde("MIGRATION_TRAEFIK", ort, "Migration und Kommandos dürfen keine Traefik-Labels tragen.")
        if name in {"api", "kc", "sftp"} and dienstlabels.get("traefik.docker.network") != "web-archiv":
            melde("NETZ_TRAEFIK", ort, "Traefik muss web-archiv verwenden.")
        definiert = {
            treffer.group(1)
            for label in dienstlabels
            if (treffer := re.fullmatch(r"traefik\.http\.middlewares\.([^.]+)\..+", label))
        }
        for label, wert in dienstlabels.items():
            router = re.fullmatch(r"traefik\.http\.routers\.([^.]+)\.middlewares", label)
            if not router:
                continue
            for mittel in str(wert or "").split(","):
                mittel = mittel.strip()
                if not mittel:
                    continue
                teile = mittel.split("@")
                if (mittel != "geo-ch@file"
                        and (len(teile) > 2 or (len(teile) == 2 and teile[1] != "docker")
                             or teile[0] not in definiert)):
                    melde("MIDDLEWARE_FREMDER_DIENST", f"{ort}.routers.{router.group(1)}",
                          f"Middleware {mittel} ist nicht am Dienst des Routers definiert.")

    sftp = dienste.get("sftp", {})
    sftp_netze = set(sftp.get("networks") or [])
    if sftp_netze != {"web-archiv"}:
        melde("SFTP_NETZ", "services.sftp.networks",
              "SFTP darf nur am eigenen Traefik-Archiv-Netz hängen.")

    sftp_labels = sftp.get("labels") or {}
    if isinstance(sftp_labels, list):
        sftp_labels = dict(e.split("=", 1) if "=" in e else (e, "") for e in sftp_labels)
    tcp_labels = {
        "traefik.enable": "true",
        "traefik.tcp.routers.archiv-sftp.entrypoints": "sftp",
        "traefik.tcp.routers.archiv-sftp.rule": "HostSNI(`*`)",
        "traefik.tcp.routers.archiv-sftp.service": "archiv-sftp",
        "traefik.tcp.routers.archiv-sftp.middlewares": "archiv-sftp-allow",
        "traefik.tcp.services.archiv-sftp.loadbalancer.server.port": "2222",
    }
    cidr_label = "traefik.tcp.middlewares.archiv-sftp-allow.ipallowlist.sourcerange"
    if (any(sftp_labels.get(k) != v for k, v in tcp_labels.items())
            or not re.fullmatch(r"\$\{ARCHIV_SFTP_ALLOWED_CIDRS:\?[^}]+}", str(sftp_labels.get(cidr_label, "")))
            or {k for k in sftp_labels if k.startswith("traefik.tcp.")} !=
            {k for k in tcp_labels if k.startswith("traefik.tcp.")} | {cidr_label}):
        melde("SFTP_ROUTER", "services.sftp.labels", "SFTP-TCP-Router oder Pflicht-IP-Freigabe ist ungültig.")

    def mount(dienst, ziel):
        return [
            eintrag for eintrag in dienst.get("volumes", [])
            if isinstance(eintrag, dict) and eintrag.get("target") == ziel
        ]

    api_eingang = mount(dienste.get("api", {}), "/srv/eingang")
    sftp_eingang = mount(sftp, "/srv/eingang")
    if (len(api_eingang) != 1 or len(sftp_eingang) != 1
            or api_eingang[0].get("source") != sftp_eingang[0].get("source")):
        melde("SFTP_VOLUME", "services.sftp.volumes",
              "API und SFTP müssen dasselbe Volume unter /srv/eingang verwenden.")
    else:
        volumen = compose.get("volumes", {}).get(api_eingang[0]["source"], {})
        if volumen.get("name") != "archiv_eingang":
            melde("SFTP_VOLUME", "volumes.eingang", "Das gemeinsame Volume muss archiv_eingang heissen.")

    def secret_namen(dienst):
        return {
            str(eintrag.get("source")) if isinstance(eintrag, dict) else str(eintrag)
            for eintrag in dienst.get("secrets", [])
        }

    erwartete_secrets = {"archiv_sftp_hostkey", "archiv_sftp_schluessel"}
    if secret_namen(sftp) != erwartete_secrets:
        melde("SFTP_SECRETS", "services.sftp.secrets",
              "SFTP darf ausschliesslich Host-Schlüssel und autorisierte Scan-Schlüssel erhalten.")
    if secret_namen(dienste.get("api", {})) & erwartete_secrets:
        melde("SFTP_SECRETS", "services.api.secrets", "API darf keine SFTP-Schlüssel erhalten.")
    if not erwartete_secrets <= set(compose.get("secrets", {})):
        melde("SFTP_SECRETS", "secrets", "SFTP-Schlüsseldateien müssen als Compose-Secrets deklariert sein.")

    labels = dienste.get("api", {}).get("labels") or {}
    if isinstance(labels, list):
        labels = dict(e.split("=", 1) if "=" in e else (e, "") for e in labels)
    prefix = "traefik.http."
    for router, pfade, extra in (
        ("archiv-public", ("PathPrefix(`/public/`)",), set()),
        ("archiv-public-suche", ("Path(`/public/v1/suche`)", "Path(`/public/v1/suche/`)"),
         {"archiv-public-suche-drossel"}),
    ):
        regel = re.sub(r"\s+", "", str(labels.get(f"{prefix}routers.{router}.rule", "")))
        mittel = set(str(labels.get(f"{prefix}routers.{router}.middlewares", "")).replace(" ", "").split(","))
        if (any(pfad not in regel or "!" + pfad in regel for pfad in pfade)
                or not ({"geo-ch@file", "archiv-public-drossel"} | extra) <= mittel):
            melde("PUBLIC_ROUTER", router, "Pfadregel oder erforderliche Drosselung fehlt.")
    for mittel in ("archiv-public-drossel", "archiv-public-suche-drossel"):
        for feld in ("average", "burst"):
            if not positiv(labels.get(f"{prefix}middlewares.{mittel}.ratelimit.{feld}")):
                melde("RATELIMIT", mittel, f"Positiver Wert für {feld} fehlt.")
        if not dauer(labels.get(f"{prefix}middlewares.{mittel}.ratelimit.period")):
            melde("RATELIMIT", mittel, "Positive Dauer für period fehlt.")
    return befunde


def pruefe_geo_ch_router(compose, land_sperre_aus=False, anmeldung_nur_tailnet=False):
    befunde = []
    erwartete_router = {"archiv", "archiv-api", "archiv-public", "archiv-public-suche",
                        "archiv-health", "archiv-auth", "archiv-api-tailnet"}
    router = {}
    for dienst_name, dienst in (compose.get("services") or {}).items():
        labels = dienst.get("labels") or {}
        if isinstance(labels, list):
            labels = dict(e.split("=", 1) if "=" in e else (e, "") for e in labels)
        for label, wert in labels.items():
            treffer = re.fullmatch(r"traefik\.http\.routers\.([^.]+)\.(entrypoints|middlewares|rule)", label)
            if treffer:
                router.setdefault(treffer.group(1), {}).update(
                    service=dienst_name, **{treffer.group(2): str(wert or "")}
                )

    websecure = {name for name, labels in router.items() if labels.get("entrypoints") == "websecure"}
    if websecure != erwartete_router - {"archiv-api-tailnet"} or set(router) != erwartete_router:
        befunde.append({
            "code": "GEO_CH_ROUTER",
            "ort": "services",
            "meldung": "Die Archiv-Router entsprechen nicht der freigegebenen Routerliste.",
        })

    for name in sorted(erwartete_router & router.keys()):
        labels = router[name]
        mittel = [element.strip() for element in labels.get("middlewares", "").split(",") if element.strip()]
        ort = f"services.{labels['service']}.routers.{name}.middlewares"
        if name == "archiv-api-tailnet":
            if labels.get("entrypoints") != "tailnet" or "geo-ch@file" in mittel:
                befunde.append({
                    "code": "GEO_CH_ROUTER",
                    "ort": ort,
                    "meldung": "Der Tailnet-Router darf keine Länder-Sperre führen.",
                })
        elif name == "archiv-health":
            regel = re.sub(r"\s+", "", labels.get("rule", ""))
            pfade = re.findall(r"(?:Path|PathPrefix)\(`[^`]*`\)", regel)
            if (labels.get("entrypoints") != "websecure" or "geo-ch@file" in mittel
                    or not re.search(r"Path\(`/q/health/live`\)", regel)
                    or "PathPrefix(" in regel or len(pfade) != 1):
                befunde.append({
                    "code": "GEO_CH_ROUTER",
                    "ort": ort,
                    "meldung": "Der Liveness-Router muss auf den Live-Pfad begrenzt und von geo-ch@file ausgenommen sein.",
                })
        elif name == "archiv-auth" and anmeldung_nur_tailnet:
            if (labels.get("entrypoints") != "websecure" or not mittel
                    or mittel[0] != "archiv-auth-tailnet-quelle"
                    or "geo-ch@file" in mittel or mittel.count("archiv-auth-tailnet-quelle") != 1):
                befunde.append({
                    "code": "GEO_CH_ROUTER",
                    "ort": ort,
                    "meldung": "Die Anmeldevariante muss mit der Tailnet-Quellsperre beginnen.",
                })
        elif land_sperre_aus:
            erwartete_mittel = {
                "archiv": ["archiv-sts", "archiv-api-oeffentlich", "archiv-drossel"],
                "archiv-api": [
                    "archiv-sts", "archiv-api-oeffentlich", "archiv-drossel", "archiv-api-gleichzeitig",
                ],
                "archiv-public": [
                    "archiv-sts", "archiv-api-oeffentlich", "archiv-public-drossel",
                    "archiv-public-gleichzeitig",
                ],
                "archiv-public-suche": [
                    "archiv-sts", "archiv-api-oeffentlich", "archiv-public-suche-drossel",
                    "archiv-public-drossel", "archiv-public-gleichzeitig",
                ],
                "archiv-auth": ["archiv-auth-sts", "archiv-auth-drossel"],
            }
            if (labels.get("entrypoints") != "websecure" or not mittel
                    or mittel != erwartete_mittel.get(name)):
                befunde.append({
                    "code": "GEO_CH_ROUTER",
                    "ort": ort,
                    "meldung": "Die Notfallvariante muss alle Länder-Sperren der öffentlichen Router auslassen.",
                })
        elif (labels.get("entrypoints") != "websecure" or not mittel
              or mittel[0] != "geo-ch@file" or mittel.count("geo-ch@file") != 1):
            befunde.append({
                "code": "GEO_CH_ROUTER",
                "ort": ort,
                "meldung": "Jeder öffentliche Archiv-Router muss geo-ch@file genau einmal zuerst führen.",
            })

    if anmeldung_nur_tailnet:
        kc_labels = (compose.get("services", {}).get("kc", {}).get("labels") or {})
        if isinstance(kc_labels, list):
            kc_labels = dict(e.split("=", 1) if "=" in e else (e, "") for e in kc_labels)
        if kc_labels.get("traefik.http.middlewares.archiv-auth-tailnet-quelle.ipallowlist.sourcerange") != (
                "${ARCHIV_TAILNET_BEREICHE:?ARCHIV_TAILNET_BEREICHE fehlt}"):
            befunde.append({
                "code": "GEO_CH_ROUTER",
                "ort": "services.kc.middlewares.archiv-auth-tailnet-quelle",
                "meldung": "Die Anmeldevariante muss die freigegebene Deploy-Konfiguration verwenden.",
            })

    return befunde


def pruefe_probe(compose):
    befunde = (pruefe_keycloak_java_opts(compose) + pruefe_traefik_regeln(compose)
               + pruefe_policy_schluessel(compose))
    restore_secrets = {
        "archiv_db_app", "s3_probe_zugang_id", "s3_probe_zugang_geheimnis",
    }
    s3_secrets = {"s3_app_zugang_id", "s3_app_zugang_geheimnis",
                  "s3_probe_zugang_id", "s3_probe_zugang_geheimnis"}

    def melde(code, ort, meldung):
        befunde.append({"code": code, "ort": ort, "meldung": meldung})

    dienste = compose.get("services") or {}
    netze = compose.get("networks") or {}
    if "restore" not in dienste:
        melde("PROBE_RESTORE_FEHLT", "services.restore", "Restore-Dienst fehlt.")
    if not (netze.get("intern") or {}).get("internal"):
        melde("PROBE_NETZ_INTERN", "networks.intern", "Internes Netz fehlt oder ist nicht isoliert.")

    ausgang = set()
    for name, netz in netze.items():
        netz = netz or {}
        if netz.get("external"):
            melde("PROBE_NETZ_EXTERN", f"networks.{name}", "Externe Netze sind nicht erlaubt.")
        if not netz.get("internal"):
            ausgang.add(name)
    if len(ausgang) != 1:
        melde("PROBE_NETZ_AUSGANG", "networks", "Genau ein nicht internes Netz ist erforderlich.")

    for name, dienst in sorted(dienste.items()):
        ort = f"services.{name}"
        dienstnetze = set(dienst.get("networks") or [])
        if ("intern" not in dienstnetze or not dienstnetze <= set(netze)
                or dienst.get("network_mode") or dienstnetze - {"intern"} - ausgang):
            melde("PROBE_DIENST_NETZ", ort, "Nur das interne und gegebenenfalls das Ausgangsnetz sind erlaubt.")
        if dienstnetze & ausgang != (ausgang if name == "restore" else set()):
            melde("PROBE_NETZ_ZUGRIFF", ort, "Nur restore muss das Netz nach aussen nutzen.")
        if dienst.get("ports"):
            melde("PROBE_PORTS", ort, "Veröffentlichte Ports sind nicht erlaubt.")
        if dienst.get("labels"):
            melde("PROBE_LABELS", ort, "Labels sind nicht erlaubt.")
        secrets = dienst.get("secrets") or []
        quellen = {s.get("source") if isinstance(s, dict) else s for s in secrets}
        ziele = {Path(s.get("target", "")).name for s in secrets if isinstance(s, dict)}
        secret_pfade = {
            Path(s.get("target") or s.get("source", "")) if isinstance(s, dict) else Path(s)
            for s in secrets
        }
        secret_dateien = {pfad.name for pfad in secret_pfade if pfad.parent in (Path("."), Path("/run/secrets"))}
        image = str(dienst.get("image", ""))
        jvm = (name in {"api", "restore-auth", "restore", "kc", "realm-import"}
               or image == "archiv:current" or image.startswith("archiv:kc-"))
        health = dienst.get("healthcheck") or {}
        # Dieser restore-Check prüft nur den Index, nicht die Readiness der JVM.
        index_check = name == "restore" and health.get("test") == ["CMD-SHELL", "test -r /run/restore/s3/index"]
        if jvm and health and not index_check:
            if dauer_sekunden(health.get("start_period")) < 300:
                melde("PROBE_JVM_START_PERIOD", f"{ort}.healthcheck.start_period",
                      "JVM-Dienst mit Healthcheck benötigt mindestens 300 Sekunden Schonfrist.")
        umgebung = dienst.get("environment") or {}
        if isinstance(umgebung, list):
            umgebung = dict(e.split("=", 1) if "=" in e else (e, "") for e in umgebung)
        if name == "restore" and umgebung.get("ARCHIV_RESTORE_QUELLSTUFE") != "B":
            melde("PROBE_RESTORE_QUELLSTUFE", f"{ort}.environment.ARCHIV_RESTORE_QUELLSTUFE",
                  "Restore-Quellstufe muss in der Probe B sein.")
        if (umgebung.get("ARCHIV_DB_MIGRATION_SEPARAT") == "false"
                and "api" in str(umgebung.get("ARCHIV_ROLLE", "")).split(",")):
            if (umgebung.get("ARCHIV_SECRETS_PFLICHT_MIGRATION") != "archiv_db_owner"
                    or "archiv_db_owner" not in quellen):
                melde("PROBE_MIGRATION_SECRETS", f"{ort}.secrets",
                      "API mit eigener Migration benötigt nur das Eigentümer-Secret als Migrationspflicht.")
        rollen = set(str(umgebung.get("ARCHIV_ROLLE", "")).split(","))
        kommando_token_aktiv = str(umgebung.get("ARCHIV_KOMMANDO_API_TOKEN_AKTIV", "true")).lower() != "false"
        if (("api" in rollen or "kommando" in rollen and kommando_token_aktiv)
                and "archiv_api_token_pepper" not in quellen):
            melde("PROBE_TOKEN_SECRET", f"{ort}.secrets",
                  "Aktive API-Token-Rollen benötigen das API-Token-Pepper-Secret.")
        if (image.startswith("archiv:")
                and not image.startswith(("archiv:kc-", "archiv:db-"))
                and not {"s3_app_zugang_id", "s3_app_zugang_geheimnis"} <= secret_dateien
                and umgebung.get("QUARKUS_S3_AWS_CREDENTIALS_TYPE") != "anonymous"):
            melde("PROBE_S3_CREDENTIALS", f"{ort}.environment.QUARKUS_S3_AWS_CREDENTIALS_TYPE",
                  "Ohne beide S3-Secret-Dateien muss der Credentials-Typ anonymous sein.")
        if name == "restore" and quellen != restore_secrets:
            melde("PROBE_RESTORE_SECRETS", ort,
                  "Restore benötigt ausschliesslich Probe-S3- und Probe-DB-Secrets.")
        if name != "restore" and (quellen | ziele) & s3_secrets:
            melde("PROBE_S3_SECRETS", ort, "Nur restore darf S3-Secrets erhalten.")
    if compose.get("name") == "archiv-probe":
        if set(dienste) != PROBE_DIENSTE:
            melde("PROBE_BUDGET_DIENSTE", "services",
                  "Probe-Dienste entsprechen nicht den geprüften Budgetphasen.")
        for phase in PROBE_PHASEN:
            if any(name not in dienste for name in phase):
                melde("PROBE_BUDGET_PHASE", "services",
                      f"Probe-Budgetphase unvollständig: {', '.join(phase)}")
                continue
            if any(not limit(dienste[name].get("mem_limit")) or not positiv(dienste[name].get("cpus"))
                   for name in phase):
                continue
            speicher = sum(
                (speicher_bytes(dienste[name].get("mem_limit")) or Decimal(0) for name in phase),
                Decimal(0),
            )
            cpus = sum(
                (Decimal(str(dienste[name].get("cpus", 0))) for name in phase),
                Decimal(0),
            )
            if speicher > PROBE_BUDGET_MIB * 1024**2 or cpus > PROBE_BUDGET_CPUS:
                melde("PROBE_BUDGET", f"services.{','.join(phase)}",
                      f"Gleichzeitige Phase überschreitet {PROBE_BUDGET_MIB} MiB / {PROBE_BUDGET_CPUS} CPU: "
                      f"{speicher / 1024**2:.0f} MiB / {cpus} CPU.")
    return befunde


def pruefe_dockerfile(text, ort):
    befunde, stufen = [], set()
    gefunden = False
    for nummer, zeile in enumerate(text.splitlines(), 1):
        if not re.match(r"^\s*FROM\s", zeile, re.IGNORECASE):
            continue
        gefunden = True
        teile = zeile.split()
        while len(teile) > 1 and teile[1].startswith("--"):
            teile.pop(1)
        if len(teile) < 2:
            befunde.append({"code": "FROM_UNGUELTIG", "ort": f"{ort}:{nummer}", "meldung": "FROM ist ungültig."})
            continue
        image = teile[1]
        if not DIGEST.fullmatch(image) and image.lower() not in stufen:
            befunde.append({"code": "BASIS_DIGEST", "ort": f"{ort}:{nummer}",
                            "meldung": "Basisimage ist nicht mit SHA-256-Digest gepinnt."})
        if len(teile) >= 4 and teile[2].lower() == "as":
            stufen.add(teile[3].lower())
    if not gefunden:
        befunde.append({"code": "FROM_FEHLT", "ort": ort, "meldung": "Keine FROM-Anweisung gefunden."})
    return befunde


def pruefe_vorlage(text, ort):
    befunde = []
    for nummer, zeile in enumerate(text.splitlines(), 1):
        treffer = ZUWEISUNG.match(zeile)
        if treffer and GEHEIMNIS.search(treffer.group(1)) and not wert_ist_referenz(treffer.group(2)):
            befunde.append({"code": "KLARTEXT_VORLAGE", "ort": f"{ort}:{nummer}",
                            "meldung": "Möglicher Klartextwert in einer Zuweisung."})
    return befunde


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", action="store_true", help="Befunde als JSON ausgeben")
    parser.add_argument("--probe", action="store_true", help="Netze und Veröffentlichung der Restore-Probe prüfen")
    args = parser.parse_args()
    datei = REPO / ("deploy/probe/compose.yml" if args.probe else "deploy/infomaniak/compose.yml")
    try:
        result = subprocess.run(
            ["docker", "compose", "-f", str(datei), "config", "--no-interpolate", "--no-env-resolution",
             "--no-path-resolution", "--format", "json"],
            check=True, capture_output=True, text=True,
        )
        compose = json.loads(result.stdout)
        befunde = pruefe_probe(compose) if args.probe else pruefe_compose(compose)
        if not args.probe:
            for override, optionen in (
                ("compose.land-sperre-aus.yml", {"land_sperre_aus": True}),
                ("compose.anmeldung-nur-tailnet.yml", {"anmeldung_nur_tailnet": True}),
            ):
                variante = subprocess.run(
                    ["docker", "compose", "-f", str(datei), "-f", str(datei.parent / override),
                     "config", "--no-interpolate", "--no-env-resolution", "--no-path-resolution",
                     "--format", "json"],
                    check=True, capture_output=True, text=True,
                )
                befunde.extend(pruefe_geo_ch_router(json.loads(variante.stdout), **optionen))
            variante = subprocess.run(
                ["docker", "compose", "-f", str(datei),
                 "-f", str(datei.parent / "compose.land-sperre-aus.yml"),
                 "-f", str(datei.parent / "compose.anmeldung-nur-tailnet.yml"),
                 "config", "--no-interpolate", "--no-env-resolution", "--no-path-resolution", "--format", "json"],
                check=True, capture_output=True, text=True,
            )
            befunde.extend(pruefe_geo_ch_router(
                json.loads(variante.stdout), land_sperre_aus=True, anmeldung_nur_tailnet=True,
            ))
            for dateiname in DOCKERFILES:
                befunde.extend(pruefe_dockerfile((REPO / dateiname).read_text(encoding="utf-8"), dateiname))
            vorlagen = sorted((REPO / "deploy/infomaniak/keycloak").glob("*.sh"))
            if not any(v.name.endswith("-vorlage.sh") for v in vorlagen):
                raise FileNotFoundError("Keycloak-Vorlagen fehlen")
            for vorlage in vorlagen:
                befunde.extend(pruefe_vorlage(vorlage.read_text(encoding="utf-8"), str(vorlage.relative_to(REPO))))
    except subprocess.CalledProcessError as fehler:
        print(f"Docker Compose konnte die Datei nicht prüfen (Exit {fehler.returncode}).", file=sys.stderr)
        return 2
    except OSError as fehler:
        print(f"Datei oder Programm nicht verfügbar: {fehler.filename or fehler}", file=sys.stderr)
        return 2
    except json.JSONDecodeError as fehler:
        print(f"Compose-Ausgabe ist kein gültiges JSON (Zeile {fehler.lineno}).", file=sys.stderr)
        return 2
    if args.json:
        print(json.dumps({"befunde": befunde}, ensure_ascii=False, indent=2))
    elif befunde:
        for befund in befunde:
            print(f"{befund['code']}: {befund['ort']}: {befund['meldung']}")
    else:
        print("Keine Befunde.")
    return 1 if befunde else 0


if __name__ == "__main__":
    sys.exit(main())
