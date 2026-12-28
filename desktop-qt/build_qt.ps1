$ErrorActionPreference = "Stop"

$qtRoot   = "D:\Qt"
$qtKit    = Get-ChildItem -Path "$qtRoot\6.8.*\mingw_64" -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
if (-not $qtKit) { throw "Qt 6.8 mingw_64 not found under D:\Qt" }
$mingwBin = Get-ChildItem -Path "$qtRoot\Tools\mingw*\bin" -Directory -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
if (-not $mingwBin) { throw "Matching MinGW toolchain not found under D:\Qt\Tools" }

$qtDir    = $qtKit.FullName
$mingwDir = $mingwBin.FullName
$env:PATH = "$mingwDir;$qtDir\bin;$env:PATH"

$projDir  = $PSScriptRoot
$buildDir = Join-Path $projDir "build"
$distDir  = Join-Path $projDir "dist"

$ninjaExe = (Get-Command ninja.exe -ErrorAction Stop).Source
$cmakeExe = (Get-Command cmake.exe -ErrorAction Stop).Source

New-Item -ItemType Directory -Force -Path $buildDir, $distDir | Out-Null

Write-Host "Using Qt:    $qtDir"
Write-Host "Using MinGW: $mingwDir"
Write-Host "Using CMake: $cmakeExe"
Write-Host "Using Ninja: $ninjaExe"

& $cmakeExe -S $projDir -B $buildDir -G Ninja `
    -DCMAKE_BUILD_TYPE=Release `
    -DCMAKE_PREFIX_PATH="$qtDir" `
    -DCMAKE_C_COMPILER="$mingwDir\gcc.exe" `
    -DCMAKE_CXX_COMPILER="$mingwDir\g++.exe" `
    -DCMAKE_MAKE_PROGRAM="$ninjaExe"
if ($LASTEXITCODE -ne 0) { throw "CMake configure failed" }

& $cmakeExe --build $buildDir --parallel
if ($LASTEXITCODE -ne 0) { throw "CMake build failed" }

$exePath = Join-Path $distDir "KAIROPlayerQt.exe"
if (-not (Test-Path $exePath)) { throw "Expected binary missing: $exePath" }

Write-Host "Deploying Qt runtime with windeployqt..."
& "$qtDir\bin\windeployqt.exe" --release --no-translations --no-opengl-sw --compiler-runtime --qmldir "$projDir\qml" $exePath
if ($LASTEXITCODE -ne 0) { throw "windeployqt failed" }

$beforeFiles = Get-ChildItem $distDir -Recurse -File
$beforeDlls  = ($beforeFiles | Where-Object Extension -eq ".dll").Count
$beforeMb    = [math]::Round(($beforeFiles | Measure-Object Length -Sum).Sum / 1MB, 2)

# Prune unused QtQuick.Controls styles (app uses compile-time Basic exclusively)
$unusedStyleDirs = @("FluentWinUI3", "Fusion", "Imagine", "Material", "Universal", "Windows")
foreach ($sd in $unusedStyleDirs) {
    $p = Join-Path $distDir "qml\QtQuick\Controls\$sd"
    if (Test-Path $p) { Remove-Item -Recurse -Force $p }
}
$unusedDlls = @(
    "Qt6QuickControls2FluentWinUI3StyleImpl.dll",
    "Qt6QuickControls2Fusion.dll",
    "Qt6QuickControls2FusionStyleImpl.dll",
    "Qt6QuickControls2Imagine.dll",
    "Qt6QuickControls2ImagineStyleImpl.dll",
    "Qt6QuickControls2Material.dll",
    "Qt6QuickControls2MaterialStyleImpl.dll",
    "Qt6QuickControls2Universal.dll",
    "Qt6QuickControls2UniversalStyleImpl.dll",
    "Qt6QuickControls2WindowsStyleImpl.dll"
)
foreach ($d in $unusedDlls) {
    $dp = Join-Path $distDir $d
    if (Test-Path $dp) { Remove-Item -Force $dp }
}

$afterFiles = Get-ChildItem $distDir -Recurse -File
$afterDlls  = ($afterFiles | Where-Object Extension -eq ".dll").Count
$afterMb    = [math]::Round(($afterFiles | Measure-Object Length -Sum).Sum / 1MB, 2)

Write-Host "DIST PRUNED: $beforeMb MB ($beforeDlls DLLs) -> $afterMb MB ($afterDlls DLLs)"
Write-Host "SUCCESS: $exePath ($((Get-Item $exePath).Length) bytes)"
