"""Loopback-only, one-route development bridge. No credentials are logged."""

import argparse
import http.client
import json
import re
import ssl
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

ROUTE = re.compile(
    r"/api/v1/iot/devices/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})/readings"
)
MAX_BODY = 4096
MAX_RESPONSE = 65536
IO_TIMEOUT_SECONDS = 5
MAX_CONNECTIONS = 4


def reject_nonfinite_constant(_):
    raise ValueError("Nonfinite JSON numbers are not accepted")


class Server(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, upstream, devices, context):
        if address[0] != "127.0.0.1":
            raise ValueError("Gateway must bind to 127.0.0.1")
        parsed = urlsplit(upstream)
        if (
            parsed.scheme != "https"
            or parsed.hostname not in ("localhost", "127.0.0.1", "::1")
            or parsed.path not in ("", "/")
            or parsed.query
            or parsed.fragment
            or parsed.username is not None
        ):
            raise ValueError("Upstream must be an HTTPS loopback origin")
        port = parsed.port or 443
        if not devices or any(not ROUTE.fullmatch("/api/v1/iot/devices/" + d + "/readings") for d in devices):
            raise ValueError("At least one valid device UUID is required")
        if context.verify_mode != ssl.CERT_REQUIRED or not context.check_hostname:
            raise ValueError("Certificate and hostname verification are required")
        self.upstream = (parsed.hostname, port)
        self.devices = {d.lower() for d in devices}
        self.context = context
        self.slots = threading.BoundedSemaphore(MAX_CONNECTIONS)
        super().__init__(address, Handler)

    def process_request(self, request, client_address):
        if not self.slots.acquire(blocking=False):
            request.close()
            return
        try:
            super().process_request(request, client_address)
        except BaseException:
            self.slots.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.slots.release()

    def handle_error(self, request, client_address):
        pass  # Default tracebacks can include untrusted request details.


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    server_version = "LeakTrackBridge"
    sys_version = ""

    def setup(self):
        super().setup()
        self.connection.settimeout(IO_TIMEOUT_SECONDS)

    def log_message(self, *_):
        pass

    def reply(self, status, body=b'{"error":"gateway request rejected"}', content_type="application/json"):
        self.close_connection = True
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Connection", "close")
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def do_POST(self):
        match = ROUTE.fullmatch(self.path)
        if not match or match[1].lower() not in self.server.devices:
            self.reply(404)
            return
        if self.headers.get_all("Transfer-Encoding") or self.headers.get_all("Expect"):
            self.reply(400)
            return
        lengths = self.headers.get_all("Content-Length", [])
        if len(lengths) != 1 or len(lengths[0]) > 4 or not lengths[0].isdigit():
            self.reply(411)
            return
        length = int(lengths[0])
        if not 0 < length <= MAX_BODY:
            self.reply(413)
            return
        keys = self.headers.get_all("X-Device-Key", [])
        if (
            len(keys) != 1
            or not 32 <= len(keys[0]) <= 72
            or any(ord(c) < 33 or ord(c) > 126 for c in keys[0])
        ):
            self.reply(401)
            return
        types = self.headers.get_all("Content-Type", [])
        if len(types) != 1 or types[0].lower() != "application/json":
            self.reply(415)
            return
        try:
            body = self.rfile.read(length)
            if len(body) != length:
                self.reply(400)
                return
            value = json.loads(body.decode("utf-8"), parse_constant=reject_nonfinite_constant)
            if not isinstance(value, dict):
                raise ValueError()
        except TimeoutError:
            self.reply(408)
            return
        except (ValueError, UnicodeError, RecursionError):
            self.reply(400)
            return
        connection = http.client.HTTPSConnection(
            *self.server.upstream, timeout=IO_TIMEOUT_SECONDS, context=self.server.context
        )
        try:
            connection.request(
                "POST", self.path, body, {"Content-Type": "application/json", "X-Device-Key": keys[0]}
            )
            response = connection.getresponse()
            data = response.read(MAX_RESPONSE + 1)
            if len(data) > MAX_RESPONSE or response.status < 200 or response.status >= 600:
                self.reply(502)
                return
            # Redirects are returned, never followed; cookies and other backend headers are not exposed.
            self.reply(response.status, data)
        except (OSError, http.client.HTTPException):
            self.reply(502, b'{"error":"verified upstream unavailable"}')
        finally:
            connection.close()

    def forbidden(self):
        self.reply(405 if ROUTE.fullmatch(self.path) else 404)

    do_GET = do_PUT = do_PATCH = do_DELETE = do_HEAD = do_OPTIONS = do_TRACE = do_CONNECT = forbidden

    def handle_expect_100(self):
        self.reply(417)
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True)
    parser.add_argument(
        "--ca-file", required=True, help="Public local backend CA/certificate, never a private key"
    )
    parser.add_argument("--device", action="append", required=True)
    parser.add_argument("--port", type=int, default=8787)
    args = parser.parse_args()
    context = ssl.create_default_context(cafile=args.ca_file)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    server = Server(("127.0.0.1", args.port), args.upstream, args.device, context)
    print("Restricted loopback bridge ready; request/header logging disabled.", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
