$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $project
$env:PIP_CACHE_DIR = Join-Path $project '.cache\pip'
if (-not (Test-Path .venv\Scripts\python.exe)) {
    py -3 -m venv .venv
    if ($LASTEXITCODE -ne 0) {
        throw 'Install Python 3.12 or newer with the Python launcher.'
    }
}
& .\.venv\Scripts\python.exe -m pip install platformio==6.1.19
if ($LASTEXITCODE -ne 0) {
    throw 'PlatformIO installation failed.'
}
$env:PLATFORMIO_CORE_DIR = Join-Path $project '.platformio'
$env:PLATFORMIO_SETTING_ENABLE_TELEMETRY = 'no'
& .\.venv\Scripts\python.exe -m platformio run
if ($LASTEXITCODE -ne 0) {
    throw 'ESP32 compilation failed.'
}
