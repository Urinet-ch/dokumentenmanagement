#!/usr/bin/env python3
"""Lesender Rauchtest für die öffentliche Archivadresse nach einem Deploy."""

import argparse
import http.client
import json
import re
import socket
import ssl
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from email.message import Message
from pathlib import Path

TIMEOUT_SEKUNDEN = 8
MAX_HEALTH_BYTES = 16_384
MAX_FEHLER_BYTES = 65_536
WEITERLEITUNGS_STATUS = {301, 302, 303, 307, 308}
COMPOSE_DATEI = Path(__file__).resolve().parents[1] / "deploy/infomaniak/compose.yml"
COMPOSE_LABEL_MUSTER = re.compile(
    r"""["']?(?P<key>traefik\.http\.(?:routers|middlewares)\.[A-Za-z0-9_.-]+)["']?\s*(?:=|:)\s*["']?(?P<value>[^"']*)"""
)
ROUTER_LABEL_MUSTER = re.compile(
    r"traefik\.http\.routers\.([A-Za-z0-9_-]+)\.(rule|middlewares)"
)
LIMIT_LABEL_MUSTER = re.compile(
    r"traefik\.http\.middlewares\.([A-Za-z0-9_-]+)\.ratelimit\.(average|period|burst)"
)
PFAD_REGEL_MUSTER = re.compile(r"Path(?:Prefix)?\(`([^`]+)`\)")
STACKTRACE_MUSTER = re.compile(
    rb"traceback \(most recent call last\)|\bcaused by:|"
    rb"\bexception in thread\b|\bstacktrace\b|"
    rb"\bat [\w.$]+\([^)\r\n]+:\d+\)|"
    rb"\b(?:java|javax|jakarta|org|io)\.[\w.$]*(?:Exception|Error)\b",
    re.IGNORECASE,
)
SERVER_VERSIONS_MUSTER = re.compile(
    r"(?:^|[\s/])v?\d+(?:\.\d+)*(?:[-+][\w.-]+)?(?:$|[\s])",
    re.IGNORECASE,
)


class RauchtestFehler(RuntimeError):
    """Einzelne, ohne Antwortinhalte ausgegebene Rauchtest-Abweichung."""


@dataclass(frozen=True)
class Antwort:
    status: int
    headers: Message
    body: bytes
    body_vollstaendig: bool


class KeineWeiterleitung(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, response, code, message, headers, url):
        return None


def _basisadresse_pruefen(basisadresse):
    try:
        adresse = urllib.parse.urlsplit(basisadresse)
        port = adresse.port
    except ValueError as error:
        raise RauchtestFehler("Die Basisadresse ist ungültig.") from error
    if (
        adresse.scheme.lower() != "https"
        or not adresse.hostname
        or adresse.username is not None
        or adresse.password is not None
        or adresse.path not in ("", "/")
        or adresse.query
        or adresse.fragment
    ):
        raise RauchtestFehler(
            "Die Basisadresse muss eine HTTPS-Ursprungsadresse ohne Pfad oder Zugangsdaten sein."
        )
    return adresse, port or 443


def _opener(ssl_context):
    return urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        KeineWeiterleitung(),
        urllib.request.HTTPSHandler(context=ssl_context),
    )


def _antwort_lesen(stream, limit):
    if limit <= 0:
        return b"", True
    body = stream.read(limit + 1)
    if len(body) > limit:
        return body[:limit], False
    return body, True


def _anfrage(url, methode, ssl_context, body_limit=0):
    anfrage = urllib.request.Request(url, method=methode)
    try:
        with _opener(ssl_context).open(anfrage, timeout=TIMEOUT_SEKUNDEN) as antwort:
            body, vollstaendig = _antwort_lesen(antwort, body_limit)
            return Antwort(antwort.status, antwort.headers, body, vollstaendig)
    except urllib.error.HTTPError as error:
        try:
            body, vollstaendig = _antwort_lesen(error, body_limit)
            return Antwort(error.code, error.headers, body, vollstaendig)
        except (
            http.client.HTTPException,
            TimeoutError,
            OSError,
            ssl.SSLError,
        ):
            raise RauchtestFehler(
                "Die Antwort konnte nicht sicher gelesen werden; Inhalte werden nicht ausgegeben."
            ) from None
        finally:
            error.close()
    except (
        urllib.error.URLError,
        http.client.HTTPException,
        TimeoutError,
        OSError,
        ssl.SSLError,
    ):
        raise RauchtestFehler(
            "Die Anfrage ist fehlgeschlagen; Verbindungsdetails werden nicht ausgegeben."
        ) from None


