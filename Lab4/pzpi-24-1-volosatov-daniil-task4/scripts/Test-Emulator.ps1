$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $project
if (-not (Test-Path build/leaktrack-emulator.exe)) {
    throw 'Run scripts/Build-Local.ps1 first.'
}
@(
    'set device 11111111-2222-4333-8444-555555555555',
    'set publish_ms 1000',
    'network off',
    'wait 1300',
    'input contact 1',
    'input humidity 95',
    'input level 25',
    'input flow 10',
    'wait 5100',
    'selftest',
    'lang uk',
    'status',
    'quit'
) | Set-Content -Encoding Ascii build/emulator-smoke.txt
# Decode redirected native bytes explicitly; Out-File cannot repair an earlier wrong decode.
$utf8 = New-Object System.Text.UTF8Encoding($false, $true)
$startInfo = New-Object System.Diagnostics.ProcessStartInfo
$startInfo.FileName = Join-Path $project 'build\leaktrack-emulator.exe'
$startInfo.WorkingDirectory = $project
$startInfo.Arguments = '--script build/emulator-smoke.txt'
$startInfo.UseShellExecute = $false
$startInfo.CreateNoWindow = $true
$startInfo.RedirectStandardOutput = $true
$startInfo.RedirectStandardError = $true
$startInfo.StandardOutputEncoding = $utf8
$startInfo.StandardErrorEncoding = $utf8
$process = New-Object System.Diagnostics.Process
$process.StartInfo = $startInfo
try {
    if (-not $process.Start()) {
        throw 'Emulator could not be started.'
    }
    # Drain both pipes concurrently so neither can block the native process.
    $stdoutTask = $process.StandardOutput.ReadToEndAsync()
    $stderrTask = $process.StandardError.ReadToEndAsync()
    $process.WaitForExit()
    [IO.File]::WriteAllText((Join-Path $project 'build/emulator-smoke.log'), $stdoutTask.Result, $utf8)
    [IO.File]::WriteAllText((Join-Path $project 'build/emulator-smoke.stderr.log'), $stderrTask.Result, $utf8)
    if ($process.ExitCode -ne 0) {
        throw 'Emulator exited unsuccessfully.'
    }
}
finally {
    $process.Dispose()
}
$lines = Get-Content build/emulator-smoke.log -Encoding UTF8
$rows = @($lines | Where-Object { $_.StartsWith('{') } | ForEach-Object { $_ | ConvertFrom-Json })
if ($rows.Count -lt 2) {
    throw 'Expected independent periodic measurement logs.'
}
if (-not ($rows | Where-Object {
    $_.leakSignal -and $_.humidity -gt 90 -and
    $_.waterLevel -gt 24 -and $_.flowRate -gt 5 -and $_.utcKnown
})) {
    throw 'Emergency scenario/UTC conversion failed.'
}
if (-not ($lines -match 'Self-test passed')) {
    throw 'Self-diagnostics did not pass.'
}
if (-not ($lines -match 'network=0')) {
    throw 'Network interruption was not observable.'
}
$ukLabel = ([string][char]0x0421) + [char]0x0442 + [char]0x0430 + [char]0x043D
if (-not ($lines -like "*$ukLabel*")) {
    throw 'Native Ukrainian UTF-8 output is invalid.'
}
Write-Host 'PASS native sampling, emergency inputs, UTC, offline queue, UTF-8 output and local logger smoke scenario.'
