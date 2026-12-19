import http.client
import importlib.util
import json
import shutil
import socket
import ssl
import subprocess
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("bridge", ROOT / "gateway/gateway.py")
bridge = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bridge)
DEVICE = "11111111-2222-4333-8444-555555555555"
KEY = "synthetic-test-only-credential-0000000000"
ROUTE = "/api/v1/iot/devices/" + DEVICE + "/readings"
BODY = b'{"eventIdentifier":"test:1", "leakSignal":false}'


class Backend(BaseHTTPRequestHandler):
    calls = []
    status = 201
    response = b'{"id":"synthetic-reading"}'

    def log_message(self, *_):
        pass

    def do_POST(self):
        body = self.rfile.read(int(self.headers["Content-Length"]))
        type(self).calls.append((self.path, body, self.headers["X-Device-Key"]))
        self.send_response(type(self).status)
        self.send_header("Content-Length", str(len(type(self).response)))
        self.send_header("Set-Cookie", "must-not-forward=true")
        self.end_headers()
        self.wfile.write(type(self).response)


class GatewayTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        openssl = shutil.which("openssl") or "C:/Program Files/Git/usr/bin/openssl.exe"
        if not Path(openssl).exists():
            raise unittest.SkipTest("OpenSSL required for ephemeral local TLS fixtures")
        (ROOT / "build").mkdir(exist_ok=True)
        cls.directory = tempfile.TemporaryDirectory(prefix="tls-tests-", dir=ROOT / "build")
        cls.cert = Path(cls.directory.name) / "cert.pem"
        key = Path(cls.directory.name) / "key.pem"
        subprocess.run(
            [
                openssl,
                "req",
                "-x509",
                "-newkey",
                "rsa:2048",
                "-nodes",
                "-keyout",
                str(key),
                "-out",
                str(cls.cert),
                "-days",
                "1",
                "-subj",
                "/CN=localhost",
                "-addext",
                "subjectAltName=DNS:localhost",
            ],
            check=True,
            capture_output=True,
        )
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(cls.cert, key)
        cls.backend = ThreadingHTTPServer(("127.0.0.1", 0), Backend)
        cls.backend.socket = context.wrap_socket(cls.backend.socket, server_side=True)
        cls.backend_thread = threading.Thread(target=cls.backend.serve_forever, daemon=True)
        cls.backend_thread.start()
        cls.context = ssl.create_default_context(cafile=str(cls.cert))
        cls.server = bridge.Server(
            ("127.0.0.1", 0), "https://localhost:" + str(cls.backend.server_port), [DEVICE], cls.context
        )
        cls.thread = threading.Thread(target=cls.server.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join()
        cls.backend.shutdown()
        cls.backend.server_close()
        cls.backend_thread.join()
        cls.directory.cleanup()

    def setUp(self):
        Backend.calls = []
        Backend.status = 201
        Backend.response = b'{"id":"synthetic-reading"}'

    def request(self, method="POST", path=ROUTE, body=BODY, headers=None, port=None):
        connection = http.client.HTTPConnection("127.0.0.1", port or self.server.server_port, timeout=8)
        headers = (
            headers if headers is not None else {"Content-Type": "application/json", "X-Device-Key": KEY}
        )
        try:
            connection.request(method, path, body, headers)
            result = connection.getresponse()
            return result.status, result.read(), dict(result.getheaders())
        finally:
            connection.close()

    def test_verified_tls_preserves_exact_payload_and_key(self):
        status, body, headers = self.request()
        self.assertEqual(status, 201)
        self.assertEqual(Backend.calls, [(ROUTE, BODY, KEY)])
        self.assertEqual(json.loads(body), {"id": "synthetic-reading"})
        self.assertNotIn("Set-Cookie", headers)

    def test_backend_duplicate_status_forwarded(self):
        Backend.status = 200
        self.assertEqual(self.request()[0], 200)

    def test_conflict_forwarded(self):
        Backend.status = 409
        self.assertEqual(self.request()[0], 409)

    def test_invalid_key_rejected_before_backend(self):
        self.assertEqual(
            self.request(headers={"Content-Type": "application/json", "X-Device-Key": "short"})[0], 401
        )
        self.assertEqual(Backend.calls, [])

    def test_backend_authentication_failure_forwarded(self):
        Backend.status = 401
        self.assertEqual(self.request()[0], 401)

    def test_admin_and_auth_routes_not_forwarded(self):
        for path in ["/api/v1/auth/login", "/api/v1/users", "/api/v1/admin/backups", "/health"]:
            self.assertEqual(self.request(path=path)[0], 404)
        self.assertEqual(Backend.calls, [])

    def test_other_device_rejected(self):
        self.assertEqual(self.request(path=ROUTE.replace("11111111", "22222222"))[0], 404)

    def test_get_is_not_forwarded(self):
        self.assertEqual(self.request(method="GET")[0], 405)
        self.assertEqual(Backend.calls, [])

    def test_query_and_encoded_paths_rejected(self):
        self.assertEqual(self.request(path=ROUTE + "?x=1")[0], 404)
        self.assertEqual(self.request(path=ROUTE.replace("/iot/", "/%69ot/"))[0], 404)

    def test_oversize_payload(self):
        self.assertEqual(self.request(body=b"x" * 4097)[0], 413)

    def test_non_json_and_nonfinite_rejected(self):
        for body in [b"garbage", b"[]", b'{"value":NaN}', b"\xff"]:
            self.assertEqual(self.request(body=body)[0], 400)

    def test_wrong_content_type(self):
        self.assertEqual(self.request(headers={"Content-Type": "text/plain", "X-Device-Key": KEY})[0], 415)

    def test_chunked_request_rejected(self):
        self.assertEqual(
            self.request(
                headers={
                    "Content-Type": "application/json",
                    "X-Device-Key": KEY,
                    "Transfer-Encoding": "chunked",
                }
            )[0],
            400,
        )

    def test_duplicate_lengths_rejected(self):
        conn = http.client.HTTPConnection("127.0.0.1", self.server.server_port, timeout=8)
        conn.putrequest("POST", ROUTE)
        conn.putheader("Content-Length", "1")
        conn.putheader("Content-Length", "1")
        conn.endheaders(b"x")
        self.assertEqual(conn.getresponse().status, 411)
        conn.close()

    def test_redirect_is_not_followed(self):
        Backend.status = 302
        self.assertEqual(self.request()[0], 302)
        self.assertEqual(len(Backend.calls), 1)

    def test_large_backend_response_rejected(self):
        Backend.response = b"x" * 65537
        self.assertEqual(self.request()[0], 502)

    def test_hostname_mismatch_not_bypassed(self):
        server = bridge.Server(
            ("127.0.0.1", 0), "https://127.0.0.1:" + str(self.backend.server_port), [DEVICE], self.context
        )
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            self.assertEqual(self.request(port=server.server_port)[0], 502)
            self.assertEqual(Backend.calls, [])
        finally:
            server.shutdown()
            server.server_close()
            thread.join()

    def test_untrusted_certificate_not_bypassed(self):
        server = bridge.Server(
            ("127.0.0.1", 0),
            "https://localhost:" + str(self.backend.server_port),
            [DEVICE],
            ssl.create_default_context(),
        )
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            self.assertEqual(self.request(port=server.server_port)[0], 502)
            self.assertEqual(Backend.calls, [])
        finally:
            server.shutdown()
            server.server_close()
            thread.join()

    def test_insecure_configuration_rejected(self):
        for origin in ["http://localhost:8443", "https://example.com", "https://localhost/api"]:
            with self.assertRaises(ValueError):
                bridge.Server(("127.0.0.1", 0), origin, [DEVICE], self.context)
        with self.assertRaises(ValueError):
            bridge.Server(("0.0.0.0", 0), "https://localhost", [DEVICE], self.context)
        context = ssl._create_unverified_context()
        with self.assertRaises(ValueError):
            bridge.Server(("127.0.0.1", 0), "https://localhost", [DEVICE], context)

    def test_concurrency_is_bounded(self):
        # A separate listener avoids racing teardown of requests from other tests.
        server = bridge.Server(
            ("127.0.0.1", 0), "https://localhost:" + str(self.backend.server_port), [DEVICE], self.context
        )
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        sockets = []
        try:
            for _ in range(4):
                connection = socket.create_connection(("127.0.0.1", server.server_port), timeout=2)
                connection.sendall(b"POST / HTTP/1.1\r\n")
                sockets.append(connection)
            deadline = time.monotonic() + 2
            while server.slots._value and time.monotonic() < deadline:
                time.sleep(0.01)
            self.assertEqual(server.slots._value, 0)
            extra = socket.create_connection(("127.0.0.1", server.server_port), timeout=2)
            try:
                try:
                    self.assertEqual(extra.recv(1), b"")
                except ConnectionResetError:
                    pass
            finally:
                extra.close()
        finally:
            for connection in sockets:
                connection.close()
            server.shutdown()
            server.server_close()
            thread.join()


if __name__ == "__main__":
    unittest.main(verbosity=2)