def _zertifikat_restlaufzeit(adresse, port, ssl_context):
    try:
        with socket.create_connection(
            (adresse.hostname, port), timeout=TIMEOUT_SEKUNDEN
        ) as verbindung:
            with ssl_context.wrap_socket(
                verbindung, server_hostname=adresse.hostname
            ) as tls:
                zertifikat = tls.getpeercert()
        ablauf = ssl.cert_time_to_seconds(zertifikat["notAfter"])
    except (OSError, ssl.SSLError, KeyError, ValueError):
        raise RauchtestFehler(
            "TLS-Zertifikat ist ungültig oder konnte nicht geprüft werden."
        ) from None

    restsekunden = ablauf - time.time()
    if restsekunden <= 0:
        raise RauchtestFehler("TLS-Zertifikat ist abgelaufen.")
    restminuten = max(1, (int(restsekunden) + 59) // 60)
    tage, restminuten = divmod(restminuten, 1_440)
    stunden, minuten = divmod(restminuten, 60)
    tagwort = "Tag" if tage == 1 else "Tage"
    stundenwort = "Stunde" if stunden == 1 else "Stunden"
    minutenwort = "Minute" if minuten == 1 else "Minuten"
    return f"{tage} {tagwort}, {stunden} {stundenwort}, {minuten} {minutenwort}"


def _url(adresse, pfad):
    return urllib.parse.urlunsplit(
        (adresse.scheme, adresse.netloc, pfad, "", "")
    )


def _sicherheitskopf_pruefen(headers, name):
    if name == "Strict-Transport-Security":
        hsts = headers.get(name, "")
        max_age = re.search(r"(?:^|;)\s*max-age=(\d+)(?:;|$)", hsts, re.IGNORECASE)
        if max_age is None or int(max_age.group(1)) <= 0:
            raise RauchtestFehler("HSTS fehlt oder hat keine positive max-age.")
    elif name == "X-Content-Type-Options":
        if headers.get(name, "").strip().lower() != "nosniff":
            raise RauchtestFehler("X-Content-Type-Options muss nosniff sein.")
    elif name in {"Content-Security-Policy", "Referrer-Policy"}:
        if not headers.get(name, "").strip():
            raise RauchtestFehler(f"{name} fehlt.")
    elif name == "Server":
        if SERVER_VERSIONS_MUSTER.search(headers.get(name, "")):
            raise RauchtestFehler("Der Server-Kopf enthält eine Versionsangabe.")


def _api_ohne_anmeldung_pruefen(antwort):
    if antwort.status not in (401, 403):
        hinweis = " mit Antwortdaten" if antwort.body else ""
        raise RauchtestFehler(
            f"API ohne Anmeldung antwortet HTTP {antwort.status}{hinweis}, erwartet 401 oder 403."
        )


def _betriebsendpunkt_nicht_oeffentlich_pruefen(antwort, pfad):
    if antwort.status not in (401, 403, 404):
        raise RauchtestFehler(
            f"{pfad} antwortet öffentlich mit HTTP {antwort.status}, erwartet 401, 403 oder 404."
        )


def _anfragegrenze_konfiguration_pruefen(compose_datei):
    try:
        zeilen = compose_datei.read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeError):
        raise RauchtestFehler(
            "Die lokale Compose-Konfiguration für die Anfragegrenze ist nicht lesbar."
        ) from None

    labels = {}
    for zeile in zeilen:
        if zeile.lstrip().startswith("#"):
            continue
        treffer = COMPOSE_LABEL_MUSTER.search(zeile)
        if treffer:
            labels[treffer.group("key")] = treffer.group("value").strip()

    api_router_middleware = []
    for schluessel, regel in labels.items():
        router = ROUTER_LABEL_MUSTER.fullmatch(schluessel)
        if router is None or router.group(2) != "rule":
            continue
        if any(
            pfad == "/api" or pfad.startswith("/api/")
            for pfad in PFAD_REGEL_MUSTER.findall(regel)
        ):
            middleware_label = (
                f"traefik.http.routers.{router.group(1)}.middlewares"
            )
            api_router_middleware.append(labels.get(middleware_label, ""))

    if not api_router_middleware:
        raise RauchtestFehler(
            "In der lokalen Compose-Konfiguration wurde kein API-Router gefunden."
        )

    for middleware_liste in api_router_middleware:
        middleware_namen = {
            name.strip().split("@", 1)[0]
            for name in middleware_liste.split(",")
            if name.strip()
        }
        for name in middleware_namen:
            werte = {}
            for schluessel, wert in labels.items():
                treffer = LIMIT_LABEL_MUSTER.fullmatch(schluessel)
                if treffer and treffer.group(1) == name:
                    werte[treffer.group(2)] = wert.strip("\"'")
            if not werte:
                continue
            average = werte.get("average", "")
            burst = werte.get("burst", "1")
            period = werte.get("period", "1s")
            if (
                re.fullmatch(r"[1-9]\d*", average) is not None
                and re.fullmatch(r"[1-9]\d*", burst) is not None
                and re.fullmatch(r"\d+(?:ns|us|µs|ms|s|m|h)", period) is not None
            ):
                return

    raise RauchtestFehler(
        "Die API-Anfragegrenze ist in der lokalen Compose-Konfiguration "
        "nicht vollständig und positiv definiert."
    )


