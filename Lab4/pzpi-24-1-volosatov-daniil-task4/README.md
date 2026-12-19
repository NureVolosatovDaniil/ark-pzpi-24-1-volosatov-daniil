# LeakTrack IoT client

A Windows C++ sensor emulator and ESP32 firmware for LeakTrack. Both share measurement processing, runtime configuration, a bounded event queue and retry logic. The native emulator is the primary local execution path; Wokwi provides hardware visualization.

## Requirements

- Windows with Visual Studio C++ Build Tools for the native WinHTTP client (C++17).
- Python 3.12+ and PlatformIO Core 6.1.19 for firmware builds.
- Espressif32 platform 9.0.0 / Arduino ESP32 4.0.0, pinned in `platformio.ini` (C++20).
- OpenSSL on PATH for gateway TLS tests; the standard Git for Windows installation is also detected.
- A running LeakTrack HTTPS backend and provisioned device for live delivery.
- Cloudflared and a free Wokwi account/project for optional remote visualization.

The gateway uses the Python standard library. Firmware uses bundled Arduino libraries. No additional Arduino libraries are required.

## Structure

```text
core/          Shared configuration, measurements, events and synchronized engine
emulator/      Windows inputs, WinHTTP transport and file logging
firmware/      ESP32 GPIO, Wi-Fi, SNTP and HTTPS adapter
certs/         Public CA certificates
gateway/      Restricted local HTTPS bridge
scripts/      Build, export, provisioning and verification utilities
tests/        Core, gateway TLS and utility regression tests
diagram.json  Complete Wokwi circuit
docs/         Supplementary backend integration instructions
```

`core/LeakTrack.h` is the shared entry point. Platform adapters handle I/O; the backend owns incident detection and lifecycle decisions.

## Build and run

From the repository root:

```powershell
Set-Location ./Lab4/pzpi-24-1-volosatov-daniil-task4
powershell -NoProfile -ExecutionPolicy Bypass -File ./scripts/Build-Local.ps1
./build/leaktrack-emulator.exe
```

The build script discovers MSVC through `vswhere`. Native output is written to `build/`; measurement logs are appended to `var/measurements.jsonl`.

