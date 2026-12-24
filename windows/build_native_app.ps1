param(
    [ValidateSet("x64", "arm64")]
    [string]$Arch = "x64"
)

$ErrorActionPreference = "Stop"

$nativeRoot = $PSScriptRoot
$repoRoot   = Split-Path $nativeRoot -Parent
$androidCpp = Join-Path $repoRoot "android\app\src\main\cpp"
$compatDir  = Join-Path $nativeRoot "include_compat"

if ($Arch -eq "x64") {
    $gppCmd = Get-Command "g++.exe" -ErrorAction SilentlyContinue
    if ($gppCmd) {
        $mingwBin = Split-Path $gppCmd.Source -Parent
    } else {
        $wingetPkgs = Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages"
        $gpp = Get-ChildItem -Path $wingetPkgs -Filter "g++.exe" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
        if (-not $gpp) { throw "No se encontró g++.exe (MinGW-w64 x64) en PATH ni en WinGet Packages." }
        $mingwBin = $gpp.DirectoryName
    }
    $env:PATH = "$mingwBin;$env:PATH"
    $gcc     = Join-Path $mingwBin "gcc.exe"
    $gppExe  = Join-Path $mingwBin "g++.exe"
    $windres = Join-Path $mingwBin "windres.exe"
} else {
    $gppCmd = Get-Command "aarch64-w64-mingw32-g++.exe" -ErrorAction SilentlyContinue
    if (-not $gppCmd) { throw "No se encontró aarch64-w64-mingw32-g++.exe en PATH para compilación Windows ARM64." }
    $gcc     = (Get-Command "aarch64-w64-mingw32-gcc.exe").Source
    $gppExe  = $gppCmd.Source
    $wrCmd   = Get-Command "aarch64-w64-mingw32-windres.exe" -ErrorAction SilentlyContinue
    $windres = if ($wrCmd) { $wrCmd.Source } else { "" }
}

$objDir  = Join-Path $nativeRoot "build_obj_$Arch"
$distDir = if ($Arch -eq "x64") { Join-Path $nativeRoot "dist" } else { Join-Path $nativeRoot "dist_$Arch" }
$uiDist  = Join-Path $distDir "ui"

New-Item -ItemType Directory -Force -Path $objDir, $distDir, $uiDist | Out-Null

$compatHeader = Join-Path $compatDir "win_posix_compat.h"

$incFlags = @(
    "-I$nativeRoot\src",
    "-I$nativeRoot\third_party",
    "-I$nativeRoot\third_party\sqlite3",
    "-I$nativeRoot\third_party\webview2\build\native\include",
    "-I$compatDir",
    "-I$androidCpp",
    "-I$androidCpp\audio",
    "-I$androidCpp\dsd",
    "-I$androidCpp\third_party",
    "-I$androidCpp\third_party\dstdec"
)

# 1. Decodificador DST Lossless (C11)
$cSources = @(
    "$androidCpp\third_party\dstdec\ccp_calc.c",
    "$androidCpp\third_party\dstdec\dst_ac.c",
    "$androidCpp\third_party\dstdec\dst_data.c",
    "$androidCpp\third_party\dstdec\dst_fram.c",
    "$androidCpp\third_party\dstdec\dst_init.c",
    "$androidCpp\third_party\dstdec\unpack_dst.c"
)

$sseFlags = if ($Arch -eq "x64") { @() } else { @("-DNO_SSE2=1") }

$objs = @()
foreach ($src in $cSources) {
    $name = [IO.Path]::GetFileNameWithoutExtension($src)
    $obj = Join-Path $objDir "$name.o"
    if (-not (Test-Path $obj) -or (Get-Item $src).LastWriteTime -gt (Get-Item $obj).LastWriteTime) {
        Write-Host "CC  [$Arch] $name.c"
        & $gcc -std=c11 -O3 -flto -fno-math-errno -fno-trapping-math $sseFlags $incFlags -c $src -o $obj
        if ($LASTEXITCODE -ne 0) { throw "Failed compiling $src" }
    }
    $objs += $obj
}

# 1b. SQLite 3 Amalgamation (FTS5, WAL, sin -flto para enlace rápido)
$sqliteSrc = "$nativeRoot\third_party\sqlite3\sqlite3.c"
$sqliteObj = Join-Path $objDir "sqlite3.o"
if (-not (Test-Path $sqliteObj) -or (Get-Item $sqliteSrc).LastWriteTime -gt (Get-Item $sqliteObj).LastWriteTime) {
    Write-Host "CC  [$Arch] sqlite3.c"
    & $gcc -std=c11 -O3 -fno-math-errno -fno-trapping-math `
        -DSQLITE_ENABLE_FTS5 -DSQLITE_THREADSAFE=1 -DSQLITE_OMIT_LOAD_EXTENSION `
        -DSQLITE_DEFAULT_MEMSTATUS=0 -DSQLITE_DEFAULT_WAL_SYNCHRONOUS=1 `
        -Wno-unused-parameter -Wno-unused-variable -Wno-implicit-fallthrough `
        -c $sqliteSrc -o $sqliteObj
    if ($LASTEXITCODE -ne 0) { throw "Failed compiling $sqliteSrc" }
}
$objs += $sqliteObj