def _gesundheit_minimal_pruefen(antwort):
    if antwort.status != 200:
        raise RauchtestFehler(f"Health-Endpunkt antwortet mit HTTP {antwort.status}.")
    if not antwort.body_vollstaendig:
        raise RauchtestFehler("Health-Antwort überschreitet die erlaubte Prüflänge.")
    try:
        inhalt = json.loads(antwort.body)
    except (UnicodeDecodeError, json.JSONDecodeError):
        raise RauchtestFehler("Health-Antwort ist kein gültiges JSON.") from None
    if (
        not isinstance(inhalt, dict)
        or inhalt.get("status") != "UP"
        or set(inhalt) - {"status", "checks"}
        or ("checks" in inhalt and inhalt["checks"] != [])
    ):
        raise RauchtestFehler(
            "Health-Antwort ist nicht minimal (erwartet nur status=UP und leere checks)."
        )


def _unbekannte_antwort_pruefen(antwort):
    if not antwort.body_vollstaendig:
        raise RauchtestFehler(
            "Unbekannte Antwort ist zu gross, um sie sicher auf Stacktraces zu prüfen."
        )
    if STACKTRACE_MUSTER.search(antwort.body):
        raise RauchtestFehler("Unbekannte Antwort enthält einen Stacktrace-Hinweis.")


def _startseite_vergleichen(antwort, startseite):
    if startseite is None or startseite.status != 200 or not startseite.body_vollstaendig:
        raise RauchtestFehler("Startseite ist nicht vollständig für den Vergleich verfügbar.")
    return antwort.body == startseite.body


def _unbekannter_pfad_pruefen(antwort, startseite):
    _unbekannte_antwort_pruefen(antwort)
    if antwort.status == 404:
        return
    if antwort.status != 200:
        raise RauchtestFehler(
            f"Unbekannter Pfad antwortet mit HTTP {antwort.status}, erwartet 200 oder 404."
        )
    if not _startseite_vergleichen(antwort, startseite):
        raise RauchtestFehler("Unbekannter Pfad liefert nicht die Startseite.")


def _unbekannter_api_pfad_pruefen(antwort, startseite):
    _unbekannte_antwort_pruefen(antwort)
    if antwort.status not in (401, 403, 404):
        raise RauchtestFehler(
            f"Unbekannter API-Pfad antwortet mit HTTP {antwort.status}, erwartet 401, 403 oder 404."
        )
    if _startseite_vergleichen(antwort, startseite):
        raise RauchtestFehler("Unbekannter API-Pfad liefert die Startseite.")


def _http_weiterleitung_pruefen(basisadresse, http_url, ssl_context):
    antwort = _anfrage(http_url, "GET", ssl_context)
    ziel = antwort.headers.get("Location", "")
    try:
        weiterleitung = urllib.parse.urlsplit(ziel)
    except ValueError:
        weiterleitung = None
    if (
        antwort.status not in WEITERLEITUNGS_STATUS
        or weiterleitung is None
        or weiterleitung.scheme.lower() != "https"
        or weiterleitung.hostname is None
        or weiterleitung.hostname.lower() != basisadresse.hostname.lower()
        or weiterleitung.username is not None
        or weiterleitung.password is not None
    ):
        raise RauchtestFehler("HTTP wird nicht auf dieselbe Adresse per HTTPS umgeleitet.")


