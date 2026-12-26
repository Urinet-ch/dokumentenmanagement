import json
import os
import ssl
import subprocess
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
PROBE = ROOT / "tools/go-probe.sh"
DISCOVERY = "/realms/urinet-archiv/.well-known/openid-configuration"
MASTER = "/realms/master/.well-known/openid-configuration"
API = (
    "/api/v1/dokumente",
    "/api/v1/dokumentarten",
    "/api/v1/kontakte",
    "/api/v1/kontakte/treffer?suche=probe",
)
HEADERS = {
    "Strict-Transport-Security": "max-age=31536000",
    "X-Content-Type-Options": "nosniff",
    "Content-Security-Policy": "default-src 'self'",
    "Referrer-Policy": "strict-origin-when-cross-origin",
}


class Handler(BaseHTTPRequestHandler):
    status = {}
    headers = {}
    bodies = {}
    banner = "Archiv"
    requests = []
    delay_paths = set()

    def do_GET(self):
        self.requests.append((self.path, dict(self.headers)))
        if self.path in self.delay_paths:
            time.sleep(2)
        status = self.status.get(self.path)
        if status is None:
            if self.path in ("/", "/q/health/live", DISCOVERY):
                status = 200
            elif self.path in API:
                status = 401
            else:
                status = 404
        self.send_response_only(status)
        self.send_header("Server", self.banner)
        if self.path == "/":
            for name, value in self.__class__.headers.items():
                self.send_header(name, value)
        body = self.bodies.get(self.path)
        if body is None and self.path == "/q/health/live":
            body = b'{"status":"UP"}'
        if body is None and self.path == DISCOVERY:
            body = json.dumps({"issuer": f"https://localhost:{self.server.server_port}/realms/urinet-archiv"}).encode()
        body = body or b""
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError, ssl.SSLEOFError):
            pass

    def log_message(self, *_):
        pass


class GoProbeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.servers = []
        certs = []
        for days in (30, 1):
            cert = Path(cls.temp.name) / f"cert-{days}.pem"
            key = Path(cls.temp.name) / f"key-{days}.pem"
            subprocess.run(
                ["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes",
                 "-keyout", str(key), "-out", str(cert), "-days", str(days),
                 "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost"],
                check=True, capture_output=True,
            )
            server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
            context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            context.load_cert_chain(cert, key)
            server.socket = context.wrap_socket(server.socket, server_side=True)
            thread = threading.Thread(target=server.serve_forever, daemon=True)
            thread.start()
            cls.servers.append((server, thread))
            certs.append(cert.read_text())
        cls.ca = Path(cls.temp.name) / "ca.pem"
        cls.ca.write_text("".join(certs))

    @classmethod
    def tearDownClass(cls):
        for server, thread in cls.servers:
            server.shutdown()
            thread.join()
            server.server_close()
        cls.temp.cleanup()

    def setUp(self):
        Handler.status = {}
        Handler.headers = HEADERS.copy()
        Handler.bodies = {}
        Handler.banner = "Archiv"
        Handler.requests = []
        Handler.delay_paths = set()

    def probe(self, *args, server=0, env=None):
        url = f"https://localhost:{self.servers[server][0].server_port}"
        variables = os.environ.copy()
        variables.update(ARCHIV_BASIS_URL=url, ARCHIV_AUTH_URL=url,
                         CURL_CA_BUNDLE=str(self.ca), SSL_CERT_FILE=str(self.ca))
        if env:
            variables.update(env)
        return subprocess.run(
            ["bash", str(PROBE), *args], env=variables, capture_output=True, text=True,
            timeout=30,
        )

    def test_erfolg_json_und_nur_lesend(self):
        result = self.probe("--json", "--zeitgrenze", "3")
        self.assertEqual(result.returncode, 0, result.stderr + result.stdout)
        items = json.loads(result.stdout)
        self.assertTrue(all(item["status"] == "OK" for item in items))
        self.assertEqual([item["name"] for item in items], [
            "Startseite", "Strict-Transport-Security", "X-Content-Type-Options",
            "Content-Security-Policy", "Referrer-Policy", "Zertifikat", "Liveness",
            "Liveness-Inhalt", "Admin-Konsole ohne Schrägstrich", "Admin-Konsole",
            "Realm master ohne Schrägstrich", "Realm master", "Realm master Discovery",
            "OIDC-Discovery", "OIDC-Discovery-Inhalt", "Metriken nicht öffentlich",
            "Readiness nicht öffentlich", *[f"API {path} ohne Anmeldung" for path in API],
            "Server-Header",
        ])
        paths = {path for path, _ in Handler.requests}
        self.assertEqual(paths, {"/", "/q/health/live", "/admin", "/admin/",
                                 "/realms/master", "/realms/master/", MASTER, DISCOVERY,
                                 "/q/metrics", "/q/health/ready", *API})
        for _, headers in Handler.requests:
            self.assertNotIn("Authorization", headers)
            self.assertNotIn("Cookie", headers)

    def test_fehlerhafte_statuswerte(self):
        cases = {
            "/": ("Startseite", 500),
            "/q/health/live": ("Liveness", 503),
            "/admin": ("Admin-Konsole ohne Schrägstrich", 200),
            "/admin/": ("Admin-Konsole", 200),
            "/realms/master": ("Realm master ohne Schrägstrich", 200),
            "/realms/master/": ("Realm master", 200),
            MASTER: ("Realm master Discovery", 200),
            DISCOVERY: ("OIDC-Discovery", 404),
            "/q/metrics": ("Metriken nicht öffentlich", 200),
            "/q/health/ready": ("Readiness nicht öffentlich", 200),
            **{path: (f"API {path} ohne Anmeldung", 200) for path in API},
        }
        for path, (name, status) in cases.items():
            with self.subTest(path=path):
                Handler.status = {path: status}
                result = self.probe("--json")
                self.assertEqual(result.returncode, 1, result.stderr + result.stdout)
                items = {item["name"]: item for item in json.loads(result.stdout)}
                self.assertEqual(items[name]["status"], "FEHLT")
        Handler.status = {API[0]: 500}
        self.assertEqual(self.probe().returncode, 1)

    def test_inhalt_von_liveness_und_discovery(self):
        for path, body, name in (
            ("/q/health/live", b'{"status":"DOWN"}', "Liveness-Inhalt"),
            ("/q/health/live", b"", "Liveness-Inhalt"),
            (DISCOVERY, b"kein JSON", "OIDC-Discovery-Inhalt"),
            (DISCOVERY, b'{"issuer":"falsch"}', "OIDC-Discovery-Inhalt"),
        ):
            with self.subTest(path=path, body=body):
                Handler.bodies = {path: body}
                result = self.probe("--json")
                items = {item["name"]: item for item in json.loads(result.stdout)}
                self.assertEqual(result.returncode, 1)
                self.assertEqual(items[name]["status"], "FEHLT")

    def test_header_fehlen_oder_ungueltig(self):
        for name in HEADERS:
            with self.subTest(name=name):
                Handler.headers = HEADERS.copy()
                del Handler.headers[name]
                result = self.probe("--json")
                items = {item["name"]: item for item in json.loads(result.stdout)}
                self.assertEqual(result.returncode, 1)
                self.assertEqual(items[name]["status"], "FEHLT")
        Handler.headers = {**HEADERS, "Strict-Transport-Security": "max-age=0"}
        self.assertEqual(self.probe().returncode, 1)
        Handler.headers = {**HEADERS, "X-Content-Type-Options": "invalid"}
        self.assertEqual(self.probe().returncode, 1)

    def test_version_und_ungueltiges_zertifikat(self):
        Handler.banner = "Server/1.2.3"
        result = self.probe("--json")
        items = {item["name"]: item for item in json.loads(result.stdout)}
        self.assertEqual(result.returncode, 1)
        self.assertEqual(items["Server-Header"]["status"], "FEHLT")
        Handler.banner = "Archiv"
        result = self.probe("--json", server=1)
        items = {item["name"]: item for item in json.loads(result.stdout)}
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertEqual(items["Zertifikat"]["status"], "FEHLT")

    def test_ungueltige_eingaben_und_weiterleitungen(self):
        for args in (("--zeitgrenze",), ("--zeitgrenze", ""), ("--zeitgrenze", "0"),
                     ("--zeitgrenze", "abc"), ("--zeitgrenze", "-1"),
                     ("--zeitgrenze", "10000"), ("--unbekannt",)):
            with self.subTest(args=args):
                result = self.probe(*args)
                self.assertEqual(result.returncode, 2)
                self.assertEqual(result.stdout, "")
                self.assertIn("FEHLT:", result.stderr)
                self.assertEqual(Handler.requests, [])
        result = self.probe("--json", env={"ARCHIV_AUTH_URL": "http://ungueltig"})
        self.assertEqual(result.returncode, 2)
        self.assertEqual(json.loads(result.stdout)[0]["status"], "FEHLT")
        self.assertEqual(Handler.requests, [])
        Handler.status = {DISCOVERY: 302}
        self.assertEqual(self.probe().returncode, 1)

    def test_leere_und_unzulaessige_urls_ergeben_nur_konfigurationsfehler(self):
        for name, value in (("ARCHIV_BASIS_URL", ""), ("ARCHIV_AUTH_URL", ""),
                            ("ARCHIV_BASIS_URL", "https://synthetisch.invalid/pfad"),
                            ("ARCHIV_AUTH_URL", "https://user@synthetisch.invalid")):
            with self.subTest(name=name, value=value):
                result = self.probe("--json", env={name: value})
                self.assertEqual(result.returncode, 2)
                self.assertEqual([item["name"] for item in json.loads(result.stdout)], ["Konfiguration"])
                self.assertEqual(result.stderr, "")
                self.assertEqual(Handler.requests, [])

    def test_zeitgrenze(self):
        Handler.delay_paths = {DISCOVERY}
        result = self.probe("--json", "--zeitgrenze", "1")
        items = {item["name"]: item for item in json.loads(result.stdout)}
        self.assertEqual(result.returncode, 1)
        self.assertEqual(items["OIDC-Discovery"]["status"], "FEHLT")


if __name__ == "__main__":
    unittest.main()
