$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
$destination = Join-Path $project 'dist\wokwi'
New-Item -ItemType Directory -Force $destination | Out-Null
Copy-Item -LiteralPath (Join-Path $project 'firmware\main.cpp') -Destination (Join-Path $destination 'Firmware.h')
'#include "Firmware.h"' | Set-Content -Encoding Ascii (Join-Path $destination 'sketch.ino')
Get-ChildItem -LiteralPath (Join-Path $project 'core') -Filter '*.h' | ForEach-Object {
    Copy-Item -LiteralPath $_.FullName -Destination $destination
}
foreach ($file in @('certs\TrustAnchors.h', 'diagram.json', 'libraries.txt')) {
    Copy-Item -LiteralPath (Join-Path $project $file) -Destination $destination
}
Write-Host "Upload all eleven source/configuration files from $destination to a blank ESP32 Wokwi Online project."

$tool = Join-Path $project '.platformio\packages\tool-esptool\esptool.exe'
if ((Test-Path -LiteralPath $tool) -and (Test-Path (Join-Path $project '.pio\build\esp32\firmware.bin'))) {
    $mergeArguments = @(
        '--chip', 'esp32', 'merge-bin',
        '-o', (Join-Path $destination 'firmware-merged.bin'),
        '--flash-mode', 'dio', '--flash-size', '4MB', '--flash-freq', '40m',
        '0x1000', (Join-Path $project '.pio\build\esp32\bootloader.bin'),
        '0x8000', (Join-Path $project '.pio\build\esp32\partitions.bin'),
        '0xe000', (Join-Path $project '.platformio\packages\framework-arduinoespressif32\tools\partitions\boot_app0.bin'),
        '0x10000', (Join-Path $project '.pio\build\esp32\firmware.bin')
    )
    & $tool @mergeArguments
    if ($LASTEXITCODE -ne 0) {
        throw 'Merged firmware creation failed.'
    }
    $elf = Join-Path $project '.pio\build\esp32\firmware.elf'
    Copy-Item -LiteralPath $elf -Destination (Join-Path $destination 'firmware.elf')
    $elfHash = (Get-FileHash -LiteralPath $elf -Algorithm SHA256).Hash.ToLowerInvariant()
    "$elfHash  firmware.elf" | Set-Content -Encoding Ascii (Join-Path $destination 'firmware.sha256')
    Write-Host "Matching ELF SHA256: $elfHash"
    Write-Host 'Custom firmware alternative: upload firmware-merged.bin through the Wokwi Online F1 menu.'
}