def rauchtest_durchfuehren(
    basisadresse,
    *,
    http_url=None,
    ssl_context=None,
    compose_datei=COMPOSE_DATEI,
    ausgabe=print,
):
    fehler = 0

    def pruefung(name, aktion):
        nonlocal fehler
        try:
            detail = aktion()
        except RauchtestFehler as error:
            fehler += 1
            ausgabe(f"FEHLER {name}: {error}")
        else:
            suffix = f" ({detail})" if detail else ""
            ausgabe(f"OK {name}{suffix}")

    try:
        adresse, port = _basisadresse_pruefen(basisadresse)
    except RauchtestFehler as error:
        ausgabe(f"FEHLER Basisadresse: {error}")
        return 1

    tls = ssl_context or ssl.create_default_context()
    def zertifikat_pruefen():
        restlaufzeit = _zertifikat_restlaufzeit(adresse, port, tls)
        return f"gültig, Restlaufzeit {restlaufzeit}"

    pruefung("Zertifikat", zertifikat_pruefen)

    startseite = None

    def startseite_abrufen():
        nonlocal startseite
        startseite = _anfrage(
            _url(adresse, "/"), "GET", tls, body_limit=MAX_FEHLER_BYTES
        )
        if startseite.status != 200:
            raise RauchtestFehler(f"Startseite antwortet mit HTTP {startseite.status}, erwartet 200.")

    pruefung("Startseite", startseite_abrufen)

    for name, kopf, erfolg in (
        ("HSTS", "Strict-Transport-Security", "vorhanden"),
        ("X-Content-Type-Options", "X-Content-Type-Options", "nosniff"),
        ("Content-Security-Policy", "Content-Security-Policy", "vorhanden"),
        ("Referrer-Policy", "Referrer-Policy", "vorhanden"),
        ("Server-Banner", "Server", "ohne Versionsangabe"),
    ):
        def kopf_pruefen(kopf=kopf, erfolg=erfolg):
            if startseite is None or startseite.status != 200:
                raise RauchtestFehler("Startseiten-Köpfe konnten nicht geprüft werden.")
            _sicherheitskopf_pruefen(startseite.headers, kopf)
            return erfolg

        pruefung(name, kopf_pruefen)

    api_antwort = None

    def api_abrufen():
        nonlocal api_antwort
        api_antwort = _anfrage(
            _url(adresse, "/api/v1/benutzer"), "GET", tls, body_limit=1
        )
        _api_ohne_anmeldung_pruefen(api_antwort)

    pruefung("API ohne Anmeldung", api_abrufen)

    def anfragegrenze_pruefen():
        _anfragegrenze_konfiguration_pruefen(compose_datei)
        return "Compose-Konfiguration geprüft; kein 429- oder Lasttest"

    pruefung("Anfragegrenze", anfragegrenze_pruefen)

    def gesundheit_abrufen():
        antwort = _anfrage(
            _url(adresse, "/q/health/live"),
            "GET",
            tls,
            body_limit=MAX_HEALTH_BYTES,
        )
        _gesundheit_minimal_pruefen(antwort)

    pruefung("Health ohne Anmeldung", gesundheit_abrufen)

    for pfad in (
        "/q/health",
        "/q/health/",
        "/q/health/ready",
        "/q/health/started",
        "/q/health/well",
        "/q/health/group/detail",
        "/q/metrics",
        "/q/openapi",
        "/q/swagger-ui",
        "/q/swagger-ui/",
    ):
        def betriebsendpunkt_abrufen(pfad=pfad):
            antwort = _anfrage(_url(adresse, pfad), "GET", tls, body_limit=1)
            _betriebsendpunkt_nicht_oeffentlich_pruefen(antwort, pfad)

        pruefung(f"Betriebs-Endpunkt {pfad}", betriebsendpunkt_abrufen)

    def unbekannten_pfad_abrufen():
        antwort = _anfrage(
            _url(adresse, "/__rauchtest-unbekannt__"),
            "GET",
            tls,
            body_limit=MAX_FEHLER_BYTES,
        )
        _unbekannter_pfad_pruefen(antwort, startseite)

    pruefung("Unbekannter Pfad", unbekannten_pfad_abrufen)

    def unbekannten_api_pfad_abrufen():
        antwort = _anfrage(
            _url(adresse, "/api/v1/__rauchtest-unbekannt__"),
            "GET",
            tls,
            body_limit=MAX_FEHLER_BYTES,
        )
        _unbekannter_api_pfad_pruefen(antwort, startseite)

    pruefung("Unbekannter API-Pfad", unbekannten_api_pfad_abrufen)

    def http_url_bilden():
        if http_url:
            return http_url
        host = adresse.hostname
        if ":" in host:
            host = f"[{host}]"
        return f"http://{host}/"

    pruefung(
        "HTTP→HTTPS",
        lambda: _http_weiterleitung_pruefen(adresse, http_url_bilden(), tls),
    )
    return 1 if fehler else 0


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("basisadresse", help="Öffentliche HTTPS-Ursprungsadresse")
    args = parser.parse_args(argv)
    return rauchtest_durchfuehren(args.basisadresse)


if __name__ == "__main__":
    sys.exit(main())
