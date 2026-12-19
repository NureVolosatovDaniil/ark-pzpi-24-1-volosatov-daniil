# ESP32 HTTPS diagnostics

Build and export using the [README commands](../README.md#build-and-run). The source export uses the online compiler's Arduino/ESP-IDF versions; it is not necessarily identical to the local PlatformIO binary. For a reproducible crash investigation, upload `dist/wokwi/firmware-merged.bin` through Wokwi's custom-firmware menu and retain the accompanying `firmware.elf` and `firmware.sha256` from that exact export.

## Scheduling and initialization

The HTTPS worker stays on CPU 0 at idle priority, with preemption and equal-priority time slicing required at compile time. This allows IDLE0 to run even when a synchronous TLS crypto call remains CPU-bound. A delay only after `POST()` cannot provide that guarantee. Wi-Fi/network system tasks retain their higher priorities; acquisition and alarms remain in the Arduino loop on the other core. Watchdog configuration and the existing five-second transport/handshake timeouts are unchanged.

The engine uses static storage and is constructed in `setup()` before starting the worker. HTTPS holds no engine/trust mutex during network operations and does not write Serial. The loop emits diagnostic lines only when its Serial buffer has sufficient space. Allocation failure while copying a request leaves it retryable; C++ allocation failures in the worker are reported and backed off. These safeguards do not establish that an earlier corrupted-stack/null-write panic was caused by the engine or allocation failure.

## Read the output

Boot output includes Arduino/IDF versions, full ELF SHA-256, worker core/priority, the 16 KiB stack allocation, and scheduler settings. Retain the whole banner.

| Field | Meaning |
|---|---|
| `State ... network=0` | No successful HTTP-level reachability established, or explicit offline/Wi-Fi loss; not a direct Wi-Fi status |
| `clock=1` | Valid UTC is available; UDP/SNTP success does not prove HTTPS succeeds |
| `net wifi` | Actual current Wi-Fi connection flag |
| `phase` | 0 = idle/completed, 1 = client preparation, 2 = synchronous HTTPS POST including connect/handshake/response |
| `age_ms` | Elapsed time in the reported phase; a long phase 2 identifies the blocked operation, not its exact TLS subroutine |
| `http` | Last completed normalized HTTP status; zero means no HTTP response |
| `transport` | Raw HTTPClient result, including negative transport errors; for example -1 connect failure, -8 insufficient RAM, -11 read timeout |
| `tls` | Numeric TLS client error captured after POST; zero does not prove a successful TLS exchange if no HTTP response arrived |
| `oom` | A caught C++ allocation failure during the last attempted work acquisition/request |
| `heap` / `largest` | Current free heap / largest free 8-bit-capable heap block, in bytes |
| `min_heap` | Global minimum free heap since boot, not a per-request allocation measurement |
| `stack_free` | HTTPS task's minimum unused stack since creation, in bytes for ESP-IDF; zero also represents an unavailable worker handle |

Memory/status lines alternate approximately once per second and can be skipped while Serial is full. Values are diagnostic snapshots. They contain no key, request header or payload. HTTP errors preserve the existing FIFO, retry/backoff, identifier and timestamp rules. A failed worker creation is explicitly logged; sampling still runs.

## Reproduction and evidence

1. Start the already verified backend/gateway/tunnel; use a disposable device key.
2. Load a fresh full export (or preferably its merged binary), configure UUID/key/origin and wait for `clock=1`.
3. Keep the simulation running through several complete attempts. Confirm `net http=201` or 200 and increasing `State ... accepted`. Continue exercising the inputs; verify sampling and local alarm changes during phase 2.
4. Exercise `network off/on` and confirm queue recovery. Do not restart during that RAM-queue test.
5. If delivery fails or a panic recurs, collect the boot banner, approximately 30 seconds of `net`/`State` output before failure, full PC/register/backtrace output, and printed ELF hash. State whether source or merged binary was used. Redact keys, input containing keys and personal data.

Never symbolize addresses using an ELF with a different SHA-256. A corrupted backtrace cannot establish a source line by itself. With a matching local export, use the toolchain's `xtensa-esp-elf-addr2line` against `dist/wokwi/firmware.elf` and the instruction addresses (not the stack addresses). Do not use the backend's successful PowerShell ingestion tests as proof of the firmware TLS path.

Certificate/hostname verification, the device key header, and redirect rejection remain enabled. Do not disable watchdogs, extend timeouts or use insecure TLS as a diagnostic workaround. A successful build or host-side concurrency test does not verify ESP32 scheduling, TLS latency, runtime peak memory or live Wokwi delivery.