# 2. Motor C++20 completo (DSD/SACD/FLAC/EQ + WASAPI/ASIO + Library + HTTP/UDP Connect + Win32 WebView2)
$cppSources = @(
    "$androidCpp\audio\parametric_eq.cpp",
    "$androidCpp\dsd\dsf_reader.cpp",
    "$androidCpp\dsd\dff_reader.cpp",
    "$androidCpp\dsd\sacd_iso_reader.cpp",
    "$androidCpp\dsd\dop_packer.cpp",
    "$nativeRoot\src\desktop_logging.cpp",
    "$nativeRoot\src\wasapi_output.cpp",
    "$nativeRoot\src\asio_output.cpp",
    "$nativeRoot\src\desktop_audio_engine.cpp",
    "$nativeRoot\src\library_manager.cpp",
    "$nativeRoot\src\autoeq_db.cpp",
    "$nativeRoot\src\discord_rpc.cpp",
    "$nativeRoot\src\lastfm_scrobbler.cpp",
    "$nativeRoot\src\win_smtc.cpp",
    "$nativeRoot\src\app_backend.cpp",
    "$nativeRoot\src\main_win32.cpp"
)

$newestHeader = (Get-ChildItem "$nativeRoot\src\*.h", "$compatDir\*.h" -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1).LastWriteTime

foreach ($src in $cppSources) {
    $name = [IO.Path]::GetFileNameWithoutExtension($src)
    $obj = Join-Path $objDir "$name.o"
    $srcTime = (Get-Item $src).LastWriteTime
    $needBuild = (-not (Test-Path $obj)) -or ($srcTime -gt (Get-Item $obj).LastWriteTime) -or ($newestHeader -and $newestHeader -gt (Get-Item $obj).LastWriteTime)
    if ($needBuild) {
        Write-Host "CXX [$Arch] $name.cpp"
        & $gppExe -std=c++20 -O3 -flto -fno-math-errno -fno-trapping-math -D_FILE_OFFSET_BITS=64 $sseFlags -DUNICODE -D_UNICODE `
            -include $compatHeader $incFlags -Wno-unused-parameter -Wno-missing-field-initializers `
            -c $src -o $obj
        if ($LASTEXITCODE -ne 0) { throw "Failed compiling $src" }
    }
    $objs += $obj
}

# 2b. Compilar recurso de ícono de alta resolución (.ico -> .o)
$rcFile = Join-Path $nativeRoot "res\app_icon.rc"
$rcObj  = Join-Path $objDir "app_icon.o"
if ((Test-Path $rcFile) -and $windres -and (Test-Path $windres)) {
    Write-Host "RC  [$Arch] app_icon.rc"
    & $windres -I"$nativeRoot\res" $rcFile -O coff -o $rcObj
    if ($LASTEXITCODE -eq 0) { $objs += $rcObj }
}

# 3. Enlazar ejecutable nativo Windows GUI (-mwindows, autocontenido sin MinGW DLLs)
$outExe = Join-Path $distDir "KAIROPlayer.exe"
Write-Host "LD  [$Arch] KAIROPlayer.exe"
& $gppExe -O3 -flto -mwindows -municode -o $outExe $objs `
    -static -static-libgcc -static-libstdc++ `
    -lole32 -loleaut32 -luuid -lmfplat -lmfreadwrite -lmfuuid -lpropsys `
    -ladvapi32 -luser32 -lgdi32 -ldwmapi -lshell32 -lws2_32 -liphlpapi -lwinhttp -lbcrypt -lwindowscodecs
if ($LASTEXITCODE -ne 0) { throw "Failed linking KAIROPlayer.exe ($Arch)" }

Copy-Item "$nativeRoot\third_party\webview2\build\native\$Arch\WebView2Loader.dll" "$distDir\WebView2Loader.dll" -Force
if (Test-Path "$nativeRoot\ui") {
    Copy-Item "$nativeRoot\ui\*" $uiDist -Recurse -Force
}
if (Test-Path "$nativeRoot\install_windows.ps1") {
    Copy-Item "$nativeRoot\install_windows.ps1" "$distDir\install_windows.ps1" -Force
}

Write-Host "SUCCESS [$Arch]: $outExe ($((Get-Item $outExe).Length) bytes)"
