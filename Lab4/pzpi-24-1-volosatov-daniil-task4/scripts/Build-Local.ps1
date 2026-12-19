param([switch]$TestsOnly)
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $project
New-Item -ItemType Directory -Force build, var | Out-Null
$vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
if (-not (Test-Path -LiteralPath $vswhere)) {
    throw 'Install Visual Studio Build Tools with Desktop development with C++.'
}
$installation = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
if (-not $installation) {
    throw 'MSVC C++ tools were not found.'
}
$vcvars = Join-Path $installation 'VC\Auxiliary\Build\vcvars64.bat'
$compileTests = @(
    'cl /nologo /std:c++17 /EHsc /utf-8 /W4 /Icore'
    'tests\core_tests.cpp'
    '/Febuild\core-tests.exe /Fobuild\core-tests.obj'
) -join ' '
@(
    "@echo off"
    "call `"$vcvars`" >nul"
    "if errorlevel 1 exit /b 1"
    $compileTests
) | Set-Content -Encoding Ascii build/compile-tests.cmd
& $env:ComSpec /d /c build\compile-tests.cmd
if ($LASTEXITCODE -ne 0) {
    throw 'Core test compilation failed.'
}
& .\build\core-tests.exe
if ($LASTEXITCODE -ne 0) {
    throw 'Core tests failed.'
}
$compileAllocation = @(
    'cl /nologo /std:c++17 /EHsc /utf-8 /W4 /Icore'
    'tests\allocation_tests.cpp'
    '/Febuild\allocation-tests.exe /Fobuild\allocation-tests.obj'
) -join ' '
@(
    '@echo off'
    "call `"$vcvars`" >nul"
    'if errorlevel 1 exit /b 1'
    $compileAllocation
) | Set-Content -Encoding Ascii build/compile-allocation.cmd
& $env:ComSpec /d /c build\compile-allocation.cmd
if ($LASTEXITCODE -ne 0) { throw 'Allocation test compilation failed.' }
& .\build\allocation-tests.exe
if ($LASTEXITCODE -ne 0) { throw 'Allocation recovery test failed.' }
if (-not $TestsOnly) {
    $compileEmulator = @(
        'cl /nologo /std:c++17 /EHsc /utf-8 /W4 /Icore'
        'emulator\main.cpp'
        '/Febuild\leaktrack-emulator.exe /Fobuild\emulator.obj winhttp.lib'
    ) -join ' '
    @(
        "@echo off"
        "call `"$vcvars`" >nul"
        "if errorlevel 1 exit /b 1"
        $compileEmulator
    ) | Set-Content -Encoding Ascii build/compile-emulator.cmd
    & $env:ComSpec /d /c build\compile-emulator.cmd
    if ($LASTEXITCODE -ne 0) {
        throw 'Emulator compilation failed.'
    }
}
