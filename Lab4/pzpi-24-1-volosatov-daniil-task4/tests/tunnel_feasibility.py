"""Opt-in external tunnel check using an isolated HTTPS stub, never the Lab3 database."""

import importlib.util
import json
import re
import subprocess
import time
import urllib.error
import urllib.request
from pathlib import Path
from contextlib import ExitStack

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("fixture", ROOT / "tests/test_gateway.py")
fixture = importlib.util.module_from_spec(spec)
spec.loader.exec_module(fixture)


def wait_for_origin(process, log):
    origin = None
    deadline = time.monotonic() + 70
    while time.monotonic() < deadline:
        text = log.read_text(encoding="utf-8", errors="replace")
        match = re.search(r"https://[a-z0-9-]+\.trycloudflare\.com", text)
        if match:
            origin = match[0]
            break
        if process.poll() is not None:
            raise RuntimeError("cloudflared exited; see build/tunnel-feasibility.log")
        time.sleep(0.5)
    if not origin:
        raise RuntimeError("No Quick Tunnel URL within 70 seconds")
    return origin


def verify_gateway(origin):
    fixture.Backend.calls = []
    fixture.Backend.status = 201
    deadline = time.monotonic() + 40
    while True:
        try:
            request = urllib.request.Request(
                origin + fixture.ROUTE,
                fixture.BODY,
                headers={"Content-Type": "application/json", "X-Device-Key": fixture.KEY},
                method="POST",
            )
            with urllib.request.urlopen(request, timeout=10) as response:
                assert response.status == 201
                response.read(65536)
            break
        except (OSError, AssertionError):
            if time.monotonic() > deadline:
                raise
            time.sleep(1)
    assert fixture.Backend.calls[-1] == (fixture.ROUTE, fixture.BODY, fixture.KEY)
    request = urllib.request.Request(
        origin + "/api/v1/auth/login",
        b"{}",
        headers={"Content-Type": "application/json", "X-Device-Key": fixture.KEY},
        method="POST",
    )
    try:
        urllib.request.urlopen(request, timeout=10)
        raise AssertionError("Administrative route leaked")
    except urllib.error.HTTPError as error:
        assert error.code == 404
    print("PASS public HTTPS -> Quick Tunnel -> restricted gateway -> verified local HTTPS stub", flush=True)


def verify_native_client(origin):
    fixture.Backend.calls = []
    script = ROOT / "build/native-tunnel.txt"
    script.write_text(
        "set device "
        + fixture.DEVICE
        + "\nset api "
        + origin
        + "\nset key "
        + fixture.KEY
        + "\nset publish_ms 1000\nwait 7000\nstatus\nquit\n",
        encoding="ascii",
    )
    result = subprocess.run(
        [str(ROOT / "build/leaktrack-emulator.exe"), "--script", str(script)],
        cwd=ROOT,
        capture_output=True,
        timeout=35,
    )
    (ROOT / "build/native-tunnel.log").write_bytes(result.stdout + result.stderr)
    assert result.returncode == 0
    assert fixture.Backend.calls, "Windows emulator did not reach isolated HTTPS stub"
    assert b"HTTP / network: 201" in result.stdout
    for path, body, key in fixture.Backend.calls:
        data = json.loads(body)
        assert path == fixture.ROUTE and key == fixture.KEY and data["measuredAt"].endswith("Z")
    print(
        "PASS native C++ WinHTTP verified public HTTPS ingestion through tunnel to isolated stub; requests="
        + str(len(fixture.Backend.calls)),
        flush=True,
    )
    print("Lab3/PostgreSQL and Wokwi simulation NOT tested by this fixture.", flush=True)


def stop_tunnel(process):
    process.terminate()
    try:
        process.wait(timeout=10)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait(timeout=5)


def main():
    tool = ROOT / ".tools/cloudflared.exe"
    if not tool.exists():
        raise SystemExit("Install cloudflared in .tools first (README).")

    with ExitStack() as cleanup:
        fixture.GatewayTests.setUpClass()
        cleanup.callback(fixture.GatewayTests.tearDownClass)
        log = ROOT / "build/tunnel-feasibility.log"
        config = ROOT / "build/quick-tunnel.yml"
        config.write_text("{}\n", encoding="utf-8")
        handle = cleanup.enter_context(log.open("wb"))
        process = subprocess.Popen(
            [
                str(tool),
                "tunnel",
                "--config",
                str(config),
                "--no-autoupdate",
                "--protocol",
                "http2",
                "--metrics",
                "127.0.0.1:0",
                "--url",
                "http://127.0.0.1:" + str(fixture.GatewayTests.server.server_port),
            ],
            stdout=handle,
            stderr=subprocess.STDOUT,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        cleanup.callback(stop_tunnel, process)
        origin = wait_for_origin(process, log)
        verify_gateway(origin)
        verify_native_client(origin)


if __name__ == "__main__":
    main()
