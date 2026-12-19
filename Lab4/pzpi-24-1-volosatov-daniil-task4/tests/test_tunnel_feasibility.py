"""Offline regression coverage for optional tunnel-tool startup cleanup."""

import importlib.util
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("tunnel_check", ROOT / "tests/tunnel_feasibility.py")
tunnel_check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(tunnel_check)


class TunnelCleanupTests(unittest.TestCase):
    def test_launch_failure_closes_log_and_stops_fixture(self):
        (ROOT / "build").mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="tunnel-cleanup-", dir=ROOT / "build") as directory:
            temporary = Path(directory)
            (temporary / ".tools").mkdir()
            (temporary / "build").mkdir()
            (temporary / ".tools/cloudflared.exe").touch()
            fixture = tunnel_check.fixture.GatewayTests
            with (
                patch.object(tunnel_check, "ROOT", temporary),
                patch.object(fixture, "setUpClass") as start,
                patch.object(fixture, "tearDownClass") as stop,
                patch.object(fixture, "server", SimpleNamespace(server_port=8787), create=True),
                patch.object(
                    tunnel_check.subprocess, "Popen", side_effect=OSError("synthetic launch failure")
                ),
            ):
                with self.assertRaisesRegex(OSError, "synthetic launch failure"):
                    tunnel_check.main()
                start.assert_called_once_with()
                stop.assert_called_once_with()
            # Windows refuses this rename if the failed launch left its log handle open.
            (temporary / "build/tunnel-feasibility.log").rename(temporary / "build/closed.log")


if __name__ == "__main__":
    unittest.main()