Build firmware and generate the Wokwi package:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File ./scripts/Setup-PlatformIO.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File ./scripts/Export-Wokwi.ps1
```

Tools and caches remain local to the project. Optional CMake configuration is available through `CMakeLists.txt`.

## Runtime configuration

Commands use fixed English identifiers; diagnostic language is selected with `lang en` or `lang uk`.

```text
set device <device-uuid>
set api https://localhost:8443
key
config
status
```

The native `key` command reads a hidden key. In Wokwi, use `set key <disposable-key>`; the simulator input UI may display it. Keys must contain 32?72 printable ASCII characters without spaces. The HTTPS origin must have no trailing slash, path or query. Pending events prevent a device-identity change.

| Setting | Default | Meaning |
|---|---:|---|
| `sample_ms` | 100 | Acquisition interval; 20?5000 ms, no greater than publish interval |
| `publish_ms` | 5000 | Event interval; 1000?3600000 ms |
| `window` | 5 | Analogue averaging window; 1?32 samples |
| `debounce_ms` | 30 | Contact stability interval; 1?1000 ms |
| `level_scale_mm` | 100 | Positive full-scale level in millimetres |
| `pulses_per_litre` | 450 | Flow calibration; 1?1000000 pulses/L |
| `humidity_alarm` | 80 | Humidity threshold, 0?100% |
| `level_alarm_mm` | 10 | Level threshold, 0?full scale |
| `flow_alarm_lpm` | 5 | Nonnegative flow threshold |

Use `set <setting> <value>` to change a setting. Level scale and flow values are limited to 9,999,999. Configuration is validated before application. `config` never displays the key.

Native input examples:

```text
input contact 1
input humidity 95
input level 25
input flow 10
network off
logs
network on
selftest
quit
```

`network off/on` also works in firmware without stopping monitoring. `resume` clears a transmission pause; `discard pending` explicitly discards queued events except in-flight work and records losses. Native `wait <ms>` and `--script <path>` support scripted demonstrations.

## Measurement processing

- Humidity: `100 ? ADC / 4095`; level: `level_scale_mm ? ADC / 4095`.
- Analogue channels use the mean of the latest N samples, with a partial startup window.
- Flow: `60000 ? pulses / (pulses_per_litre ? elapsed_ms)`, in L/min.
- Local alarm: contact OR humidity ? threshold OR level ? threshold OR flow ? threshold.

Inputs are simulated, and calibration defaults do not establish physical accuracy. Flow uses pulse counts and actual elapsed time over a rolling five-second window (whole acquisition intervals). Startup uses the available duration; calibration changes and invalid intervals reset the window. At 450 pulses/L, five-second pulse quantization is about 0.027 L/min. Flow changes take up to about five seconds to settle, including flow-based alarms at the default sampling interval; thresholds are unchanged. Values within one pulse of an alarm threshold can straddle it. Water level is expressed in **millimetres**, humidity in percent and flow in litres/minute. The backend decimal `waterLevel` contract has no explicit unit annotation; use millimetres for matching rule thresholds.

Events use UTC and unique boot-token/sequence identifiers. ESP32 waits for SNTP before sending; pre-sync timestamps are reconstructed within the same boot. Retries preserve sealed payloads. The 100-event FIFO discards the oldest non-in-flight event on overflow and counts the loss.

A separate 100-entry RAM log retains measurements after acknowledgement. Native JSONL logging survives restart, but pending events, configuration and RAM logs do not; file logs are not automatically replayed or rotated. Self-diagnostics check numerical validity and logging, not physical sensor health or backend availability.

## ESP32 and Wokwi

| Function | GPIO |
|---|---:|
| Contact switch, active LOW | 27 |
| Humidity / level potentiometers (ADC1) | 34 / 35 |
| Flow pulse input | 25 |
| Green / red LEDs, 220 ? resistors | 18 / 19 |
| Self-test button, pull-up | 26 |

`diagram.json` includes all wiring. `flowEnable` selects zero flow or a clock; `flowRate` selects 7.5/75 Hz, approximately 1/10 L/min with default calibration. Both switches and potentiometers can be changed while running.

LED priority: solid red for emergency, fast red blink for fault, alternating red/green for network unavailability, otherwise solid green. Console flags expose simultaneous conditions.

Export to `dist/wokwi/`, then copy all eleven source/configuration files into a [new ESP32 Wokwi project](https://wokwi.com/projects/new/esp32): `sketch.ino`, `Firmware.h`, all six core headers, `TrustAnchors.h`, `diagram.json`, and `libraries.txt`.

Alternatively, use **F1 ? Upload Firmware and Start Simulation** with the generated `firmware-merged.bin`. The firmware uses `Wokwi-GUEST` and outbound public HTTPS; no paid private gateway is needed. Browser compilation/simulation remains unverified.

## Backend and HTTPS tunnel

The client sends `POST /api/v1/iot/devices/{deviceId}/readings` with `X-Device-Key`. The body contains `eventIdentifier`, `measuredAt`, `leakSignal`, `humidity`, `waterLevel` and `flowRate`. New/identical events return 201/200; conflicting duplicates return 409.

The native emulator can connect directly to a trusted local HTTPS backend. Wokwi uses:

```text
ESP32 ? public HTTPS tunnel ? restricted loopback gateway ? verified backend HTTPS
```

After provisioning a disposable device and exporting the backend's public CA certificate, run these in separate terminals from this project directory:

```powershell
./.venv/Scripts/python.exe ./gateway/gateway.py --upstream https://localhost:8443 --ca-file ./var/backend-public.pem --device '<device-uuid>' --port 8787
```

```powershell
'{}' | Set-Content -Encoding Ascii ./var/quick-tunnel.yml
cloudflared tunnel --config ./var/quick-tunnel.yml --url http://127.0.0.1:8787 --metrics 127.0.0.1:0 --no-autoupdate
```

Set the client API origin to the resulting HTTPS hostname. The gateway forwards only the allowlisted device's ingestion POST, with bounded requests, connections and timeouts. Never tunnel the entire backend.

See [backend integration](docs/Integration.md) for database prerequisites, certificate trust, provisioning, credential rotation and HTTP/SQL verification. Backend reference files remain in the [Lab3 project](../../Lab3/pzpi-24-1-volosatov-daniil-task3/).

## Tests

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File ./scripts/Build-Local.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File ./scripts/Test-Emulator.ps1
./.venv/Scripts/python.exe -m unittest discover -s ./tests -p 'test_*.py' -v
```

The smoke script explicitly decodes native stdout/stderr as UTF-8 and works independently of terminal code pages in Windows PowerShell 5.1 and PowerShell 7.

The native build also runs an isolated allocation-failure regression executable. Tests cover shared processing, configuration, buffering/retry, native offline operation, gateway restrictions and isolated TLS fixtures. They do not prove live backend persistence or Wokwi connectivity. The opt-in `tests/tunnel_feasibility.py` opens a temporary tunnel to a synthetic HTTPS fixture; it is excluded from normal discovery.

## Firmware diagnostics

The firmware prints its ELF hash, network phase, transport/TLS errors and live heap/stack measurements. `network=0` is distinct from Wi-Fi and UTC readiness. See [ESP32 HTTPS diagnostics](docs/FirmwareDiagnostics.md) for scheduling, matching-symbol crash analysis and the exact runtime evidence to collect. The exporter retains the matching ELF and checksum alongside the merged image.

## Security and limitations

- Never commit device keys, passwords or private keys, or publish a configured simulator. Use disposable credentials on a dedicated test backend.
- Keep certificate and hostname verification enabled. Native HTTPS uses Windows trust; firmware uses bundled public roots. A different deployment may require updated CA material through `trust begin` / PEM / `trust end`.
- HTTP 200/201 acknowledges an event. Network failures, 408/429 and 5xx retry with bounded backoff. Authentication/configuration failures pause transmission; permanent payload failures are recorded and rejected. Redirects are not followed.
- Correct UTC and trusted certificates are prerequisites. An in-flight request may finish after `network off`.
- Live backend/PostgreSQL delivery, public tunnel delivery and Wokwi execution require manual verification. The provisioning helper creates one zone/device; the three-device workload and response-time targets remain unverified.
