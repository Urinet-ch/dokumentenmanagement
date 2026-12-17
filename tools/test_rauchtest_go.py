import io
import json
import shutil
import ssl
import subprocess
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from tools import rauchtest_go


class MockZustand:
    tls_port = 0
    server_banner = "Archiv"
    security_headers = {
        "Strict-Transport-Security": "max-age=31536000",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'self'",
        "Referrer-Policy": "strict-origin-when-cross-origin",
    }
    api_status = 401
    health_body = b'{"status":"UP","checks":[]}'
    operational_status = 404
    startseite_body = b"<html>mock</html>"
    unbekannt_status = 404
    unbekannt_body = b"not found"
    unbekannt_api_status = 401
    unbekannt_api_body = b"unauthorized"
    http_redirect_scheme = "https"
    requests = []


class _Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "Archiv"
    sys_version = ""

    def version_string(self):
        return MockZustand.server_banner

    def do_GET(self):
        MockZustand.requests.append(("GET", self.path, self.server.server_port))
        if self.path == "/" and isinstance(self.server, _HttpsServer):
            self._antwort(200, MockZustand.startseite_body, MockZustand.security_headers)
        elif self.path == "/api/v1/benutzer":
            body = b'{"marker":"sensitive-response"}'
            self._antwort(MockZustand.api_status, body, MockZustand.security_headers)
        elif self.path == "/api/v1/__rauchtest-unbekannt__":
            self._antwort(
                MockZustand.unbekannt_api_status,
                MockZustand.unbekannt_api_body,
                MockZustand.security_headers,
            )
        elif self.path == "/q/health/live":
            self._antwort(200, MockZustand.health_body, MockZustand.security_headers)
        elif self.path in {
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
        }:
            self._antwort(
                MockZustand.operational_status,
                b"restricted response",
                MockZustand.security_headers,
            )
        elif isinstance(self.server, _HttpServer):
            location = (
                f"{MockZustand.http_redirect_scheme}://localhost:"
                f"{MockZustand.tls_port}/"
            )
            self._antwort(
                301,
                b"",
                {"Location": location},
            )
        else:
            self._antwort(
                MockZustand.unbekannt_status,
                MockZustand.unbekannt_body,
                MockZustand.security_headers,
            )

    def _antwort(self, status, body, headers):
        self.send_response(status)
        for key, value in headers.items():
            self.send_header(key, value)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            self.wfile.write(body)

    def log_message(self, *_):
        pass


class _HttpsServer(ThreadingHTTPServer):
    daemon_threads = True


class _HttpServer(ThreadingHTTPServer):
    daemon_threads = True


class RauchtestGoTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tempdir = tempfile.TemporaryDirectory(prefix="rauchtest-go-")
        cls.certifikat = Path(cls.tempdir.name) / "zertifikat.pem"
        cls.schluessel = Path(cls.tempdir.name) / "schluessel.pem"
        openssl = shutil.which("openssl")
        if openssl is None:
            raise RuntimeError("OpenSSL für das lokale Testzertifikat fehlt.")
        subprocess.run(
            [
                openssl,
                "req",
                "-x509",
                "-newkey",
                "rsa:2048",
                "-nodes",
                "-keyout",
                str(cls.schluessel),
                "-out",
                str(cls.certifikat),
                "-days",
                "2",
                "-subj",
                "/CN=localhost",
                "-addext",
                "subjectAltName=DNS:localhost,IP:127.0.0.1",
            ],
            check=True,
            capture_output=True,
        )
        tls_server = _HttpsServer(("127.0.0.1", 0), _Handler)
        tls_config = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls_config.load_cert_chain(cls.certifikat, cls.schluessel)
        tls_server.socket = tls_config.wrap_socket(tls_server.socket, server_side=True)
        cls.tls_server = tls_server
        MockZustand.tls_port = tls_server.server_port
        cls.http_server = _HttpServer(("127.0.0.1", 0), _Handler)
        cls.tls_thread = threading.Thread(target=tls_server.serve_forever, daemon=True)
        cls.http_thread = threading.Thread(
            target=cls.http_server.serve_forever, daemon=True
        )
        cls.tls_thread.start()
        cls.http_thread.start()
        cls.trusted_context = ssl.create_default_context(cafile=str(cls.certifikat))
        cls.basisadresse = f"https://localhost:{tls_server.server_port}"
        cls.http_url = f"http://127.0.0.1:{cls.http_server.server_port}/"
        cls.compose_datei = Path(cls.tempdir.name) / "compose.yml"
        cls.compose_datei.write_text(
            "\n".join(
                (
                    "services:",
                    "  api:",
                    "    labels:",
                    '      "traefik.http.routers.mock-api.rule": "PathPrefix(`/api/`)"',
                    '      "traefik.http.routers.mock-api.middlewares": "mock-limit"',
                    '      "traefik.http.middlewares.mock-limit.ratelimit.average": "10"',
                    '      "traefik.http.middlewares.mock-limit.ratelimit.period": "1s"',
                    '      "traefik.http.middlewares.mock-limit.ratelimit.burst": "5"',
                )
            ),
            encoding="utf-8",
        )

    @classmethod
    def tearDownClass(cls):
        cls.tls_server.shutdown()
        cls.http_server.shutdown()
        cls.tls_server.server_close()
        cls.http_server.server_close()
        cls.tempdir.cleanup()

    def setUp(self):
        MockZustand.server_banner = "Archiv"
        MockZustand.security_headers = {
            "Strict-Transport-Security": "max-age=31536000",
            "X-Content-Type-Options": "nosniff",
            "Content-Security-Policy": "default-src 'self'",
            "Referrer-Policy": "strict-origin-when-cross-origin",
        }
        MockZustand.api_status = 401
        MockZustand.health_body = b'{"status":"UP","checks":[]}'
        MockZustand.operational_status = 404
        MockZustand.startseite_body = b"<html>mock</html>"
        MockZustand.unbekannt_status = 404
        MockZustand.unbekannt_body = b"not found"
        MockZustand.unbekannt_api_status = 401
        MockZustand.unbekannt_api_body = b"unauthorized"
        MockZustand.http_redirect_scheme = "https"
        MockZustand.requests = []

    def _laufen_lassen(self):
        ausgabe = io.StringIO()
        code = rauchtest_go.rauchtest_durchfuehren(
            self.basisadresse,
            http_url=self.http_url,
            ssl_context=self.trusted_context,
            compose_datei=self.compose_datei,
            ausgabe=lambda zeile: ausgabe.write(zeile + "\n"),
        )
        return code, ausgabe.getvalue()

    def test_prueft_oeffentliche_endpunkte_ohne_inhalte_auszugeben(self):
        code, ausgabe = self._laufen_lassen()

        self.assertEqual(0, code, ausgabe)
        for pruefung in (
            "Zertifikat",
            "Startseite",
            "HSTS",
            "X-Content-Type-Options",
            "Content-Security-Policy",
            "Referrer-Policy",
            "Server-Banner",
            "API ohne Anmeldung",
            "Anfragegrenze",
            "Health ohne Anmeldung",
            "Unbekannter Pfad",
            "Unbekannter API-Pfad",
            "HTTP→HTTPS",
        ):
            self.assertIn(f"OK {pruefung}", ausgabe)
        self.assertNotIn("sensitive-response", ausgabe)
        self.assertNotIn("not found", ausgabe)
        self.assertNotIn("mock", ausgabe)
        tls_pfade = [
            path
            for method, path, port in MockZustand.requests
            if port == MockZustand.tls_port
        ]
        self.assertEqual(
            [
                "/",
                "/api/v1/benutzer",
                "/q/health/live",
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
                "/__rauchtest-unbekannt__",
                "/api/v1/__rauchtest-unbekannt__",
            ],
            tls_pfade,
        )
        self.assertEqual(16, len(MockZustand.requests))
        http_anfragen = [
            request
            for request in MockZustand.requests
            if request[2] == self.http_server.server_port
        ]
        self.assertEqual(1, len(http_anfragen))
        self.assertTrue(all(method == "GET" for method, _, _ in MockZustand.requests))

    def test_meldet_server_banner_mit_versionsnummer(self):
        MockZustand.server_banner = "Archiv/2.1"

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER Server-Banner", ausgabe)
        self.assertNotIn("Archiv/2.1", ausgabe)

    def test_meldet_fehlenden_sicherheitskopf_einzeln(self):
        del MockZustand.security_headers["Content-Security-Policy"]

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER Content-Security-Policy", ausgabe)
        self.assertIn("OK HSTS", ausgabe)
        self.assertNotIn("FEHLER HSTS", ausgabe)

    def test_lehnt_api_antwort_ohne_anmeldung_ab(self):
        MockZustand.api_status = 200

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER API ohne Anmeldung", ausgabe)
        self.assertNotIn("sensitive-response", ausgabe)

    def test_lehnt_nicht_minimale_health_antwort_ab(self):
        MockZustand.health_body = json.dumps(
            {"status": "UP", "checks": [{"name": "database"}]}
        ).encode()

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER Health ohne Anmeldung", ausgabe)
        self.assertNotIn("database", ausgabe)

    def test_erkennt_stacktrace_ohne_ihn_auszugeben(self):
        MockZustand.unbekannt_body = (
            b"java.lang.IllegalStateException: internal\nat a.b.C.run(File.java:1)"
        )

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER Unbekannter Pfad", ausgabe)
        self.assertNotIn("File.java", ausgabe)
        self.assertNotIn("IllegalStateException", ausgabe)

    def test_unbekannte_seite_akzeptiert_startseite_oder_404(self):
        for status, body in ((200, b"<html>mock</html>"), (404, b"not found")):
            with self.subTest(status=status):
                MockZustand.unbekannt_status = status
                MockZustand.unbekannt_body = body
                code, ausgabe = self._laufen_lassen()
                self.assertEqual(0, code, ausgabe)
                self.assertIn("OK Unbekannter Pfad", ausgabe)
                self.assertNotIn(body.decode(), ausgabe)

    def test_unbekannte_seite_lehnt_anderen_inhalt_ab(self):
        MockZustand.unbekannt_status = 200
        MockZustand.unbekannt_body = b"anderer inhalt"
        code, ausgabe = self._laufen_lassen()
        self.assertEqual(1, code)
        self.assertIn("FEHLER Unbekannter Pfad", ausgabe)
        self.assertNotIn("anderer inhalt", ausgabe)

    def test_unbekannte_seite_lehnt_startseite_mit_stacktrace_ab(self):
        MockZustand.startseite_body = b"Stacktrace: internal"
        MockZustand.unbekannt_status = 200
        MockZustand.unbekannt_body = MockZustand.startseite_body
        code, ausgabe = self._laufen_lassen()
        self.assertEqual(1, code)
        self.assertIn("FEHLER Unbekannter Pfad", ausgabe)
        self.assertNotIn("Stacktrace: internal", ausgabe)

    def test_unbekannter_api_pfad_akzeptiert_nur_geschuetzte_antworten(self):
        for status in (401, 403, 404):
            with self.subTest(status=status):
                MockZustand.unbekannt_api_status = status
                code, ausgabe = self._laufen_lassen()
                self.assertEqual(0, code, ausgabe)
                self.assertIn("OK Unbekannter API-Pfad", ausgabe)

    def test_unbekannter_api_pfad_lehnt_startseite_ab(self):
        for status in (200, 401):
            with self.subTest(status=status):
                MockZustand.unbekannt_api_status = status
                MockZustand.unbekannt_api_body = MockZustand.startseite_body
                code, ausgabe = self._laufen_lassen()
                self.assertEqual(1, code)
                self.assertIn("FEHLER Unbekannter API-Pfad", ausgabe)
                self.assertNotIn("<html>mock</html>", ausgabe)

    def test_unbekannter_api_pfad_lehnt_stacktrace_ab(self):
        MockZustand.unbekannt_api_body = b"Stacktrace: internal"
        code, ausgabe = self._laufen_lassen()
        self.assertEqual(1, code)
        self.assertIn("FEHLER Unbekannter API-Pfad", ausgabe)
        self.assertNotIn("Stacktrace: internal", ausgabe)

    def test_unvollstaendige_antworten_sind_nicht_vergleichbar(self):
        MockZustand.startseite_body = b"x" * (rauchtest_go.MAX_FEHLER_BYTES + 1)
        MockZustand.unbekannt_status = 200
        MockZustand.unbekannt_body = b"x" * rauchtest_go.MAX_FEHLER_BYTES
        code, ausgabe = self._laufen_lassen()
        self.assertEqual(1, code)
        self.assertIn("FEHLER Unbekannter Pfad", ausgabe)
        self.assertIn("FEHLER Unbekannter API-Pfad", ausgabe)

    def test_lehnt_oeffentliche_betriebsendpunkte_ab(self):
        MockZustand.operational_status = 200

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        for path in (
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
            self.assertIn(f"FEHLER Betriebs-Endpunkt {path}", ausgabe)

    def test_rate_limit_wird_aus_compose_ohne_lasttest_geprueft(self):
        vorher = self.compose_datei.read_text(encoding="utf-8")
        self.addCleanup(self.compose_datei.write_text, vorher, encoding="utf-8")
        self.compose_datei.write_text(
            "\n".join(
                (
                    "services:",
                    "  api:",
                    "    labels:",
                    '      "traefik.http.routers.mock-api.rule": "PathPrefix(`/api/`)"',
                    '      "traefik.http.routers.mock-api.middlewares": "mock-limit"',
                )
            ),
            encoding="utf-8",
        )

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER Anfragegrenze", ausgabe)
        api_anfragen = [
            request
            for request in MockZustand.requests
            if request[1] == "/api/v1/benutzer"
        ]
        self.assertEqual(1, len(api_anfragen))

    def test_lehnt_http_weiterleitung_ohne_https_ab(self):
        MockZustand.http_redirect_scheme = "http"

        code, ausgabe = self._laufen_lassen()

        self.assertEqual(1, code)
        self.assertIn("FEHLER HTTP→HTTPS", ausgabe)

    def test_lehnt_nicht_vertrauenswuerdiges_zertifikat_ab(self):
        code = rauchtest_go.rauchtest_durchfuehren(
            self.basisadresse, http_url=self.http_url, ausgabe=lambda _: None
        )

        self.assertEqual(1, code)

    def test_basisadresse_muss_https_ursprung_sein(self):
        ausgabe = io.StringIO()

        code = rauchtest_go.rauchtest_durchfuehren(
            "http://example.invalid", ausgabe=ausgabe.write
        )

        self.assertEqual(1, code)
        self.assertIn("FEHLER Basisadresse", ausgabe.getvalue())


if __name__ == "__main__":
    unittest.main()
